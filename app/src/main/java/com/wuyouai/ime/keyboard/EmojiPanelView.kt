package com.wuyouai.ime.keyboard

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.wuyouai.ime.emoji.EmojiData

/**
 * 表情面板：本地内置的 Unicode 表情，点一下直接上屏。
 * 顶部有一条「✕ 关闭」，onClose 回调由键盘服务接管。
 */
class EmojiPanelView @JvmOverloads constructor(
    context: Context,
    private val onPick: (String) -> Unit,
    private val onClose: (() -> Unit)? = null
) : ScrollView(context) {

    private val cols = 8

    init {
        isFillViewport = false
        setBackgroundColor(Color.parseColor("#F4F6F9"))

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }
        addView(col)

        // 顶部关闭条
        col.addView(closeBar())

        EmojiData.categories.forEach { category ->
            col.addView(TextView(context).apply {
                text = category.name
                textSize = 11.5f
                setTextColor(Color.parseColor("#8C93A0"))
                setPadding(dp(4), dp(8), 0, dp(4))
            })

            val grid = GridLayout(context).apply {
                columnCount = cols
            }
            category.emojis.forEach { emoji ->
                grid.addView(TextView(context).apply {
                    text = emoji
                    textSize = 22f
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, dp(4))
                    setOnClickListener { onPick(emoji) }
                }, GridLayout.LayoutParams().apply {
                    width = 0
                    height = LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                })
            }
            col.addView(grid)
        }
    }

    private fun closeBar(): TextView = TextView(context).apply {
        text = "✕  关闭"
        textSize = 13f
        setTextColor(Color.parseColor("#5A6472"))
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(8), dp(10), dp(8))
        setBackgroundColor(Color.parseColor("#E9EDF3"))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClose?.invoke() }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(8)
        layoutParams = lp
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
