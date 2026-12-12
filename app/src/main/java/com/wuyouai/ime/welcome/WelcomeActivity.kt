package com.wuyouai.ime.welcome

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.wuyouai.ime.R
import com.wuyouai.ime.settings.SettingsManager

/** 引导页总页数：6 页 */
private const val PAGE_COUNT = 6

/**
 * 首次启动引导，6 页：
 * 1 欢迎  2 协议确认  3 开始使用  4 启用输入法  5 官网  6 完成
 *
 * 三份法律文本各有独立入口，隐私相关开关单独列出，
 * 不使用「同意全部」这类捆绑式同意。
 */
class WelcomeActivity : AppCompatActivity() {

    private lateinit var pager: ViewPager2
    private lateinit var btn: TextView
    private lateinit var dots: LinearLayout
    private val dotViews = mutableListOf<View>()

    /** 第二页单独的三项确认状态（不捆绑） */
    private var agreePrivacy = false
    private var agreeTerms = false
    private var agreeDisclaimer = false

    // ---- 设计令牌 ----
    private val ink = Color.parseColor("#12141A")
    private val ink2 = Color.parseColor("#5A6472")
    private val muted = Color.parseColor("#8C93A0")
    private val accent = Color.parseColor("#3B6EA5")
    private val accentSoft = Color.parseColor("#EAF1F8")
    private val line = Color.parseColor("#E7EAF0")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_welcome)

        pager = findViewById(R.id.welcome_pager)
        btn = findViewById(R.id.welcome_btn)
        dots = findViewById(R.id.dots_container)

        pager.adapter = PageAdapter()
        pager.isUserInputEnabled = true
        pager.offscreenPageLimit = 1

        buildDots()
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateUi(position)
            }
        })

        btn.setOnClickListener {
            val cur = pager.currentItem
            when {
                cur < PAGE_COUNT - 1 -> pager.currentItem = cur + 1
                else -> finishGuide()
            }
        }

        updateUi(0)
    }

    private fun buildDots() {
        dots.removeAllViews()
        dotViews.clear()
        for (i in 0 until PAGE_COUNT) {
            val v = View(this)
            val lp = LinearLayout.LayoutParams(dp(6), dp(6))
            lp.marginStart = dp(4)
            lp.marginEnd = dp(4)
            v.layoutParams = lp
            dots.addView(v)
            dotViews.add(v)
        }
    }

    private fun updateUi(position: Int) {
        dotViews.forEachIndexed { i, v ->
            val active = i == position
            // 当前页是拉长的胶囊，其余是圆点
            v.setBackground(
                if (active) pill(accent) else pill(Color.parseColor("#D3DAE3"))
            )
            val lp = v.layoutParams
            if (lp is LinearLayout.LayoutParams) {
                lp.width = if (active) dp(18) else dp(6)
                lp.height = dp(6)
                v.layoutParams = lp
            }
            v.requestLayout()
        }

        btn.text = if (position < PAGE_COUNT - 1) "下一步" else "开始使用"
    }

    /** 完成引导：写入已同意标记，进入模型选择页 */
    private fun finishGuide() {
        // 三个独立确认项必须都勾选才允许进入。
        // 不做「同意全部」的捆绑同意：任何一项未同意，就不能继续。
        if (!agreePrivacy || !agreeTerms || !agreeDisclaimer) {
            android.widget.Toast.makeText(
                this,
                "请分别阅读并勾选三项协议后再继续",
                android.widget.Toast.LENGTH_LONG
            ).show()
            pager.currentItem = 1
            return
        }

        // 同步写入，保证下次启动立即生效（DataStore 是异步的，这里不适合）
        getSharedPreferences("wuyou_boot", MODE_PRIVATE).edit()
            .putBoolean("agreed", true)
            .putString("agreed_version", "2.0")
            .putLong("agreed_at", System.currentTimeMillis())
            .apply()

        // 同时写入 DataStore，供应用内其它位置读取
        val s = SettingsManager.get(this)
        s.set(SettingsManager.KEY_AGREED, true)
        s.set(SettingsManager.KEY_AGREED_VERSION, "2.0")
        s.set(SettingsManager.KEY_AGREED_AT, System.currentTimeMillis())

        // 协议确认后先让用户选校准模型（二级页面），选完它自己会进设置页
        startActivity(Intent(this, com.wuyouai.ime.lm.ModelPickerActivity::class.java))
        finish()
    }

    // ---------------- 页面构建 ----------------

    private inner class PageAdapter : RecyclerView.Adapter<PageAdapter.Holder>() {

        inner class Holder(val v: View) : RecyclerView.ViewHolder(v)

        override fun getItemCount(): Int = PAGE_COUNT

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val sv = ScrollView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                isFillViewport = true
                isVerticalScrollBarEnabled = false
            }
            val col = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(24), dp(44), dp(24), dp(16))
            }
            sv.addView(col, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            return Holder(sv)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val col = ((holder.v as ScrollView).getChildAt(0) as LinearLayout)
            col.removeAllViews()
            when (position) {
                0 -> buildWelcome(col)
                1 -> buildAgreements(col)
                2 -> buildIntro(col)
                3 -> buildEnable(col)
                4 -> buildOfficial(col)
                5 -> buildFinish(col)
            }
        }
    }

    // ---- 排版基元 ----

    private fun title(col: LinearLayout, text: String, center: Boolean = true) {
        col.addView(TextView(this).apply {
            this.text = text
            textSize = 26f
            setTextColor(ink)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = -0.01f
            gravity = if (center) Gravity.CENTER else Gravity.START
            setPadding(0, 0, 0, dp(10))
        })
    }

    private fun body(col: LinearLayout, text: String, center: Boolean = true) {
        col.addView(TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(ink2)
            gravity = if (center) Gravity.CENTER else Gravity.START
            setLineSpacing(dp(5).toFloat(), 1f)
            setPadding(0, 0, 0, dp(6))
        })
    }

    /** 一个圆角卡片容器 */
    private fun card(bg: GradientDrawable? = null, padding: Int = 18): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg ?: solid(Color.WHITE, 20f)
            setPadding(dp(padding), dp(padding - 2), dp(padding), dp(padding - 2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(5), 0, dp(5)) }
        }

    /** 小标签 */
    private fun chip(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 11.5f
        setTextColor(accent)
        gravity = Gravity.CENTER
        background = pill(accentSoft)
        setPadding(dp(11), dp(6), dp(11), dp(6))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.marginEnd = dp(6)
        layoutParams = lp
    }

    // 第 1 页：欢迎
    private fun buildWelcome(col: LinearLayout) {
        col.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(88), dp(88))
        })
        col.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(26))
        })
        title(col, "欢迎使用无忧输入法")
        body(col, "让输入回归简单，让智能留在本地，\n让隐私始终属于用户。")

        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, 0)
        }
        chips.addView(chip("完全离线"))
        chips.addView(chip("无网络权限"))
        chips.addView(chip("词库内置"))
        col.addView(chips)
    }

    // 第 2 页：三份协议独立入口（不捆绑）
    private fun buildAgreements(col: LinearLayout) {
        title(col, "请阅读以下文件")
        body(col, "开始使用前，请分别阅读并确认。\n每一项都需要你单独同意。")

        docEntry(col, "隐私政策", "应用如何处理你的输入内容与本地数据", "privacy.md", agreePrivacy) {
            agreePrivacy = it
        }
        docEntry(col, "用户使用协议", "使用本应用时需要遵守的约定", "terms.md", agreeTerms) {
            agreeTerms = it
        }
        docEntry(col, "免责声明", "输入结果的辅助性质与责任范围", "disclaimer.md", agreeDisclaimer) {
            agreeDisclaimer = it
        }

        col.addView(TextView(this).apply {
            text = "不同意非必要的数据处理或权限申请时，\n你可以选择不使用本应用，我们不会以捆绑同意的方式强迫你接受。"
            textSize = 11.5f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(4), dp(18), dp(4), 0)
        })
    }

    /** 一个文档条目：标题 + 摘要 + 「查看全文」+ 独立勾选 */
    private fun docEntry(
        col: LinearLayout,
        name: String,
        summary: String,
        asset: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ) {
        val box = card(solid(Color.WHITE, 20f), 18)

        box.addView(TextView(this).apply {
            text = name
            textSize = 15.5f
            setTextColor(ink)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        box.addView(TextView(this).apply {
            text = summary
            textSize = 12f
            setTextColor(muted)
            setPadding(0, dp(4), 0, dp(10))
        })

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        row.addView(TextView(this).apply {
            text = "查看全文"
            textSize = 13f
            setTextColor(accent)
            setPadding(0, dp(6), 0, dp(6))
            setOnClickListener {
                startActivity(Intent(this@WelcomeActivity, DocActivity::class.java)
                    .putExtra(DocActivity.EXTRA_ASSET, asset)
                    .putExtra(DocActivity.EXTRA_TITLE, name))
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        row.addView(CheckBox(this).apply {
            text = "我已阅读并同意"
            textSize = 12.5f
            isChecked = checked
            setTextColor(ink2)
            setOnCheckedChangeListener { _, isChecked ->
                onChange(isChecked)
                box.background = if (isChecked) {
                    stroke(Color.WHITE, 20f, accent, 1.5f)
                } else {
                    solid(Color.WHITE, 20f)
                }
            }
        })

        box.addView(row)
        col.addView(box)
    }

    // 第 3 页：核心特性
    private fun buildIntro(col: LinearLayout) {
        title(col, "这些能力都在本地")
        body(col, "无需联网，飞行模式下功能完整可用。")

        feature(col, "1", "33.7 万词本地词库", "内置真实词表，长句输入按词频与上下文择优")
        feature(col, "2", "拼音纠错与模糊音", "少打字母、zh/z 不分也能出正确候选")
        feature(col, "3", "本地个性化学习", "只记录在你的设备上，从不外传")
        feature(col, "4", "语言模型校准", "整句候选按上下文重新排序，模型随包内置")

        // 学习期提示：前几天预测会不准，因为模型在本地学习用户习惯
        val notice = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = solid(accentSoft, 18f)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(18) }
        }
        notice.addView(TextView(this).apply {
            text = "亲爱的用户"
            textSize = 15f
            setTextColor(ink)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        notice.addView(TextView(this).apply {
            text = "键盘前几天可能预判不准确，是因为它正在学习您的使用习惯，" +
                "以便更好地符合您个人的输入习惯。"
            textSize = 13f
            setTextColor(ink2)
            setLineSpacing(dp(5).toFloat(), 1f)
            setPadding(0, dp(8), 0, 0)
        })
        notice.addView(TextView(this).apply {
            text = "学习数据只存储在您的设备本地，不会上传。\n本应用没有申请联网权限。"
            textSize = 12.5f
            setTextColor(accent)
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(0, dp(10), 0, 0)
        })
        col.addView(notice)

        // 震动强度：引导时就能选，直接试到手感合适
        col.addView(TextView(this).apply {
            text = "按键震动"
            textSize = 13f
            setTextColor(muted)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(4), dp(22), dp(4), dp(8))
        })
        val prefs = com.wuyouai.ime.settings.SettingsManager.get(this)
        val strengthBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = solid(Color.WHITE, 16f)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val options = listOf(
            "off" to "无",
            "default" to "系统默认",
            "high" to "高"
        )
        val chips = ArrayList<Pair<String, TextView>>()
        options.forEach { (id, label) ->
            val chip = TextView(this).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    prefs.set(com.wuyouai.ime.settings.SettingsManager.KEY_VIBRATE_STRENGTH, id)
                    prefs.cachedVibrateStrength = id
                    updateChips(chips, id)
                    if (id != "off") {
                        com.wuyouai.ime.keyboard.VibratorHelper.vibrate(
                            this@WelcomeActivity, 12,
                            com.wuyouai.ime.keyboard.VibratorHelper.Strength.from(id)
                        )
                    }
                }
            }
            chips.add(id to chip)
            strengthBox.addView(chip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        col.addView(strengthBox)
        updateChips(chips, prefs.cachedVibrateStrength)
    }

    /** 高亮当前选中的震动档位 */
    private fun updateChips(chips: List<Pair<String, TextView>>, current: String) {
        chips.forEach { (id, view) ->
            val on = id == current
            view.setTextColor(if (on) Color.WHITE else ink2)
            view.background = if (on) pill(accent) else pill(Color.TRANSPARENT)
        }
    }

    private fun feature(col: LinearLayout, index: String, head: String, desc: String) {
        val box = card(solid(Color.WHITE, 20f), 16)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = index
            textSize = 13f
            setTextColor(accent)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = pill(accentSoft)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
        })

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(TextView(this).apply {
            text = head
            textSize = 15f
            setTextColor(ink)
        })
        texts.addView(TextView(this).apply {
            text = desc
            textSize = 12f
            setTextColor(muted)
            setPadding(0, dp(3), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(row)
        col.addView(box)
    }

    // 第 4 页：启用输入法
    private fun buildEnable(col: LinearLayout) {
        title(col, "两步启用输入法")
        body(col, "请按顺序完成，之后即可用无忧输入法打字。")

        step(col, "1", "启用无忧输入法", "在系统设置的输入法列表里勾选本输入法") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        step(col, "2", "设为默认输入法", "在「当前输入法」中选择无忧输入法") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        col.addView(TextView(this).apply {
            text = "也可以稍后在应用首页完成这两步。"
            textSize = 12f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })
    }

    private fun step(col: LinearLayout, index: String, head: String, desc: String, onClick: () -> Unit) {
        val box = card(solid(Color.WHITE, 20f), 16)
        box.setOnClickListener { onClick() }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = index
            textSize = 14f
            setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = pill(accent)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
        })

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(TextView(this).apply {
            text = head
            textSize = 15f
            setTextColor(ink)
        })
        texts.addView(TextView(this).apply {
            text = desc
            textSize = 12f
            setTextColor(muted)
            setPadding(0, dp(3), 0, 0)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 19f
            setTextColor(Color.parseColor("#B4BAC4"))
        })
        box.addView(row)
        col.addView(box)
    }

    // 第 5 页：官网
    private fun buildOfficial(col: LinearLayout) {
        title(col, "官方网站")
        body(col, "了解更新动态、使用说明与反馈渠道。")

        val box = card(solid(Color.WHITE, 20f), 20)
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setOnClickListener { openOfficial() }
        box.addView(TextView(this).apply {
            text = "wuyouai.gemigo.app"
            textSize = 16f
            setTextColor(accent)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = "点击由系统浏览器打开"
            textSize = 11.5f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        })
        col.addView(box)

        col.addView(TextView(this).apply {
            text = "无忧输入法自身不持有网络权限，\n不会代为发起任何网络请求。"
            textSize = 12f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(6), dp(16), dp(6), 0)
        })
    }

    private fun openOfficial() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(OFFICIAL_SITE)))
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, OFFICIAL_SITE, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    // 第 6 页：完成
    private fun buildFinish(col: LinearLayout) {
        col.addView(TextView(this).apply {
            text = "✓"
            textSize = 30f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = pill(accent)
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
        })
        col.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(24))
        })
        title(col, "一切就绪")
        body(col, "无忧输入法已经准备好。\n现在开始，让输入更简单一点。")

        col.addView(TextView(this).apply {
            text = "本地输入 · 隐私优先 · 永不联网"
            textSize = 12.5f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, 0)
        })
    }

    // ---- 图形工具 ----

    private fun solid(color: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp.toInt()).toFloat()
        }

    private fun stroke(color: Int, radiusDp: Float, strokeColor: Int, widthDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            setStroke(dp(widthDp).coerceAtLeast(1), strokeColor)
        }

    private fun pill(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = 999f
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val OFFICIAL_SITE = "https://wuyouai.gemigo.app/"
    }
}
