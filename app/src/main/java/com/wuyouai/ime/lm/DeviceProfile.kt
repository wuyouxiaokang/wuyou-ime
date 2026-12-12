package com.wuyouai.ime.lm

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.util.Locale

/**
 * 设备能力识别。
 *
 * 全部走公开只读接口，**不申请任何权限**：
 *  - 内存：ActivityManager.getMemoryInfo().totalMem
 *  - 芯片：Build.SOC_MODEL（Android 12+）/ Build.HARDWARE / Build.BOARD
 */
object DeviceProfile {

    /** 4 GB，按用户口径「4 GB 及以下算低端」。 */
    private const val FOUR_GB = 4L * 1024 * 1024 * 1024
    private const val EIGHT_GB = 8L * 1024 * 1024 * 1024

    /** 芯片档位：0 未知 / 1 低于最低要求 / 2 满足最低 / 3 满足推荐 */
    enum class SocTier { UNKNOWN, BELOW_MIN, MINIMUM, RECOMMENDED }

    fun totalRamBytes(context: Context): Long {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.totalMem
        } catch (t: Throwable) {
            0L
        }
    }

    /** 4 GB 及以下（含 4 GB）算低端机。读不到时按低端处理，宁可保守。 */
    fun isLowEnd(context: Context): Boolean {
        val total = totalRamBytes(context)
        if (total <= 0L) return true
        return total <= FOUR_GB
    }

    fun ramAtLeast8Gb(context: Context): Boolean = totalRamBytes(context) >= EIGHT_GB

    fun ramLabel(context: Context): String {
        val total = totalRamBytes(context)
        if (total <= 0L) return "无法读取"
        val gb = total.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) String.format(Locale.US, "%.1f GB", gb)
        else String.format(Locale.US, "%.0f MB", total / 1048576.0)
    }

    fun androidVersion(): String = Build.VERSION.RELEASE ?: "?"

    /** 原始芯片标识串，用于显示与判定。 */
    fun socName(): String {
        val candidates = listOfNotNull(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null,
            Build.HARDWARE,
            Build.BOARD
        ).map { it.trim() }.filter { it.isNotEmpty() && it != "unknown" }
        return candidates.firstOrNull() ?: "未知"
    }

    private fun socHaystack(): String =
        (listOfNotNull(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null,
            Build.HARDWARE, Build.BOARD, Build.DEVICE, Build.PRODUCT
        ) + Build.SUPPORTED_ABIS.toList()).joinToString(" ").lowercase(Locale.US)

    // 推荐档：骁龙 888 / 8 Gen1 及以上；天玑 9000 / 8300 及以上
    private val recommendedCodes = listOf(
        "sm8350", "sm8450", "sm8475", "sm8550", "sm8650", "sm8750",   // 888 / 8G1 / 8+G1 / 8G2 / 8G3 / 8 Elite
        "qti-sm8350", "qti-sm8450", "qti-sm8550", "qti-sm8650",
        "mt6983", "mt6985", "mt6989", "mt6991",                        // 天玑 9000 / 9200 / 9300 / 9400
        "mt6897", "mt6899",                                            // 天玑 8300 / 8350
        "exynos2200", "exynos2400", "tensor", "gs201", "gs301"         // 同级其它
    )

    // 最低档：骁龙 865 / 870；天玑 1200 等同级
    private val minimumCodes = listOf(
        "sm8250", "qti-sm8250",                                        // 865 / 870
        "sm8150", "qti-sm8150",                                        // 855（接近，按可开启处理）
        "mt6893", "mt6889", "mt6891",                                  // 天玑 1200 / 1000+ / 1100
        "exynos990", "exynos1080", "exynos2100"
    )

    fun socTier(): SocTier {
        val hay = socHaystack()
        if (recommendedCodes.any { hay.contains(it) }) return SocTier.RECOMMENDED
        if (minimumCodes.any { hay.contains(it) }) return SocTier.MINIMUM
        // 识别不出来时不要拦用户：按「未知」处理，交给内存判定
        return SocTier.UNKNOWN
    }

    /**
     * 高配档（Qwen）是否满足「推荐配置」。
     *
     * 口径：芯片达到推荐档 **且** 内存 ≥ 8 GB。
     * 芯片识别不出来时只看内存（不冤枉用户）。
     */
    fun meetsRecommendedForQwen(context: Context): Boolean {
        val soc = socTier()
        val ramOk = ramAtLeast8Gb(context)
        return when (soc) {
            SocTier.RECOMMENDED -> ramOk
            SocTier.MINIMUM, SocTier.BELOW_MIN -> false
            SocTier.UNKNOWN -> ramOk
        }
    }

    /** 是否至少达到「可以开启但可能卡顿」的门槛（最低配置）。 */
    fun meetsMinimumForQwen(context: Context): Boolean {
        val soc = socTier()
        val ramOk = totalRamBytes(context) > FOUR_GB
        return when (soc) {
            SocTier.RECOMMENDED, SocTier.MINIMUM -> true
            SocTier.BELOW_MIN -> false
            SocTier.UNKNOWN -> ramOk
        }
    }

    fun socTierLabel(): String = when (socTier()) {
        SocTier.RECOMMENDED -> "推荐档"
        SocTier.MINIMUM -> "最低档"
        SocTier.BELOW_MIN -> "低于最低档"
        SocTier.UNKNOWN -> "未识别"
    }
}
