package com.wuyouai.ime.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.wuyouai.ime.prediction.Candidate
import com.wuyouai.ime.themes.KeyboardTheme
import com.wuyouai.ime.themes.ThemeManager

/**
 * 候选词栏。
 *
 * 视觉：胶囊候选，首选带淡强调色底 + 强调色文字，其余为中性文字；
 * 右侧一个圆形「更多」按钮。整体横向可滑动。
 */
class CandidateBarView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var candidates: List<Candidate> = emptyList()
    private var scrollX = 0f
    private var lastTouchX = 0f
    private var isScrolling = false
    private var curIndex = 0

    var onCandidateSelected: ((Candidate) -> Unit)? = null
    var onExpandMore: (() -> Unit)? = null

    private var theme: KeyboardTheme = ThemeManager.byId("pure_white")

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val activeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val activeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val moreBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val morePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private data class Item(val candidate: Candidate, val rect: RectF)
    private var items: List<Item> = emptyList()

    private val density: Float get() = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    /** 右侧「更多」区域宽度 */
    private val moreWidth: Float get() = dp(46f)

    /** 胶囊内左右留白 */
    private val pillPadH: Float get() = dp(14f)
    /** 胶囊之间的间隙 */
    private val pillGap: Float get() = dp(6f)

    init {
        setBackgroundColor(0x00000000)
        activeTextPaint.isFakeBoldText = true
    }

    fun setTheme(t: KeyboardTheme) {
        theme = t
        textPaint.color = t.candidateText
        activeTextPaint.color = t.accent
        activeBgPaint.color = withAlpha(t.accent, 0x1A)
        moreBgPaint.color = withAlpha(t.keyText, 0x0D)
        morePaint.color = withAlpha(t.candidateText, 0xB0)
        morePaint.strokeWidth = dp(1.6f)
        invalidate()
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (alpha shl 24) or (color and 0x00FFFFFF)

    fun setCandidates(list: List<Candidate>) {
        candidates = list
        scrollX = 0f
        layoutItems()
        invalidate()
    }

    private fun textOf(c: Candidate): String = c.text

    /** 胶囊高度：占栏高约 74%，上下各留一点呼吸空间 */
    private fun pillHeight(): Float = (height * 0.74f).coerceAtMost(dp(38f))

    private fun layoutItems() {
        val out = mutableListOf<Item>()
        if (height <= 0) {
            items = out
            return
        }
        val textSize = pillHeight() * 0.44f
        if (textSize <= 0f) {
            items = out
            return
        }
        textPaint.textSize = textSize
        val h = pillHeight()
        val top = (height - h) / 2f
        val bottom = top + h
        var x = dp(10f) + scrollX
        val limit = width - moreWidth

        candidates.forEach { cand ->
            val label = textOf(cand)
            val w = textPaint.measureText(label) + pillPadH * 2
            if (x + w > -w && x < limit) {
                out.add(Item(cand, RectF(x, top, x + w, bottom)))
            }
            x += w + pillGap
        }
        items = out
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutItems()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(theme.candidateBarBg)

        val pillRadius = pillHeight() / 2f
        items.forEachIndexed { idx, item ->
            val isFirst = idx == 0
            if (isFirst) {
                canvas.drawRoundRect(item.rect, pillRadius, pillRadius, activeBgPaint)
            }
            val paint = if (isFirst) activeTextPaint else textPaint
            paint.textSize = pillHeight() * 0.44f
            paint.textAlign = Paint.Align.CENTER
            val fm = paint.fontMetrics
            val baseline = item.rect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(textOf(item.candidate), item.rect.centerX(), baseline, paint)
        }

        // 有候选时才显示右侧展开按钮，避免空栏上出现孤零零的符号
        if (candidates.isNotEmpty()) {
            val r = dp(13f)
            val cx = width - moreWidth / 2f
            val cy = height / 2f
            canvas.drawCircle(cx, cy, r, moreBgPaint)
            // 一个向下的 V 形箭头
            morePaint.strokeWidth = dp(1.6f)
            canvas.drawLine(cx - dp(4f), cy - dp(1.5f), cx, cy + dp(2.5f), morePaint)
            canvas.drawLine(cx, cy + dp(2.5f), cx + dp(4f), cy - dp(1.5f), morePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                isScrolling = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastTouchX
                if (kotlin.math.abs(dx) > dp(5f)) {
                    isScrolling = true
                    scrollX += dx
                    if (scrollX > 0f) scrollX = 0f
                    lastTouchX = event.x
                    layoutItems()
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!isScrolling) {
                    val x = event.x
                    val y = event.y
                    items.firstOrNull { it.rect.contains(x, y) }?.let {
                        curIndex = candidates.indexOf(it.candidate)
                        onCandidateSelected?.invoke(it.candidate)
                        return true
                    }
                    if (x > width - moreWidth && candidates.isNotEmpty()) {
                        onExpandMore?.invoke()
                        return true
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
