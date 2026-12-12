package com.wuyouai.ime.lm

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 校准模型的两个档位。
 *
 * 权重来自 chinese-ime-lm（Apache-2.0），随 APK 内置，运行时不联网。
 * 4.25 MB 那个走按键路径；25.5 MB 那个更准，但一次决策的开销也更大。
 */
enum class LmTier(
    val id: String,
    val asset: String,
    val label: String,
    val sizeText: String,
    val summary: String
) {
    LIGHT(
        id = "light",
        asset = "lm/sentence-model.safetensors",
        label = "轻量版",
        sizeText = "4.25 MB",
        summary = "低端机 / 4 GB 及以下内存推荐。占用小，按键响应快。"
    ),
    STANDARD(
        id = "standard",
        asset = "lm/sentence-model-desktop.safetensors",
        label = "标准版",
        sizeText = "25.5 MB",
        summary = "4 GB 以上内存推荐。整句重排更准，代价是内存和耗时更高。"
    ),

    /**
     * 高配版：Qwen3-0.6B 重排。
     *
     * 权重约 600 MB，**不随安装包内置**（内置会让 APK 变成 700 MB），
     * 需要用户单独导入到应用私有目录。未导入时该档位不可用，自动退回标准版。
     */
    QWEN(
        id = "qwen",
        asset = "qwen3-0.6b.gguf",
        label = "高配版",
        sizeText = "约 600 MB",
        summary = "Qwen3-0.6B 重排，效果最好。需要单独导入模型，且对芯片与内存要求较高。"
    );

    companion object {
        fun byId(id: String?): LmTier? = entries.firstOrNull { it.id == id }
    }
}

/**
 * 校准模型的生命周期与重排决策。
 *
 * 门控与 chinese-ime-lm 的参考实现一致：
 *  - 首选是「值得采信的词典命中」时不动它（词典已携带词频，覆盖会掉分）；
 *  - 首选不覆盖整个键时不动（那是在比较不同键的读法）；
 *  - 至少要有 2 个覆盖整个键的候选，最多比较 9 个。
 */
object Calibration {

    private const val TAG = "WuyouLM"
    private const val PREFS = "wuyou_lm"
    private const val KEY_MODE = "mode"

    const val MODE_AUTO = "auto"

    @Volatile private var appContext: Context? = null
    @Volatile private var model: SentenceLm? = null
    @Volatile private var loadedTier: LmTier? = null
    @Volatile private var failed = false
    private val loading = AtomicBoolean(false)

    /** 硬超时：任何一次模型决策超过这个时间就放弃，并永久降级一档 */
    private const val HARD_TIMEOUT_MS = 1500L

    /**
     * Qwen 推理引擎是否已经接入。
     *
     * 目前为 false：Qwen3-0.6B 需要 ~600 MB 权重 + ONNX Runtime，
     * 引擎与权重都还没随包交付。置为 true 之前，选高配版会自动退回标准版，
     * 界面也会如实说明，不会假装在跑。
     */
    const val QWEN_ENGINE_READY = false

    /** 高配版模型文件是否已导入（放在应用私有目录，用户手动导入） */
    @Volatile private var qwenAvailable: Boolean? = null

    /** 本次进程内已因超时降级到的档位；null 表示没降级 */
    @Volatile private var degradedTo: LmTier? = null

    /** 高配版决策用的独立线程，避免超时把候选查询线程也拖住 */
    private val guardExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "wuyou-lm-guard").apply { priority = Thread.NORM_PRIORITY - 1 }
    }

    /** 当前选择：auto / light / standard */
    @Volatile var mode: String = MODE_AUTO
        private set

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 读一次配置。键盘服务在 onCreate 调用，必须同步、轻量。 */
    fun attach(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        mode = prefs(ctx).getString(KEY_MODE, MODE_AUTO) ?: MODE_AUTO
    }

    fun saveMode(context: Context, newMode: String) {
        mode = newMode
        prefs(context).edit().putString(KEY_MODE, newMode).apply()
        // 换了档位就丢掉旧模型，下次查询时按新档位重载
        if (loadedTier != effectiveTier(context)) {
            model = null
            loadedTier = null
            failed = false
        }
    }

    /** 用户选择对应的「理想档位」：auto 时按内存判定。 */
    private fun desiredTier(context: Context): LmTier {
        return when (mode) {
            LmTier.LIGHT.id -> LmTier.LIGHT
            LmTier.STANDARD.id -> LmTier.STANDARD
            LmTier.QWEN.id -> LmTier.QWEN
            else -> if (DeviceProfile.isLowEnd(context)) LmTier.LIGHT else LmTier.STANDARD
        }
    }

    /** 高配版模型是否已导入（未导入就不能用这一档）。 */
    /** 已导入的高配模型（没导入返回 null）。 */
    fun importedQwen(context: Context): QwenModel? = QwenModel.imported(context)

    fun qwenSizeText(context: Context): String =
        importedQwen(context)?.importedSizeText(context) ?: "未导入"

    /**
     * 从用户选中的文件导入高配版模型。
     *
     * 走 SAF（系统文件选择器），**不需要任何权限**，也不联网。
     * 复制到应用私有目录后再校验大小，避免半截文件被当成可用模型。
     */
    fun importQwen(context: Context, uri: android.net.Uri, model: QwenModel): String {
        val ctx = context.applicationContext
        val dest = model.fileIn(ctx)
        dest.parentFile?.mkdirs()
        val tmp = java.io.File(dest.parentFile, dest.name + ".part")
        try {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output, 1 shl 20) }
            } ?: return "无法读取所选文件"
            // 允许一定误差，但明显不是完整模型就拒绝
            if (tmp.length() < model.bytes / 2) {
                val got = tmp.length() / 1048576
                tmp.delete()
                return "文件不完整（${got} MB，应为 ${model.sizeText}）"
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.delete()
                return "保存失败，请检查存储空间"
            }
            qwenAvailable = null
            return "已导入 ${model.label}（${model.importedSizeText(ctx)}）"
        } catch (t: Throwable) {
            tmp.delete()
            Log.w(TAG, "导入高配版模型失败", t)
            return "导入失败：${t.message}"
        }
    }

    fun isQwenAvailable(context: Context): Boolean {
        if (!QWEN_ENGINE_READY) return false
        qwenAvailable?.let { return it }
        val ok = importedQwen(context) != null
        qwenAvailable = ok
        return ok
    }

    /** 上次因超时降级到的档位，供界面显示。 */
    fun degradedTier(): LmTier? = degradedTo

    /**
     * 实际会跑的档位。
     *
     * 顺序：用户选择 → 若选的是高配版但模型没导入，退回标准版；
     * 若本次进程已因超时降级，用降级后的档位。
     */
    fun effectiveTier(context: Context): LmTier {
        val desired = desiredTier(context)
        var tier = when {
            desired == LmTier.QWEN && !isQwenAvailable(context) -> LmTier.STANDARD
            else -> desired
        }
        degradedTo?.let { downgraded ->
            // 降级只会往更轻的档位走
            if (rank(downgraded) < rank(tier)) tier = downgraded
        }
        return tier
    }

    private fun rank(t: LmTier): Int = when (t) {
        LmTier.LIGHT -> 0
        LmTier.STANDARD -> 1
        LmTier.QWEN -> 2
    }

    /** 超时后降级一档 */
    private fun downgradeFrom(t: LmTier): LmTier = when (t) {
        LmTier.QWEN -> LmTier.STANDARD
        LmTier.STANDARD -> LmTier.LIGHT
        LmTier.LIGHT -> LmTier.LIGHT
    }

    /** auto 模式下的推荐档位（界面展示用，不改配置）。 */
    fun recommendedTier(context: Context): LmTier =
        if (DeviceProfile.isLowEnd(context)) LmTier.LIGHT else LmTier.STANDARD

    /** 是否启用校准。当前 UI 无关闭入口，恒为 true；"off" 分支预留给将来接开关。 */
    fun isEnabled(): Boolean = mode != "off"

    /**
     * 在后台线程加载模型。加载失败只降级为「不重排」，绝不影响输入法本身。
     */
    fun ensureLoaded(context: Context) {
        val ctx = appContext ?: context.applicationContext.also { appContext = it }
        val tier = effectiveTier(ctx)
        if (model != null && loadedTier == tier) return
        if (failed) return
        if (!loading.compareAndSet(false, true)) return
        try {
            val lm = loadFrom(ctx, tier)
            model = lm
            loadedTier = tier
        } catch (t: Throwable) {
            failed = true
            Log.w(TAG, "校准模型加载失败，已降级为不重排：${t.message}", t)
        } finally {
            loading.set(false)
        }
    }

    private fun loadFrom(context: Context, tier: LmTier): SentenceLm {
        val bytes = readAssetExactly(context, tier.asset)
        val weights = LmWeights.load(bytes)
        return SentenceLm(weights)
    }

    /**
     * 按资源长度一次性分配并读完。
     *
     * 直接用 readBytes() 会一边读一边扩容，25 MB 的模型峰值可能占两倍内存；
     * 未压缩资源可以用 openFd 拿到准确长度，拿不到时再退回普通读取。
     */
    private fun readAssetExactly(context: Context, asset: String): ByteArray {
        val size = try {
            context.assets.openFd(asset).use { it.length }
        } catch (t: Throwable) {
            -1L
        }
        if (size <= 0L || size > Int.MAX_VALUE) {
            return context.assets.open(asset).use { it.readBytes() }
        }
        val out = ByteArray(size.toInt())
        var read = 0
        context.assets.open(asset).use { input ->
            while (read < out.size) {
                val n = input.read(out, read, out.size - read)
                if (n <= 0) break
                read += n
            }
        }
        if (read != out.size) throw IllegalStateException("模型资源长度不符：$read / ${out.size}")
        return out
    }

    /** 模型是否已经可用（供界面显示状态）。 */
    fun statusText(context: Context): String {
        val tier = effectiveTier(context)
        degradedTo?.let { d ->
            return "已因响应超时降级为${d.label}（${d.sizeText}）"
        }
        return when {
            failed -> "校准模型不可用，已回退为原生排序"
            model != null -> "已启用 ${tier.label}（${tier.sizeText}）"
            else -> "正在加载 ${tier.label}（${tier.sizeText}）"
        }
    }

    /**
     * 决定是否要把某个候选提到首位。
     *
     * @param contextText 已上屏的上文（通常是上一个词，可为空）
     * @param texts 引擎给出的候选，按引擎自己的顺序
     * @param answersKey 每条候选是否覆盖整个键
     * @param trusted 每条候选是否是「值得采信的词典命中」
     * @return 要提升到首位的候选下标；返回 -1 表示保持原顺序
     */
    fun chooseFirst(
        context: Context,
        contextText: String,
        texts: List<String>,
        answersKey: BooleanArray,
        trusted: BooleanArray
    ): Int {
        val tier = effectiveTier(context)
        val lm = model
        if (lm == null || loadedTier != tier) {
            // model 缺失、或已加载档位与当前选择不符（切档瞬间与加载重叠的竞态）时触发重载。
            // 本方法在单线程池里被调用，同步加载只占住这条校准线程，不会卡 UI；
            // 本轮先不重排，下一轮停顿后生效。加载失败由 ensureLoaded 内部降级。
            if (!failed) ensureLoaded(context)
            return -1
        }

        // 硬超时：即使模型卡住，也必须在 1.5 秒内把控制权交回去。
        // 超时就永久降级一档（高配→标准→轻量），保证键盘不会一直等。
        val future = guardExecutor.submit<Int> {
            RerankPolicy.chooseFirst(lm, contextText, texts, answersKey, trusted)
        }
        return try {
            future.get(HARD_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (timeout: java.util.concurrent.TimeoutException) {
            future.cancel(true)
            degradedTo = downgradeFrom(tier)
            model = null
            loadedTier = null
            Log.w(TAG, "校准决策超过 ${HARD_TIMEOUT_MS}ms，已降级到 ${degradedTo?.label}，本轮保持原序")
            -1
        } catch (t: Throwable) {
            Log.w(TAG, "打分失败，本轮保持原序", t)
            -1
        }
    }
}
