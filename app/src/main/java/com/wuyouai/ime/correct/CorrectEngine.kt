package com.wuyouai.ime.correct

import android.content.Context
import android.util.Log
import com.wuyouai.ime.settings.SettingsManager

/**
 * 纠错模型引擎（本地推理，无网络）。
 *
 * 分层：
 *  - 第一层：TFLite 拼音 Seq2Seq（约 1.5 MB，<10 ms）—— 逐键/逐拼音串快速纠错，常驻；
 *  - 第二层：MacBERT4CSC INT8（约 100 MB，延迟需实测）—— 候选精修，停顿后按需触发。
 *
 * 权重不随 APK 内置，需要用户手动导入（TFLite 模型体积小，可内置；BERT 大模型走导入）。
 */
object CorrectEngine {

    private const val TAG = "WuyouCorrect"

    /** 档位：off / seq2seq / macbert / both */
    enum class Mode {
        OFF, SEQ2SEQ, MACBERT, BOTH;

        companion object {
            fun from(id: String?): Mode = when (id) {
                "off" -> OFF
                "seq2seq" -> SEQ2SEQ
                "macbert" -> MACBERT
                "both" -> BOTH
                else -> SEQ2SEQ
            }
        }
    }

    /** 一次纠错的结果 */
    data class Result(
        val corrected: String,
        val isByTflite: Boolean,
        val isByBert: Boolean,
        val confidence: Float = 0f
    )

    @Volatile private var tflite: TfliteSeq2Seq? = null
    @Volatile private var bert: MacBertCsc? = null
    @Volatile private var mode = Mode.SEQ2SEQ
    @Volatile private var bertFailed = false

    /** 服务启动时初始化 TFLite 层（轻量，可常驻） */
    fun init(context: Context) {
        mode = Mode.from(SettingsManager.get(context).cachedCorrectModel)
        if (tflite == null) {
            tflite = try { TfliteSeq2Seq(context) } catch (t: Throwable) {
                Log.w(TAG, "TFLite 纠错模型初始化失败，第一层不可用", t)
                null
            }
        }
    }

    fun setMode(m: Mode) {
        mode = m
    }

    fun mode(): Mode = mode

    fun isTfliteReady(): Boolean = tflite != null

    fun isBertReady(): Boolean = bert != null

    /**
     * 逐键快速纠错：只走 TFLite 层（常驻、<10ms）。
     * @return 纠正后的拼音串，未变化则返回原串。
     */
    fun correctQuick(pinyin: String): String {
        if (mode == Mode.OFF || mode == Mode.MACBERT) return pinyin
        val t = tflite ?: return pinyin
        return try { t.correct(pinyin) } catch (e: Throwable) {
            Log.w(TAG, "TFLite 纠错失败，保持原串", e)
            pinyin
        }
    }

    /**
     * 候选精修：停顿后触发，BERT 层按需加载。
     * 只在候选里找更顺的那个，找不到就原样返回。
     */
    fun refine(candidates: List<String>, input: String): String {
        val useBert = mode == Mode.MACBERT || mode == Mode.BOTH
        if (!useBert || bertFailed) return candidates.firstOrNull() ?: input

        if (bert == null) {
            // BERT 模型未导入：本次降级，用 TFLite 结果兜底
            val quick = correctQuick(input)
            return quick.ifEmpty { candidates.firstOrNull() ?: input }
        }
        return try {
            bert!!.refine(candidates, input)
        } catch (e: Throwable) {
            Log.w(TAG, "BERT 精修失败，降级用原候选", e)
            candidates.firstOrNull() ?: input
        }
    }

    /** 加载 BERT 模型（权重已内置在 assets，首次初始化时释放） */
    fun loadBert(context: Context): Boolean {
        if (bert != null) return true
        return try {
            bert = MacBertCsc(context)
            bertFailed = false
            true
        } catch (t: Throwable) {
            bertFailed = true
            Log.w(TAG, "BERT 模型加载失败", t)
            false
        }
    }

    /** BERT 是否已内置（assets 里有权重） */
    fun bertBundled(context: Context): Boolean = try {
        val a = context.assets.open("correct/macbert4csc_int8.onnx")
        try { a.read() } finally { a.close() }
        true
    } catch (t: Throwable) {
        false
    }

    fun bertImported(context: Context): Boolean {
        val f = java.io.File(context.filesDir, "correct/macbert4csc_int8.onnx")
        return f.length() > 0L
    }

    fun bertSize(context: Context): String {
        val len = try { java.io.File(context.filesDir, "correct/macbert4csc_int8.onnx").length() } catch (t: Throwable) { 0L }
        return if (len <= 0L) "未导入" else String.format(java.util.Locale.US, "%.0f MB", len / 1048576.0)
    }

    /** 导入 BERT 模型文件（SAF，无需权限） */
    fun importBert(context: Context, uri: android.net.Uri): String {
        val dest = java.io.File(context.filesDir, "correct/macbert4csc_int8.onnx")
        dest.parentFile?.mkdirs()
        val tmp = java.io.File(dest.parentFile, dest.name + ".part")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { out -> input.copyTo(out, 1 shl 20) }
            } ?: return "无法读取所选文件"
            // MacBERT4CSC INT8 权重约 103 MB，允许一定误差
            if (tmp.length() < 50L * 1024 * 1024) {
                val got = tmp.length() / 1048576
                tmp.delete()
                return "文件不完整（${got} MB，应为约 103 MB）"
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.delete()
                return "保存失败，请检查存储空间"
            }
            return "已导入（${bertSize(context)}）"
        } catch (t: Throwable) {
            tmp.delete()
            Log.w(TAG, "导入 BERT 模型失败", t)
            return "导入失败：${t.message}"
        }
    }

    /** 释放占用（不释放 BERT，它只在后台线程用） */
    fun statusText(context: Context): String = when (mode) {
        Mode.OFF -> "已关闭"
        Mode.SEQ2SEQ -> "仅 TFLite 逐键纠错"
        Mode.MACBERT, Mode.BOTH -> {
            val b = if (bert == null) "BERT 待加载" else "BERT 就绪"
            val t = if (tflite == null) "TFLite 不可用" else "TFLite 就绪"
            "$t · $b"
        }
    }
}