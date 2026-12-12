package com.wuyouai.ime.settings

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Switch
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.wuyouai.ime.R
import com.wuyouai.ime.lm.Calibration
import com.wuyouai.ime.lm.LmTier
import com.wuyouai.ime.lm.ModelPickerActivity
import com.wuyouai.ime.correct.CorrectEngine
import com.wuyouai.ime.correct.CorrectModelActivity
import com.wuyouai.ime.personalization.UserModel
import com.wuyouai.ime.storage.DictionaryDatabase
import kotlinx.coroutines.launch

/**
 * 设置中心主页。所有开关即时写入 DataStore，键盘读取后即时生效。
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: SettingsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsManager.get(this)

        // 首次启动：尚未完成协议确认时，先进引导页。
        // 用 SharedPreferences 同步读取，避免 DataStore 异步导致的判定延迟。
        val prefs = getSharedPreferences("wuyou_boot", MODE_PRIVATE)
        val agreed = prefs.getBoolean("agreed", false)
        if (!agreed) {
            startActivity(Intent(this, com.wuyouai.ime.welcome.WelcomeActivity::class.java))
            finish()
            return
        }

        // 已同意协议但还没选过校准模型：先走一次选择页（老用户升级后也会被问一次）
        if (!ModelPickerActivity.hasChosen(this)) {
            startActivity(Intent(this, ModelPickerActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_settings)

        // 学习期提示：只用弹窗一次。
        // 老用户升级后也会看到第一次，之后不再打扰。
        maybeShowLearningHint()

        // 启用输入法
        findViewById<android.view.View>(R.id.btn_enable_ime).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        // 设为默认：跳转到输入法设置页，用户在其中选择
        findViewById<android.view.View>(R.id.btn_set_default).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            Toast.makeText(this, "请在列表中点击\"无忧输入法\"，然后勾选\"默认使用\"", Toast.LENGTH_LONG).show()
        }
        // 校准模型
        findViewById<android.view.View>(R.id.btn_lm).setOnClickListener {
            startActivity(Intent(this, ModelPickerActivity::class.java))
        }
        findViewById<android.widget.TextView>(R.id.tv_lm_status).text = lmStatusText()

        // 纠错模型
        findViewById<android.view.View>(R.id.btn_correct_model).setOnClickListener {
            startActivity(Intent(this, CorrectModelActivity::class.java))
        }
        findViewById<android.widget.TextView>(R.id.tv_correct_status).text =
            CorrectEngine.statusText(this)

        // 键盘布局切换：全键盘 / 九键
        bindLayoutSwitch()

        // 震动强度：无 / 系统默认 / 高
        bindVibrateStrength()

        // 词库管理
        findViewById<android.view.View>(R.id.btn_dict).setOnClickListener {
            startActivity(Intent(this, DictionaryActivity::class.java))
        }
        // 主题
        findViewById<android.view.View>(R.id.btn_theme).setOnClickListener {
            startActivity(Intent(this, ThemeActivity::class.java))
        }
        // 隐私说明
        findViewById<android.view.View>(R.id.btn_privacy).setOnClickListener {
            startActivity(Intent(this, com.wuyouai.ime.privacy.PrivacyActivity::class.java))
        }
        // 官方网站（交给系统浏览器，应用本身无网络权限）
        findViewById<android.view.View>(R.id.btn_official).setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(OFFICIAL_SITE)))
            } catch (e: Exception) {
                Toast.makeText(this, OFFICIAL_SITE, Toast.LENGTH_LONG).show()
            }
        }
        // 清除学习数据
        findViewById<android.view.View>(R.id.btn_clear_data).setOnClickListener {
            UserModel.get(this).clearLearningData()
            Toast.makeText(this, "个人学习数据已清除", Toast.LENGTH_SHORT).show()
        }

        bindSwitch(R.id.sw_sound, settings.sound, SettingsManager.KEY_SOUND)
        bindSwitch(R.id.sw_vibrate, settings.vibrate, SettingsManager.KEY_VIBRATE)
        bindSwitch(R.id.sw_fuzzy, settings.fuzzy, SettingsManager.KEY_FUZZY)
        bindSwitch(R.id.sw_correct, settings.correct, SettingsManager.KEY_CORRECT)
        bindSwitch(R.id.sw_simplified, settings.simplified, SettingsManager.KEY_SIMPLIFIED)
        bindSwitch(R.id.sw_associate, settings.associate, SettingsManager.KEY_ASSOCIATE)
        bindSwitch(R.id.sw_personalize, settings.personalize, SettingsManager.KEY_PERSONALIZE)
        bindSwitch(R.id.sw_context, settings.contextPredict, SettingsManager.KEY_CONTEXT_PREDICT)
        bindSwitch(R.id.sw_privacy, settings.privacyMode, SettingsManager.KEY_PRIVACY_MODE)
        bindSwitch(R.id.sw_clipboard, settings.clipboardHistory, SettingsManager.KEY_CLIPBOARD_HISTORY)
    }




    /**
     * 首次进入（含老用户升级后的第一次）弹一次「键盘在学习」的说明。
     *
     * 为什么要弹这一次：新装的键盘前几天预测会明显不准——这在用户眼里就是「不好用」，
     * 不说清楚会直接被卸载。同时把「只存本地、不联网」讲明白，这两句是同一个承诺的两面。
     */
    private fun maybeShowLearningHint() {
        val prefs = getSharedPreferences("wuyou_boot", MODE_PRIVATE)
        if (prefs.getBoolean("seen_learning_hint", false)) return

        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(20), dp(6), dp(20), 0)
        }
        box.addView(android.widget.TextView(this).apply {
            text = "键盘前几天可能预判不准确，是因为它正在学习您的使用习惯，" +
                "以便更好地符合您个人的输入习惯。"
            textSize = 14f
            setTextColor(android.graphics.Color.parseColor("#5A6472"))
            setLineSpacing(dp(5).toFloat(), 1f)
        })
        box.addView(android.widget.TextView(this).apply {
            text = "学习数据只存储在您的设备本地，不会上传。\n本应用没有申请联网权限。"
            textSize = 13f
            setTextColor(android.graphics.Color.parseColor("#3B6EA5"))
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(0, dp(12), 0, 0)
        })

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("亲爱的用户")
            .setView(box)
            .setPositiveButton("知道了") { _, _ ->
                prefs.edit().putBoolean("seen_learning_hint", true).apply()
            }
            .setCancelable(false)
            .show()
    }

    /** 震动强度三档：点一下在 无 / 系统默认 / 高 之间循环，立即生效 */
    private fun bindVibrateStrength() {
        val status = findViewById<android.widget.TextView>(R.id.tv_vibrate_strength)
        fun label(id: String): String = when (id) {
            "off" -> "无"
            "high" -> "高"
            else -> "系统默认"
        }
        fun refresh() { status.text = label(settings.cachedVibrateStrength) }
        refresh()
        findViewById<android.view.View>(R.id.btn_vibrate_strength).setOnClickListener {
            val next = when (settings.cachedVibrateStrength) {
                "default" -> "high"
                "high" -> "off"
                else -> "default"
            }
            settings.set(SettingsManager.KEY_VIBRATE_STRENGTH, next)
            settings.cachedVibrateStrength = next
            refresh()
            if (next != "off") {
                // 立刻试一下，让用户当场感觉强弱
                com.wuyouai.ime.keyboard.VibratorHelper.vibrate(
                    this, 12, com.wuyouai.ime.keyboard.VibratorHelper.Strength.from(next)
                )
            }
            Toast.makeText(this, "震动强度：" + label(next), Toast.LENGTH_SHORT).show()
        }
    }

    /** 键盘布局切换：点一下在 QWERTY 与九键之间切换，键盘下次弹出即生效 */
    private fun bindLayoutSwitch() {
        val status = findViewById<android.widget.TextView>(R.id.tv_layout_status)
        fun refresh() {
            status.text = when (settings.cachedLayout) {
                "t9" -> "九键（T9）"
                else -> "全键盘（QWERTY）"
            }
        }
        refresh()
        findViewById<android.view.View>(R.id.btn_layout).setOnClickListener {
            val next = if (settings.cachedLayout == "t9") "qwerty" else "t9"
            settings.set(SettingsManager.KEY_LAYOUT, next)
            // 同时更新同步缓存，避免要等 DataStore 回流才生效
            settings.cachedLayout = next
            refresh()
            Toast.makeText(
                this,
                if (next == "t9") "已切换为九键，重新打开键盘生效" else "已切换为全键盘，重新打开键盘生效",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun lmStatusText(): String {
        Calibration.attach(this)
        val mode = Calibration.mode
        return when (mode) {
            Calibration.MODE_AUTO -> {
                val rec = Calibration.recommendedTier(this)
                "自动识别推荐 · 当前用${rec.label}（${rec.sizeText}）"
            }
            LmTier.LIGHT.id -> "轻量版 · ${LmTier.LIGHT.sizeText}"
            LmTier.STANDARD.id -> "标准版 · ${LmTier.STANDARD.sizeText}"
            else -> "自动识别推荐"
        }
    }

    private fun bindSwitch(id: Int, flow: kotlinx.coroutines.flow.Flow<Boolean>, key: androidx.datastore.preferences.core.Preferences.Key<Boolean>) {
        val sw = findViewById<Switch>(id)
        lifecycleScope.launch {
            flow.collect { value -> sw.isChecked = value }
        }
        sw.setOnCheckedChangeListener { _, checked ->
            settings.set(key, checked)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        /** 官方网站：由系统浏览器打开，本应用自身不访问网络 */
        private const val OFFICIAL_SITE = "https://wuyouai.gemigo.app/"
    }
}
