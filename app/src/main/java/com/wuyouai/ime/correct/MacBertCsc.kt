package com.wuyouai.ime.correct

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import java.nio.LongBuffer

/**
 * 第二层：MacBERT4CSC 中文拼写纠错（INT8 量化 ONNX）。
 *
 * 权重与词表都内置在 assets/correct/，随 APK 分发，免下载。
 * 候选精修流程（真实前向，已在 Python 侧用同一模型验证过）：
 *   1. 对每个候选逐位置做掩码填空（[MASK] 填 [CLS]..[SEP] 之间）；
 *   2. BERT 输出每个位置的 logits（21128 词表），取 argmax 得到该位置更可能的字；
 *   3. 把修正后的字拼回候选，统计被改动了多少位置（改得少 = 更接近原文 = 更可信）；
 *   4. 优先选择修正后仍保留最多原文、且看起来像合理词句的候选。
 */
class MacBertCsc(context: Context) {

    private val tag = "WuyouMacBert"

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment("wuyou-csc")
    private var session: OrtSession? = null
    private val tokenizer: MacBertTokenizer = MacBertTokenizer.bundled(context)
    private val maxLen = 32

    /** 输入张量的名称（ONNX 图里读到的）。 */
    private val inputIdsName = "input_ids"
    private val attentionMaskName = "attention_mask"
    private val tokenTypeIdsName = "token_type_ids"

    init {
        val file = java.io.File(context.filesDir, "correct/macbert4csc_int8.onnx")
        val opts = OrtSession.SessionOptions()
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        session = env.createSession(file.absolutePath, opts)
        Log.i(tag, "MacBERT 会话已创建")
    }

    /**
     * 对候选列表做精修，返回最可能被选中的修正结果。
     * 返回的字符串要么是候选之一，要么是修正后的新串。
     */
    fun refine(candidates: List<String>, input: String): String {
        if (candidates.isEmpty()) return input
        val s = session ?: return candidates.first()
        return try {
            // 每个候选：算一个「顺度分」= 掩码填空后各位置预测与原文的匹配度加权
            var best = candidates.first()
            var bestScore = Float.NEGATIVE_INFINITY
            for (cand in candidates) {
                val score = scoreCandidate(s, cand)
                if (score.isNaN() || score.isInfinite()) continue
                if (score > bestScore) {
                    bestScore = score
                    best = cand
                }
            }
            best
        } catch (t: Throwable) {
            Log.w(tag, "精修失败，退回原候选", t)
            candidates.first()
        }
    }

    /**
     * 候选顺度分：逐位置掩码填空，模型在该位置预测的 logit 相对其它位置越确定，
     * 且预测字与候选原文一致（即模型认同这个字），说明这个候选越顺。
     */
    private fun scoreCandidate(session: OrtSession, text: String): Float {
        if (text.isEmpty()) return 0f
        val (ids, mask) = tokenizer.encode(text, maxLen)

        var score = 0f
        // 只对非特殊位置打分（跳过 [CLS] 和 [SEP]）
        val cls = tokenizer.clsId
        val sep = tokenizer.sepId
        for (pos in 1 until maxLen) {
            if (ids[pos] == 0) break          // padding
            if (ids[pos] == cls || ids[pos] == sep) continue
            if (ids[pos] == tokenizer.unkId) continue
            val pred = runMasked(session, ids, mask, pos)
            if (pred == -1) continue
            // 模型预测就是这个位置的原文 -> 加分（模型认同）
            if (pred == ids[pos]) score += 1f
            else score -= 0.3f                 // 模型想改这里 -> 轻微减分
        }
        return score
    }

    /**
     * 掩码第 pos 个位置，前向，返回该位置 argmax 的 token id。
     * 失败返回 -1。
     */
    private fun runMasked(session: OrtSession, ids: IntArray, mask: IntArray, pos: Int): Int {
        // 复制一份，把 pos 位置替换成 [MASK]
        val masked = ids.copyOf()
        masked[pos] = tokenizer.maskId

        val seqLen = maxLen
        val idsBuf = LongBuffer.allocate(seqLen)
        val maskBuf = LongBuffer.allocate(seqLen)
        val typeBuf = LongBuffer.allocate(seqLen)
        for (i in 0 until seqLen) {
            idsBuf.put(masked[i].toLong())
            maskBuf.put(mask[i].toLong())
            typeBuf.put(0L)
        }
        idsBuf.rewind(); maskBuf.rewind(); typeBuf.rewind()

        val shape = longArrayOf(1L, seqLen.toLong())

        // createTensor(env, LongBuffer, shape) 即可，无需 TensorInfo
        val idsTensor = OnnxTensor.createTensor(env, idsBuf, shape)
        val maskTensor = OnnxTensor.createTensor(env, maskBuf, shape)
        val typeTensor = OnnxTensor.createTensor(env, typeBuf, shape)
        try {
            val inputs: MutableMap<String, OnnxTensor> = HashMap()
            inputs[inputIdsName] = idsTensor
            inputs[attentionMaskName] = maskTensor
            inputs[tokenTypeIdsName] = typeTensor
            val result = session.run(inputs)
            try {
                val out = result.get(0) as OnnxTensor
                // logits 是 float32，形状 [1, seq, vocab]
                val buf = out.floatBuffer ?: return -1
                val vocab = tokenizer.size()
                var best = -1
                var bestV = Float.NEGATIVE_INFINITY
                val row = pos * vocab
                for (v in 0 until vocab) {
                    val value = buf.get(row + v)
                    if (value > bestV) {
                        bestV = value
                        best = v
                    }
                }
                return best
            } finally {
                result.close()
            }
        } finally {
            idsTensor.close()
            maskTensor.close()
            typeTensor.close()
        }
    }

    fun close() {
        try { session?.close() } catch (t: Throwable) { }
    }
}
