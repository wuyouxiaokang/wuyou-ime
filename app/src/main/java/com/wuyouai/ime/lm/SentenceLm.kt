package com.wuyouai.ime.lm

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * 字级 Transformer 的前向计算与候选重排。
 *
 * 口径与 chinese-ime-lm 的参考实现完全一致（已在官方 52 条评测池上逐条复现命中数）：
 *  - 候选分数 = log P(候选 | 上文) 按字数归一后的均值；
 *  - 首字由上文末位置预测（位置 i 预测 token i+1）；
 *  - GELU 用精确形式（基于 erf），不是 tanh 近似。
 */
internal class SentenceLm(private val weights: LmWeights) {

    private val cfg = weights.config
    private val c = cfg.nEmbd
    private val nHead = cfg.nHead
    private val headWidth = c / nHead
    private val attnScale = 1.0f / sqrt(headWidth.toFloat())

    private val tokMatrix = weights.matrix("tok.weight")
    private val posTable = weights.floats("pos.weight")
    private val finalWeight = weights.floats("ln_f.weight")
    private val finalBias = weights.floats("ln_f.bias")

    private class Layer(
        val ln1w: FloatArray, val ln1b: FloatArray,
        val qkv: QuantMatrix, val qkvBias: FloatArray,
        val proj: QuantMatrix, val projBias: FloatArray,
        val ln2w: FloatArray, val ln2b: FloatArray,
        val fc: QuantMatrix, val fcBias: FloatArray,
        val out: QuantMatrix, val outBias: FloatArray
    )

    private val layers: Array<Layer> = Array(cfg.nLayer) { i ->
        val p = "blocks.$i."
        Layer(
            weights.floats(p + "ln1.weight"), weights.floats(p + "ln1.bias"),
            weights.matrix(p + "qkv.weight"), weights.floats(p + "qkv.bias"),
            weights.matrix(p + "proj.weight"), weights.floats(p + "proj.bias"),
            weights.floats(p + "ln2.weight"), weights.floats(p + "ln2.bias"),
            weights.matrix(p + "fc.weight"), weights.floats(p + "fc.bias"),
            weights.matrix(p + "out.weight"), weights.floats(p + "out.bias")
        )
    }

    // 复用的临时缓冲：候选之间不重新分配
    private var xBuf = FloatArray(0)
    private var normBuf = FloatArray(0)
    private var qkvBuf = FloatArray(0)
    private var attnBuf = FloatArray(0)
    private var ffBuf = FloatArray(0)
    private var scoreBuf = FloatArray(0)
    private var posRow = FloatArray(0)
    private var logits = FloatArray(0)


    private fun ensureBuffers(t: Int) {
        val need = t * c
        if (xBuf.size < need) {
            xBuf = FloatArray(need)
            normBuf = FloatArray(need)
            attnBuf = FloatArray(need)
        }
        if (qkvBuf.size < t * 3 * c) qkvBuf = FloatArray(t * 3 * c)
        if (ffBuf.size < t * 4 * c) ffBuf = FloatArray(t * 4 * c)
        if (scoreBuf.size < t) scoreBuf = FloatArray(t)
        if (posRow.size < c) posRow = FloatArray(c)
        if (logits.size < cfg.vocab) logits = FloatArray(cfg.vocab)
    }

    fun encode(text: CharSequence): IntArray {
        val out = IntArray(text.length)
        for (i in text.indices) out[i] = weights.index[text[i]] ?: UNK
        return out
    }

    /** 前向：返回每一行的最终 LayerNorm 隐状态，长度 t * c。 */
    private fun forward(tokens: IntArray, offset: Int): FloatArray {
        val t = tokens.size
        ensureBuffers(t)
        val x = xBuf
        val norm = normBuf
        val qkv = qkvBuf
        val attn = attnBuf
        val ff = ffBuf
        val scores = scoreBuf

        for (i in 0 until t) {
            val pos = (offset + i).coerceAtMost(cfg.context - 1)
            System.arraycopy(posTable, pos * c, posRow, 0, c)
            tokMatrix.embedInto(tokens[i].coerceAtMost(cfg.vocab - 1), posRow, x, i * c)
        }

        for (layer in layers) {
            for (i in 0 until t) layerNorm(x, i * c, layer.ln1w, layer.ln1b, norm, i * c)
            for (i in 0 until t) {
                val base = i * c
                for (o in 0 until 3 * c) {
                    qkv[i * 3 * c + o] = dotRow(norm, base, layer.qkv, o, c) + layer.qkvBias[o]
                }
            }

            java.util.Arrays.fill(attn, 0, t * c, 0.0f)
            for (h in 0 until nHead) {
                val span = h * headWidth
                for (i in 0 until t) {
                    val qBase = i * 3 * c + span
                    var maxScore = Float.NEGATIVE_INFINITY
                    for (j in 0 until i + 1) {
                        val kBase = j * 3 * c + c + span
                        var s = 0.0f
                        for (d in 0 until headWidth) s += qkv[qBase + d] * qkv[kBase + d]
                        s *= attnScale
                        scores[j] = s
                        if (s > maxScore) maxScore = s
                    }
                    var sum = 0.0f
                    for (j in 0 until i + 1) {
                        val e = exp(scores[j] - maxScore)
                        scores[j] = e
                        sum += e
                    }
                    val inv = if (sum > 0f) 1.0f / sum else 0.0f
                    val outBase = i * c + span
                    for (j in 0 until i + 1) {
                        val w = scores[j] * inv
                        val vBase = j * 3 * c + 2 * c + span
                        for (d in 0 until headWidth) attn[outBase + d] += w * qkv[vBase + d]
                    }
                }
            }

            for (i in 0 until t) {
                val base = i * c
                for (o in 0 until c) {
                    ff[i * c + o] = dotRow(attn, base, layer.proj, o, c) + layer.projBias[o]
                }
                for (o in 0 until c) x[base + o] += ff[i * c + o]
            }

            for (i in 0 until t) layerNorm(x, i * c, layer.ln2w, layer.ln2b, norm, i * c)
            for (i in 0 until t) {
                val base = i * c
                for (o in 0 until 4 * c) {
                    ff[i * 4 * c + o] = gelu(dotRow(norm, base, layer.fc, o, c) + layer.fcBias[o])
                }
                for (o in 0 until c) {
                    x[base + o] += dotRow(ff, i * 4 * c, layer.out, o, 4 * c) + layer.outBias[o]
                }
            }
        }

        val out = FloatArray(t * c)
        for (i in 0 until t) layerNorm(x, i * c, finalWeight, finalBias, out, i * c)
        return out
    }

    private fun dotRow(x: FloatArray, xOffset: Int, m: QuantMatrix, row: Int, width: Int): Float {
        val d = m.data()
        val base = m.base(row)
        var a0 = 0.0f
        var a1 = 0.0f
        var a2 = 0.0f
        var a3 = 0.0f
        var a4 = 0.0f
        var a5 = 0.0f
        var a6 = 0.0f
        var a7 = 0.0f
        var i = 0
        val n = width and 7.inv()
        while (i < n) {
            a0 += x[xOffset + i] * d[base + i]
            a1 += x[xOffset + i + 1] * d[base + i + 1]
            a2 += x[xOffset + i + 2] * d[base + i + 2]
            a3 += x[xOffset + i + 3] * d[base + i + 3]
            a4 += x[xOffset + i + 4] * d[base + i + 4]
            a5 += x[xOffset + i + 5] * d[base + i + 5]
            a6 += x[xOffset + i + 6] * d[base + i + 6]
            a7 += x[xOffset + i + 7] * d[base + i + 7]
            i += 8
        }
        var total = a0 + a1 + a2 + a3 + a4 + a5 + a6 + a7
        while (i < width) {
            total += x[xOffset + i] * d[base + i]
            i++
        }
        return total * m.rowScale(row)
    }

    private fun layerNorm(src: FloatArray, srcOff: Int, w: FloatArray, b: FloatArray,
                          dst: FloatArray, dstOff: Int) {
        var mean = 0.0f
        for (i in 0 until c) mean += src[srcOff + i]
        mean /= c
        var variance = 0.0f
        for (i in 0 until c) {
            val d = src[srcOff + i] - mean
            variance += d * d
        }
        variance /= c
        val inv = 1.0f / sqrt(variance + 1e-5f)
        for (i in 0 until c) {
            dst[dstOff + i] = (src[srcOff + i] - mean) * inv * w[i] + b[i]
        }
    }

    /** 候选按字归一的平均对数概率；上文右截断，为候选留出位置。 */
    fun meanLogProb(context: CharSequence, candidate: CharSequence): Float {
        val tail = encode(candidate)
        if (tail.isEmpty()) return Float.NEGATIVE_INFINITY
        val ctx = encode(context)
        val room = (cfg.context - (tail.size + 1)).coerceAtLeast(0)
        val start = (ctx.size - room).coerceAtLeast(0)
        val prefixLen = 1 + (ctx.size - start)
        val seq = IntArray(prefixLen + tail.size)
        seq[0] = BOS
        var p = 1
        for (i in start until ctx.size) seq[p++] = ctx[i]
        for (v in tail) seq[p++] = v

        val hidden = forward(seq, 0)
        var total = 0.0f
        val base = prefixLen - 1
        for (j in tail.indices) {
            total += logProbOf(hidden, (base + j) * c, tail[j].coerceAtMost(cfg.vocab - 1))
        }
        return total / tail.size
    }

    /** 目标 token 的对数概率。整张词表的归一化常数是主要开销，所以 logits 只算一遍。 */
    private fun logProbOf(hidden: FloatArray, rowOff: Int, target: Int): Float {
        val v = cfg.vocab
        var max = Float.NEGATIVE_INFINITY
        for (i in 0 until v) {
            val z = dotRow(hidden, rowOff, tokMatrix, i, c)
            logits[i] = z
            if (z > max) max = z
        }
        var sum = 0.0f
        for (i in 0 until v) sum += exp(logits[i] - max)
        return (logits[target] - max) - ln(sum)
    }

    companion object {
        const val UNK = 1
        const val BOS = 2

        fun gelu(v: Float): Float = 0.5f * v * (1.0f + erf(v * 0.70710677f))

        /** Abramowitz & Stegun 7.1.26，误差 < 1.5e-7。 */
        fun erf(x: Float): Float {
            val sign = if (x < 0f) -1f else 1f
            val ax = abs(x)
            val t = 1.0f / (1.0f + 0.3275911f * ax)
            val poly = t * (0.254829592f + t * (-0.284496736f + t * (1.421413741f +
                t * (-1.453152027f + t * 1.061405429f))))
            return sign * (1.0f - poly * exp(-ax * ax))
        }
    }
}
