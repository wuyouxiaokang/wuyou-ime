package com.wuyouai.ime.lm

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
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.wuyouai.ime.R

/**
 * 高配版模型下载与导入教程页（二级页面）。
 *
 * 应用没有网络权限，所以这里只提供**直链 + 一键复制**，
 * 用户自己到浏览器下载，再回到这里用系统文件选择器导入。
 *
 * 注意：本页所有可点区域都用 [Button] 或显式 setClickable 的带底色容器，
 * 避免「看着像按钮但点不动」。
 */
class QwenGuideActivity : AppCompatActivity() {

    private lateinit var root: LinearLayout
    private var model: QwenModel = QwenModel.SMALL

    private val bg = Color.parseColor("#F4F6F9")
    private val ink = Color.parseColor("#12141A")
    private val ink2 = Color.parseColor("#5A6472")
    private val muted = Color.parseColor("#8C93A0")
    private val accent = Color.parseColor("#3B6EA5")
    private val accentSoft = Color.parseColor("#EAF1F8")
    private val warn = Color.parseColor("#B4541E")
    private val warnSoft = Color.parseColor("#FBEEE5")

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        Toast.makeText(this, "正在导入，请不要退出…", Toast.LENGTH_LONG).show()
        Thread {
            val msg = try {
                Calibration.importQwen(this, uri, model)
            } catch (t: Throwable) {
                "导入失败：${t.message}"
            }
            runOnUiThread {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                render()
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = QwenModel.byId(intent.getStringExtra(EXTRA_MODEL)) ?: QwenModel.autoSelect(this)
        render()
    }

    private fun render() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(26), dp(20), dp(32))
        }
        scroll.addView(root, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        setContentView(scroll)

        header()
        deviceCard()
        modelSwitch()
        steps()
        urlSection()
        importSection()
        warningNote()
    }

    // ---------- 各区块 ----------

    private fun header() {
        root.addView(text("高配版模型", 25f, ink, bold = true))
        root.addView(text(
            "Qwen 语言模型能让整句候选排得更准，但体积大、对芯片要求高。\n" +
                "本应用没有网络权限，需要你自己下载后导入。",
            13f, ink2, topDp = 8
        ))
    }

    private fun deviceCard() {
        val card = card()
        card.addView(text("你的设备", 11.5f, muted))
        card.addView(text(
            "${DeviceProfile.ramLabel(this)} · ${DeviceProfile.socName()}",
            16f, ink, topDp = 4
        ))
        val meets = DeviceProfile.meetsRecommendedForQwen(this)
        card.addView(text(
            if (meets) "达到推荐配置，可以选 ${QwenModel.LARGE.label}"
            else "未达推荐配置，只能选 ${QwenModel.SMALL.label}",
            12f, if (meets) accent else warn, topDp = 4
        ))
        root.addView(card)
    }

    private fun modelSwitch() {
        root.addView(sectionTitle("选择模型"))
        QwenModel.entries.forEach { m ->
            val allowed = QwenModel.canChoose(this, m)
            val selected = m == model
            val imported = m.isImported(this)

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (selected) outline(Color.WHITE, 16f, accent, 1.5f)
                else solid(Color.WHITE, 16f)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                isClickable = true
                isFocusable = true
                alpha = if (allowed) 1f else 0.55f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                setOnClickListener {
                    if (!allowed) {
                        toast("该机型未达推荐配置，只能选 ${QwenModel.SMALL.label}")
                    } else {
                        model = m
                        render()
                    }
                }
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text("${m.label} · ${m.sizeText}", 15f, ink, bold = true))
            col.addView(text(
                when {
                    !allowed -> "未达推荐配置，不可选"
                    imported -> "已导入 ${m.importedSizeText(this)}"
                    m.requiresRecommended -> "推荐配置机型可选，更准但更慢"
                    else -> "低配机型可选，体积更小"
                },
                11.5f, when {
                    !allowed -> warn
                    imported -> accent
                    else -> muted
                }, topDp = 4
            ))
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

    private fun steps() {
        root.addView(sectionTitle("操作步骤"))
        val card = card()
        listOf(
            "1" to "点下面的「复制下载地址」",
            "2" to "到浏览器粘贴并下载 ${model.fileName}",
            "3" to "回到这一页，点「选择文件并导入」",
            "4" to "在文件选择器里选中刚下载的文件"
        ).forEach { (num, label) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(7), 0, dp(7))
            }
            row.addView(text(num, 12f, accent, bold = true, gravity = Gravity.CENTER).apply {
                background = pill(accentSoft)
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
            })
            row.addView(text(label, 13.5f, ink2, leftDp = 12))
            card.addView(row)
        }
        root.addView(card)
    }

    private fun urlSection() {
        root.addView(sectionTitle("下载地址"))

        // 主地址
        val primary = card()
        primary.addView(text("主地址 · ModelScope（国内直连）", 11.5f, muted))
        primary.addView(urlBox(model.primaryUrl()))
        primary.addView(actionButton("复制下载地址", filled = true) {
            copy(model.primaryUrl())
        }, buttonParams(topDp = 10))
        primary.addView(actionButton("在浏览器打开", filled = false) {
            openInBrowser(model.primaryUrl())
        }, buttonParams(topDp = 8))
        root.addView(primary)

        // 备用地址
        val mirror = card()
        mirror.addView(text("备用地址 · HF 镜像（主地址慢就用这个）", 11.5f, muted))
        mirror.addView(urlBox(model.mirrorUrl()))
        mirror.addView(actionButton("复制备用地址", filled = false) {
            copy(model.mirrorUrl())
        }, buttonParams(topDp = 10))
        mirror.addView(text("文件：${model.fileName} · ${model.sizeText}", 11.5f, muted, topDp = 10))
        root.addView(mirror)
    }

    private fun importSection() {
        root.addView(sectionTitle("导入"))
        val card = card()
        val imported = model.isImported(this)
        card.addView(text(
            if (imported) "已导入 ${model.importedSizeText(this)}" else "尚未导入",
            14f, if (imported) accent else ink
        ))
        card.addView(text(
            "导入使用系统文件选择器，不需要任何权限；文件会复制到应用私有目录，卸载即删除。",
            11.5f, muted, topDp = 6
        ))
        card.addView(actionButton("选择文件并导入", filled = true) {
            try {
                importLauncher.launch(arrayOf("*/*"))
            } catch (t: Throwable) {
                toast("无法打开文件选择器：${t.message}")
            }
        }, buttonParams(topDp = 12))
        root.addView(card)
    }

    private fun warningNote() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = outline(warnSoft, 14f, Color.parseColor("#F0D3BF"), 1f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
        }
        box.addView(text(
            "推理引擎尚未接入，导入后仍会用标准版排序。\n" +
                "即使接入，0.6B / 1.7B 在手机 CPU 上单次决策通常要数秒，" +
                "超过 1.5 秒会自动降级回标准版。",
            11.5f, warn
        ))
        root.addView(box)
    }

    // ---------- 控件 ----------

    /** 带底色的 URL 展示框：点一下也能复制 */
    private fun urlBox(url: String): View {
        val tv = TextView(this).apply {
            text = url
            textSize = 11.5f
            setTextColor(ink2)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = solid(Color.parseColor("#F4F6F9"), 10f)
            setLineSpacing(dp(3).toFloat(), 1f)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            setOnClickListener { copy(url) }
        }
        return tv
    }

    /** 真正的 Button，保证有可点外观与按压反馈 */
    private fun actionButton(label: String, filled: Boolean, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 14.5f
            isAllCaps = false
            setTextColor(if (filled) Color.WHITE else accent)
            background = if (filled) solid(accent, 14f) else outline(Color.WHITE, 14f, accent, 1.2f)
            setPadding(dp(8), dp(12), dp(8), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun buttonParams(topDp: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(topDp) }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = solid(Color.WHITE, 18f)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
    }

    private fun sectionTitle(t: String) = text(t, 13f, muted, bold = true, topDp = 20)

    private fun text(
        t: String,
        size: Float,
        color: Int,
        bold: Boolean = false,
        topDp: Int = 0,
        leftDp: Int = 0,
        gravity: Int = -1
    ): TextView = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        if (gravity != -1) this.gravity = gravity
        setPadding(dp(leftDp), dp(topDp), 0, 0)
        setLineSpacing(dp(3).toFloat(), 1f)
    }

    // ---------- 动作 ----------

    private fun copy(url: String) {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("qwen-model-url", url))
            toast("地址已复制，去浏览器粘贴下载")
        } catch (t: Throwable) {
            toast("复制失败：${t.message}")
        }
    }

    private fun openInBrowser(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (t: Throwable) {
            toast("没有可用的浏览器，请手动复制地址")
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // ---------- 图形 ----------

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

    companion object {
        const val EXTRA_MODEL = "model"
    }
}
