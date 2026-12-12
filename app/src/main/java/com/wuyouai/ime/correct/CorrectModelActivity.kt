package com.wuyouai.ime.correct

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.wuyouai.ime.settings.SettingsActivity
import com.wuyouai.ime.settings.SettingsManager

/**
 * 纠错模型选择页（二级页面，在校准模型后面）。
 *
 * 三个档位：关闭 / 仅 TFLite（常驻逐键纠错）/ TFLite + MacBERT（候选精修）。
 * 同时提供 MacBERT 权重的下载地址与导入入口。
 */
class CorrectModelActivity : AppCompatActivity() {

    private lateinit var root: LinearLayout
    private var mode = CorrectEngine.Mode.SEQ2SEQ

    private val bg = Color.parseColor("#F4F6F9")
    private val ink = Color.parseColor("#12141A")
    private val ink2 = Color.parseColor("#5A6472")
    private val muted = Color.parseColor("#8C93A0")
    private val accent = Color.parseColor("#3B6EA5")
    private val warn = Color.parseColor("#B4541E")

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        Toast.makeText(this, "正在导入 MacBERT 权重…", Toast.LENGTH_LONG).show()
        Thread {
            val msg = CorrectEngine.importBert(this, uri)
            runOnUiThread {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                render()
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = CorrectEngine.Mode.from(SettingsManager.get(this).cachedCorrectModel)
        render()
    }

    private fun render() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(26), dp(20), dp(32))
        }
        scroll.addView(root)
        setContentView(scroll)

        header()
        explain()
        modeSwitch()
        bertSection()
        footer()
    }

    private fun header() {
        root.addView(text("选择纠错模型", 25f, ink, bold = true))
        root.addView(text(
            "两层配合：第一层 TFLite 逐键纠错（常驻、<10ms），" +
                "第二层 MacBERT 候选精修（停顿后触发）。",
            13f, ink2, topDp = 8
        ))
    }

    private fun explain() {
        val card = card()
        card.addView(text("纠错模型分层", 13f, ink, bold = true))
        listOf(
            "第一层" to "TFLite 拼音 Seq2Seq · 1.5 MB · <10ms · 逐键常驻",
            "第二层" to "MacBERT4CSC INT8 · 约 100 MB · 候选精修 · 停顿后触发"
        ).forEach { (k, v) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, 0)
            }
            row.addView(text(k, 12f, accent, bold = true))
            row.addView(text(v, 12.5f, ink2, leftDp = 8))
            card.addView(row)
        }
        root.addView(card)
    }

    private fun modeSwitch() {
        root.addView(text("选择档位", 13f, muted, bold = true, topDp = 20))
        listOf(
            Triple(CorrectEngine.Mode.OFF, "关闭", "不使用纠错模型"),
            Triple(CorrectEngine.Mode.SEQ2SEQ, "仅 TFLite 逐键纠错", "1.5MB 常驻，最快，适合低配"),
            Triple(CorrectEngine.Mode.BOTH, "TFLite + MacBERT", "逐键纠错 + 候选精修，效果最好")
        ).forEach { (m, title, desc) ->
            val selected = m == mode
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (selected) outline(Color.WHITE, 16f, accent, 1.5f)
                else solid(Color.WHITE, 16f)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                setOnClickListener {
                    mode = m
                    CorrectEngine.setMode(m)
                    SettingsManager.get(this@CorrectModelActivity)
                        .set(SettingsManager.KEY_CORRECT_MODEL, m.name.lowercase())
                    render()
                }
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(title, 15f, ink, bold = true))
            col.addView(text(desc, 11.5f, muted, topDp = 4))
            row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (selected) {
                row.addView(text("✓", 13f, Color.WHITE, gravity = Gravity.CENTER).apply {
                    background = pill(accent)
                    layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
                })
            }
            root.addView(row)
        }
    }

    /** MacBERT 权重下载 + 导入 */
    private fun bertSection() {
        root.addView(text("MacBERT 权重（已内置，约 100 MB）", 13f, muted, bold = true, topDp = 20))

        val card = card()
        card.addView(text("已随安装包内置，无需下载。", 14f, ink))
        card.addView(text(
            "第二层 MacBERT4CSC INT8 已内置在 assets，首次启用时自动释放到私有目录。\n" +
                "模型 Apache-2.0，本地推理，不联网。",
            11.5f, muted, topDp = 6
        ))
        root.addView(card)
    }

    private fun footer() {
        root.addView(Button(this).apply {
            text = "完成"
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = solid(accent, 14f)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(28) }
            setOnClickListener {
                startActivity(Intent(this@CorrectModelActivity, SettingsActivity::class.java))
                finish()
            }
        })
    }

    // ---- 组件 ----

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = solid(Color.WHITE, 18f)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
    }

    private fun text(
        t: String, size: Float, color: Int,
        bold: Boolean = false, topDp: Int = 0, leftDp: Int = 0, gravity: Int = -1
    ): TextView = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        if (gravity != -1) this.gravity = gravity
        setPadding(dp(leftDp), dp(topDp), 0, 0)
        setLineSpacing(dp(3).toFloat(), 1f)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun solid(color: Int, radiusDp: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = dp(radiusDp.toInt()).toFloat()
    }

    private fun outline(color: Int, radiusDp: Float, strokeColor: Int, widthDp: Float) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            setStroke(dp(widthDp).coerceAtLeast(1), strokeColor)
        }

    private fun pill(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = 999f
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()
}