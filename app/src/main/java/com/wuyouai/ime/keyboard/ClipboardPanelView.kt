package com.wuyouai.ime.keyboard

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.wuyouai.ime.clipboard.LocalClipboard

/**
 * 剪贴板面板：本地历史 + 置顶项，点一下直接上屏。
 * 顶部有一条「✕ 关闭」，onClose 回调由键盘服务接管。
 */
class ClipboardPanelView @JvmOverloads constructor(
    context: Context,
    private val onPick: (String) -> Unit,
    private val onClose: (() -> Unit)? = null
) : ScrollView(context) {

    private val list = LinearLayout(context)

    init {
        isFillViewport = false
        setBackgroundColor(Color.parseColor("#F4F6F9"))
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(10), dp(8), dp(10), dp(10))
        addView(list)
    }

    /** 每次打开面板时刷新内容 */
    fun refresh() {
        list.removeAllViews()
        val clip = LocalClipboard.get(context)

        list.addView(closeBar())

        if (!clip.isEnabled) {
            list.addView(hint("剪贴板历史已关闭。\n可在「设置 → 隐私与安全」中开启。"))
            return
        }

        clip.syncFromSystem()
        val pinned = clip.getPinned()
        val history = clip.getHistory()

        if (pinned.isEmpty() && history.isEmpty()) {
            list.addView(hint("还没有剪贴板记录。\n复制一段文字后回到这里就能看到。"))
            return
        }

        if (pinned.isNotEmpty()) {
            list.addView(sectionTitle("置顶"))
            pinned.forEach { list.addView(item(it)) }
        }
        if (history.isNotEmpty()) {
            list.addView(sectionTitle("最近复制"))
            history.forEach { list.addView(item(it)) }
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

    private fun sectionTitle(text: String) = TextView(context).apply {
        this.text = text
        textSize = 11.5f
        setTextColor(Color.parseColor("#8C93A0"))
        setPadding(dp(6), dp(10), 0, dp(4))
    }

    private fun hint(text: String) = TextView(context).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(Color.parseColor("#8C93A0"))
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(24), dp(10), dp(24))
        setLineSpacing(dp(4).toFloat(), 1f)
    }

    private fun item(text: String) = TextView(context).apply {
        this.text = text.replace("\n", " ").let {
            if (it.length > 60) it.substring(0, 60) + "…" else it
        }
        textSize = 13.5f
        setTextColor(Color.parseColor("#1A1D23"))
        maxLines = 2
        setPadding(dp(12), dp(11), dp(12), dp(11))
        setBackgroundColor(Color.WHITE)
        setOnClickListener { onPick(text) }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(6)
        layoutParams = lp
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
