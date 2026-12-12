package com.wuyouai.ime.lm

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.wuyouai.ime.R
import com.wuyouai.ime.settings.SettingsActivity

/**
 * 校准模型选择页（二级页面）。
 *
 * 首次进入软件、或用户从设置里主动点进来时展示：
 *  - 顶部显示本机运行内存（只用 ActivityManager 读取，**不申请任何权限**）；
 *  - 三个选项：自动识别推荐 / 轻量版 4.25 MB / 标准版 25.5 MB；
 *  - 选定后写入本地配置，键盘下一次查询即按新档位工作。
 */
class ModelPickerActivity : AppCompatActivity() {

    private var selected: String = Calibration.MODE_AUTO
    private lateinit var optionRows: LinearLayout
    private val rowViews = ArrayList<LinearLayout>()
    private val rowModes = ArrayList<String>()
    private var statusRow: TextView? = null

    // ---- 设计令牌 ----
    private val bg = Color.parseColor("#F4F6F9")
    private val card = Color.WHITE
    private val ink = Color.parseColor("#12141A")
    private val muted = Color.parseColor("#8C93A0")
    private val accent = Color.parseColor("#3B6EA5")
    private val line = Color.parseColor("#E7EAF0")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Calibration.attach(this)
        selected = Calibration.mode

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(32))
        }
        scroll.addView(col, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        col.addView(TextView(this).apply {
            text = "选择校准模型"
            textSize = 26f
            setTextColor(ink)
            setTypeface(typeface, Typeface.BOLD)
        })
        col.addView(TextView(this).apply {
            text = "让输入法更懂你要打的整句，全程离线运行"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(6), 0, dp(18))
        })

        col.addView(buildDeviceCard())
        col.addView(sectionTitle("模型档位"))

        optionRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        col.addView(optionRows)

        addOption(Calibration.MODE_AUTO, "自动识别推荐",
            "按本机运行内存自动选择：4 GB 及以下用轻量版，4 GB 以上用标准版")
        addOption(LmTier.LIGHT.id, "${LmTier.LIGHT.label} · ${LmTier.LIGHT.sizeText}",
            LmTier.LIGHT.summary)
        addOption(LmTier.STANDARD.id, "${LmTier.STANDARD.label} · ${LmTier.STANDARD.sizeText}",
            LmTier.STANDARD.summary)
        addOption(LmTier.QWEN.id, "${LmTier.QWEN.label} · ${LmTier.QWEN.sizeText}",
            LmTier.QWEN.summary)
        col.addView(buildQwenImportRow())

        col.addView(TextView(this).apply {
            text = "模型权重来自开源项目 chinese-ime-lm（Apache-2.0），已内置在安装包里，" +
                "运行时不需要联网，也不会把输入内容发到任何地方。"
            textSize = 11.5f
            setTextColor(muted)
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(4), dp(16), dp(4), 0)
        })

        col.addView(Button(this).apply {
            text = "开始使用"
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(accent, 14f, 0, 0)
            setPadding(0, dp(14), 0, dp(14))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = dp(24)
            layoutParams = lp
            setOnClickListener { confirm() }
        })

        setContentView(scroll)
        refreshQwenStatus()
        refreshSelection()
    }


    /** 高配版入口行：状态 + 跳转到下载/导入教程页 */
    private fun buildQwenImportRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(card, 16f, 0, 0)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
            isClickable = true
            isFocusable = true
            setOnClickListener { openQwenGuide() }
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = "下载与导入教程"
            textSize = 13f
            setTextColor(ink)
        })
        val status = TextView(this).apply {
            textSize = 11.5f
            setTextColor(muted)
            setPadding(0, dp(4), 0, 0)
        }
        statusRow = status
        texts.addView(status)
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 17f
            setTextColor(Color.parseColor("#B4BAC4"))
            setPadding(dp(8), 0, 0, 0)
        })
        return row
    }

    private fun openQwenGuide() {
        val model = QwenModel.autoSelect(this)
        startActivity(Intent(this, QwenGuideActivity::class.java)
            .putExtra(QwenGuideActivity.EXTRA_MODEL, model.id))
    }

    private fun refreshQwenStatus() {
        val status = statusRow ?: return
        val imported = Calibration.importedQwen(this)
        status.text = when {
            imported != null -> "已导入 ${imported.label}（${imported.importedSizeText(this)}）"
            DeviceProfile.meetsRecommendedForQwen(this) -> "未导入 · 推荐 ${QwenModel.LARGE.label}（${QwenModel.LARGE.sizeText}）"
            else -> "未导入 · 本机建议 ${QwenModel.SMALL.label}（${QwenModel.SMALL.sizeText}）"
        }
        status.setTextColor(if (imported != null) accent else muted)
    }

    private fun buildDeviceCard(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(card, 16f, 0, 0)
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        box.addView(TextView(this).apply {
            text = "本机信息"
            textSize = 13f
            setTextColor(muted)
            setTypeface(typeface, Typeface.BOLD)
        })
        box.addView(TextView(this).apply {
            text = "运行内存 ${DeviceProfile.ramLabel(this@ModelPickerActivity)}"
            textSize = 17f
            setTextColor(ink)
            setPadding(0, dp(6), 0, dp(2))
        })
        val rec = Calibration.recommendedTier(this@ModelPickerActivity)
        box.addView(TextView(this).apply {
            text = "芯片 ${DeviceProfile.socName()} · ${DeviceProfile.socTierLabel()}"
            textSize = 12.5f
            setTextColor(muted)
            setPadding(0, dp(4), 0, 0)
        })
        box.addView(TextView(this).apply {
            text = "自动识别推荐：${rec.label}（${rec.sizeText}）"
            textSize = 12.5f
            setTextColor(accent)
            setPadding(0, dp(4), 0, 0)
        })
        box.addView(TextView(this).apply {
            text = "识别方式：读取系统上报的总物理内存，不申请任何权限。"
            textSize = 11.5f
            setTextColor(muted)
            setPadding(0, dp(8), 0, 0)
        })
        return box
    }

    private fun sectionTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(muted)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(4), dp(22), dp(4), dp(8))
    }

    private fun addOption(mode: String, title: String, desc: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(card, 16f, 0, 0)
            setPadding(dp(16), dp(15), dp(16), dp(15))
            setOnClickListener {
                if (mode == LmTier.QWEN.id) {
                    requestQwen()
                } else {
                    selected = mode
                    refreshSelection()
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        textCol.addView(TextView(this).apply {
            text = title
            textSize = 15f
            setTextColor(ink)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        textCol.addView(TextView(this).apply {
            text = desc
            textSize = 11.5f
            setTextColor(muted)
            setPadding(0, dp(4), 0, 0)
            setLineSpacing(dp(3).toFloat(), 1f)
        })
        row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val mark = TextView(this).apply {
            text = ""
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply {
                marginStart = dp(12)
            }
        }
        row.addView(mark)
        row.tag = mark
        rowModes.add(mode)

        optionRows.addView(row)
        rowViews.add(row)
    }

    private fun refreshSelection() {
        for (i in rowViews.indices) {
            val row = rowViews[i]
            val mark = row.tag as TextView
            val on = rowModes[i] == selected
            row.background = if (on) {
                roundedStroke(card, 16f, 1.5f, accent)
            } else {
                rounded(card, 16f, 0, 0)
            }
            if (on) {
                mark.text = "✓"
                mark.background = rounded(accent, 11f, 0, 0)
            } else {
                mark.text = ""
                mark.background = ring(line)
            }
        }
    }


    /**
     * 高配版门控。
     *
     * 口径（用户要求）：
     *  - 满足推荐配置（骁龙 888 / 8 Gen1+ 或天玑 9000 / 8300+ 且 ≥ 8 GB）：直接可选；
     *  - 满足最低配置但不到推荐：可以开启，但要弹二级确认，勾选「知道了」才继续；
     *  - 连最低配置都不到：不允许开启。
     */
    private fun requestQwen() {
        if (!Calibration.QWEN_ENGINE_READY) {
            val imported = Calibration.importedQwen(this)
            showNotice(
                "高配版暂不可用",
                if (imported == null) {
                    "还没有导入 Qwen 模型文件。\n" +
                        "点「下载与导入教程」可以看到直链与详细步骤。\n" +
                        "在此之前选择高配版会自动使用标准版。"
                } else {
                    "已导入 ${imported.label}（${imported.importedSizeText(this)}），但推理引擎尚未接入。\n" +
                        "现在选择高配版会自动使用标准版。"
                }
            ) { markQwenChosen() }
            return
        }
        if (!DeviceProfile.meetsMinimumForQwen(this)) {
            showNotice(
                "设备配置过低",
                "高配版最低需要 4 GB 以上内存，且芯片不低于骁龙 865 / 天玑 1200 同级。\n" +
                    "当前设备：${DeviceProfile.ramLabel(this)} · ${DeviceProfile.socName()}"
            ) { }
            return
        }
        if (DeviceProfile.meetsRecommendedForQwen(this)) {
            selected = LmTier.QWEN.id
            refreshSelection()
            return
        }
        confirmQwenRisk()
    }

    /** 满足最低但不满足推荐时的风险确认（必须勾选才能继续） */
    private fun confirmQwenRisk() {
        val check = android.widget.CheckBox(this).apply {
            text = "知道了，卡死不会追究输入法责任"
            textSize = 13f
            setTextColor(ink)
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("您的设备不满足推荐配置需求")
            .setMessage(
                "可以正常开启，但实际使用可能会卡顿卡死。\n\n" +
                    "推荐配置：骁龙 888 / 8 Gen 1 及以上，或天玑 9000 / 8300 及以上，内存 8 GB。\n" +
                    "当前设备：${DeviceProfile.ramLabel(this)} · ${DeviceProfile.socName()}\n\n" +
                    "开启后如果一次决策超过 1.5 秒，会自动降级为上一级模型。"
            )
            .setView(check)
            .setNegativeButton("取消", null)
            .setPositiveButton("开启", null)
            .create()
        dialog.setOnShowListener {
            val ok = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
            ok.isEnabled = false
            check.setOnCheckedChangeListener { _, checked -> ok.isEnabled = checked }
            ok.setOnClickListener {
                selected = LmTier.QWEN.id
                refreshSelection()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showNotice(title: String, message: String, onOk: () -> Unit) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("知道了") { _, _ -> onOk() }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 引擎未接入时，选高配也记录为已选择（实际跑标准版） */
    private fun markQwenChosen() {
        selected = LmTier.QWEN.id
        refreshSelection()
    }

    private fun confirm() {
        Calibration.saveMode(this, selected)
        getSharedPreferences("wuyou_boot", MODE_PRIVATE).edit()
            .putBoolean("lm_chosen", true)
            .apply()
        startActivity(Intent(this, SettingsActivity::class.java))
        finish()
    }

    private fun rounded(color: Int, radiusDp: Float, strokeWidth: Int, strokeColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            if (strokeWidth > 0) setStroke(dp(strokeWidth), strokeColor)
        }
    }

    private fun roundedStroke(color: Int, radiusDp: Float, strokeDp: Float, strokeColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            setStroke(dp(strokeDp).coerceAtLeast(1), strokeColor)
        }
    }

    private fun ring(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(dp(1), color)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        /** 用户是否已经做过模型选择 */
        fun hasChosen(activity: android.content.Context): Boolean =
            activity.getSharedPreferences("wuyou_boot", android.content.Context.MODE_PRIVATE)
                .getBoolean("lm_chosen", false)
    }
}
