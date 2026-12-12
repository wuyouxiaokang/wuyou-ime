package com.wuyouai.ime.themes

import android.graphics.Color

/**
 * 主题系统：内置 6 套完整主题 + 自定义参数。
 * 颜色即时生效，切换无重启。
 */
data class KeyboardTheme(
    val id: String,
    val name: String,
    val bg: Int,            // 键盘背景
    val keyBg: Int,         // 普通按键背景
    val keyText: Int,       // 按键文字
    val specialKeyBg: Int,  // 功能键背景
    val accent: Int,        // 强调色（低饱和蓝）
    val candidateText: Int, // 候选文字
    val candidateActive: Int, // 高亮候选
    val candidateBarBg: Int,  // 候选栏背景
    val isDark: Boolean,

    /** 是否为「液态玻璃」风格：键帽半透明 + 高光 + 内部折射 */
    val liquidGlass: Boolean = false,
    /** 玻璃背景墙：底部渐变的两端颜色（决定透过玻璃看到的画面） */
    val glassWallTop: Int = 0,
    val glassWallBottom: Int = 0
)

object ThemeManager {

    val themes: List<KeyboardTheme> = listOf(
        // 浅色：白键帽 + 浅蓝灰底，最克制的一套
        KeyboardTheme("pure_white", "云白",
            0xFFF4F6F9.toInt(), 0xFFFFFFFF.toInt(), 0xFF1A1D23.toInt(), 0xFFE4E9F1.toInt(),
            0xFF3B6EA5.toInt(), 0xFF5A6472.toInt(), 0xFF3B6EA5.toInt(), 0xFFF4F6F9.toInt(), false),

        // 深色：墨黑底 + 深灰键帽
        KeyboardTheme("deep_black", "深空",
            0xFF14161A.toInt(), 0xFF23262D.toInt(), 0xFFF2F4F7.toInt(), 0xFF2C3038.toInt(),
            0xFF7FA6D4.toInt(), 0xFFE3E7ED.toInt(), 0xFF7FA6D4.toInt(), 0xFF14161A.toInt(), true),

        // 灰调：键帽与底几乎同色，只靠阴影分层
        KeyboardTheme("minimal_gray", "雾灰",
            0xFFEDEFF3.toInt(), 0xFFF8F9FB.toInt(), 0xFF22262E.toInt(), 0xFFDFE3EA.toInt(),
            0xFF4E7BA8.toInt(), 0xFF3A4048.toInt(), 0xFF4E7BA8.toInt(), 0xFFEDEFF3.toInt(), false),

        // 蓝调：淡蓝底
        KeyboardTheme("fresh_blue", "晨蓝",
            0xFFE9F1F9.toInt(), 0xFFFFFFFF.toInt(), 0xFF17324F.toInt(), 0xFFD3E3F3.toInt(),
            0xFF2F6BA8.toInt(), 0xFF3E5A78.toInt(), 0xFF2F6BA8.toInt(), 0xFFE9F1F9.toInt(), false),

        // 暖调：米白
        KeyboardTheme("cream_soft", "米白",
            0xFFF6F1E8.toInt(), 0xFFFFFDF9.toInt(), 0xFF433B31.toInt(), 0xFFEBE2D4.toInt(),
            0xFF9A7B57.toInt(), 0xFF5C5245.toInt(), 0xFF9A7B57.toInt(), 0xFFF6F1E8.toInt(), false),

        // 护眼：低饱和绿灰
        KeyboardTheme("dark_eye_care", "护眼",
            0xFF1B1D19.toInt(), 0xFF2A2D26.toInt(), 0xFFD6D3C2.toInt(), 0xFF343830.toInt(),
            0xFF9DB184.toInt(), 0xFFCFCCBB.toInt(), 0xFF9DB184.toInt(), 0xFF1B1D19.toInt(), true)
    )

    fun byId(id: String): KeyboardTheme = themes.firstOrNull { it.id == id } ?: themes[0]

    /** 主题切换即时生效，无需重启服务 */
    fun applyTheme(id: String): KeyboardTheme = byId(id)
}
