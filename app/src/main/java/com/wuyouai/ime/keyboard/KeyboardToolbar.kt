package com.wuyouai.ime.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 键盘顶部的功能条：剪贴板 / 表情 / 设置。
 *
 * 只在「没有正在输入」时显示，开始输入就隐藏，上屏完成后重新出现。
 */
class KeyboardToolbar @JvmOverloads constructor(
    context: Context,
    private val accent: Int = 0xFF3B6EA5.toInt(),
    private val ink2: Int = 0xFF5A6472.toInt()
) : LinearLayout(context) {

    var onClipboard: (() -> Unit)? = null
    var onEmoji: (() -> Unit)? = null
    var onSettings: (() -> Unit)? = null

    private val clipboardBtn: TextView
    private val emojiBtn: TextView

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(6), dp(10), dp(6))

        clipboardBtn = chip("剪贴板")
        emojiBtn = chip("表情")

        addView(clipboardBtn)
        addView(emojiBtn)

        // 中间留白，把「设置」推到右边
        addView(View(context), LayoutParams(0, 1, 1f))

        val settings = chip("设置")
        addView(settings)

        clipboardBtn.setOnClickListener { onClipboard?.invoke() }
        emojiBtn.setOnClickListener { onEmoji?.invoke() }
        settings.setOnClickListener { onSettings?.invoke() }
    }

    /** 切换高亮，表示当前打开的是哪个面板 */
    fun setActive(panel: Panel) {
        style(clipboardBtn, panel == Panel.CLIPBOARD)
        style(emojiBtn, panel == Panel.EMOJI)
    }

    enum class Panel { NONE, CLIPBOARD, EMOJI }

    private fun chip(label: String): TextView = TextView(context).apply {
        text = label
        textSize = 12.5f
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(6), dp(12), dp(6))
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        style(this, false)
        val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        lp.marginEnd = dp(6)
        layoutParams = lp
    }

    private fun style(view: TextView, active: Boolean) {
        view.setTextColor(if (active) Color.WHITE else ink2)
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
            setColor(if (active) accent else Color.parseColor("#E9EDF3"))
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
