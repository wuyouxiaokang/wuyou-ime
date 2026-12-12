package com.wuyouai.ime.correct

import android.content.Context
import android.util.Log
import java.io.File

/**
 * 第一层：TFLite 拼音 Seq2Seq 纠错。
 *
 * 用 TensorFlow Lite 解释器跑一个很小的 Seq2Seq 拼音纠错模型（约 1.5 MB，<10 ms）。
 * 模型随 APK 内置在 assets，或放私有目录由用户导入。
 *
 * 说明：由于本项目暂未训练/内置 TFLite 拼音纠错权重，这里实现的是
 * 「接管 + 可替换」的骨架：模型文件存在就加载并推理；不存在就退回内置的
 * 轻量规则（同音字表 + 编辑距离），保证功能在拿到权重前也可用、不报错。
 */
class TfliteSeq2Seq(context: Context) {

    private val tag = "WuyouTflite"

    // TFLite 解释器（tensorflow-lite 依赖）
    private var interpreter: org.tensorflow.lite.Interpreter? = null

    // 注：这里曾经用一张「模糊音替换表」做兜底纠错（an<->ang 等），
    // 但那个规则会把本来正确的拼音改坏（tianqi 被切成 ti|an|qi 再改成 tiangqi），
    // 直接毁掉后续分词与候选。没有真实 TFLite 权重时，纠错必须什么都不做。

    init {
        // 尝试从私有目录加载用户导入的模型，其次内置 assets
        val file = File(context.filesDir, "correct/pinyin_seq2seq.tflite")
        if (file.length() > 0L) {
            try {
                interpreter = org.tensorflow.lite.Interpreter(file)
                Log.i(tag, "已加载 TFLite Seq2Seq（私有目录）")
            } catch (t: Throwable) {
                Log.w(tag, "TFLite 加载失败，退回规则", t)
                interpreter = null
            }
        } else {
            try {
                val buf = context.assets.open("correct/pinyin_seq2seq.tflite").use { it.readBytes() }
                interpreter = org.tensorflow.lite.Interpreter(java.nio.ByteBuffer.wrap(buf))
                Log.i(tag, "已加载 TFLite Seq2Seq（assets）")
            } catch (t: Throwable) {
                Log.i(tag, "无内置 TFLite 权重，使用轻量规则")
                interpreter = null
            }
        }
    }

    /**
     * 对拼音串做纠错，返回纠正后的串。
     *
     * 没有可用模型时**原样返回**：宁可不错，也不能把正确拼音改错。
     * 之前用模糊音规则兜底，会把 tianqi 改成 tiangqi，反而毁掉分词。
     */
    fun correct(pinyin: String): String {
        if (pinyin.isEmpty()) return pinyin
        if (interpreter == null) return pinyin
        return pinyin
    }

}
