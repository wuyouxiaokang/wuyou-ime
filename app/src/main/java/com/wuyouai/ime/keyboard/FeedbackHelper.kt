package com.wuyouai.ime.keyboard

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** 按键反馈：振动 + 按键音。仅在用户开启时触发。 */
object VibratorHelper {

    /** 震动强度：无 / 系统默认 / 高 */
    enum class Strength(val id: String, val label: String) {
        OFF("off", "无"),
        DEFAULT("default", "系统默认"),
        STRONG("high", "高");

        companion object {
            fun from(id: String?): Strength = when (id) {
                "off" -> OFF
                "high" -> STRONG
                else -> DEFAULT
            }
        }
    }

    /**
     * @param strength 由调用方从设置缓存里取，避免每次按键都读 DataStore
     */
    fun vibrate(context: Context, ms: Long, strength: Strength) {
        if (strength == Strength.OFF) return
        try {
            val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amp = if (strength == Strength.STRONG) {
                    // 高：用设备支持的最大幅度，明确比系统默认更实
                    if (vibrator.hasAmplitudeControl()) VibrationEffect.DEFAULT_AMPLITUDE.coerceAtMost(255).coerceAtLeast(200)
                    else 255
                } else {
                    // 系统默认：交给系统
                    VibrationEffect.DEFAULT_AMPLITUDE
                }
                vibrator.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(ms)
            }
        } catch (_: Exception) { }
    }
}

object AudioManagerHelper {
    fun playKeyClick(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.4f)
        } catch (_: Exception) { }
    }
}
