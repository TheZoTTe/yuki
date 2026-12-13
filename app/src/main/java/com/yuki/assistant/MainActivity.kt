package com.yuki.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

/** Экран настроек: разрешения, мозг, характер, запуск. В декабре–январе — новогодний. */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var pal: Palette
    private lateinit var root: LinearLayout
    /** Текущая карточка, куда добавляются элементы. */
    private lateinit var col: LinearLayout
    private lateinit var statusView: TextView
    private lateinit var startBtn: Button
    private lateinit var keyEdit: EditText
    private lateinit var geminiKeyEdit: EditText
    private lateinit var geminiModelEdit: EditText
    private lateinit var providerGroup: RadioGroup
    private var claudeRadioId = 0
    private lateinit var modelEdit: EditText
    private lateinit var wakeEdit: EditText
    private lateinit var pitchEdit: EditText
    private lateinit var blockedEdit: EditText
    private lateinit var wanderSw: Switch
    private lateinit var beepSw: Switch
    private lateinit var autoModelSw: Switch
    private lateinit var voiceBtn: Button
    private var preview: VoicePreview? = null
    private lateinit var festiveSw: Switch

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        pal = Palette(prefs.festive)
        window.statusBarColor = pal.bgTop
        window.navigationBarColor = pal.bgBottom
        if (!pal.festive) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(72))
        }
        col = root

        // ---------- Шапка ----------
        if (pal.festive) {
            root.addView(GarlandView(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)))
        } else {
            root.addView(View(this), LinearLayout.LayoutParams(1, dp(16)))
        }

        val avatar = AvatarView(this).apply { emotion = Emotion.SHY; festive = pal.festive }
        // в новогоднем режиме в меню — праздничный портрет Ари
        val menuArt = if (pal.festive) {
            try { assets.open("yuki/menu_xmas.png").use { android.graphics.BitmapFactory.decodeStream(it) } } catch (_: Exception) { null }
        } else null
        avatar.fixedFrame = menuArt
        root.addView(avatar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(if (menuArt != null) 290 else 220)))
        val emotions = Emotion.values()
        var ei = emotions.indexOf(Emotion.SHY)

        root.addView(text("Ари", 34f, pal.ink, bold = true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
        })
        val sub = text(greeting(), 14f, if (pal.festive) pal.header else pal.muted).apply { gravity = Gravity.CENTER }
        root.addView(sub, lpTop(2))
        avatar.setOnClickListener {
            ei = (ei + 1) % emotions.size
            avatar.emotion = emotions[ei]
            sub.text = "эмоция: " + emotions[ei].name.lowercase()
        }
        countdown()?.let { root.addView(chip(it), centered(12)) }

        // ---------- Статус + запуск ----------
        card("Состояние", "✨")
        statusView = text("", 15f, pal.ink).apply { setLineSpacing(dp(4).toFloat(), 1f) }
        col.addView(statusView, lpTop(4))
        startBtn = button("▶  Запустить Ари", primary = true) { toggle() }
        note("Подержи Ари пальцем — она замолчит и отменит текущее дело. Остановить можно и кнопкой в уведомлении.")

        // ---------- Разрешения ----------
        card("Разрешения", "🔑")
        button("Поверх других окон") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        button("Микрофон, звонки, контакты, уведомления") { askRuntimePermissions() }
        button("Спецвозможности (чтобы видела экран и нажимала)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        note("Найди «Ари — управление телефоном» и включи. Если переключатель серый: «Сведения о приложении» → ⋮ → «Разрешить ограниченные настройки».")
        button("Сведения о приложении") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }

        // ---------- Мозг ----------
        card("Мозг", "🧠")
        providerGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val rbClaude = radio("Claude — умнее, платно (есть стартовый бонус)")
        val rbGemini = radio("Gemini — бесплатно, но мало запросов в день")
        claudeRadioId = rbClaude.id
        providerGroup.addView(rbClaude)
        providerGroup.addView(rbGemini)
        providerGroup.check(if (prefs.useGemini) rbGemini.id else rbClaude.id)
        col.addView(providerGroup, lpTop(4))

        keyEdit = field("Ключ Claude API (sk-ant-…)", prefs.apiKey,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        autoModelSw = switch("Авто-выбор модели: простое — Haiku (дёшево), сложное — Sonnet (умнее)", prefs.autoModel)
        modelEdit = field("Модель Claude (если авто-выбор выключен)", prefs.model, InputType.TYPE_CLASS_TEXT)
        button("Где взять ключ Claude") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.anthropic.com/")))
        }
        geminiKeyEdit = field("Ключ Gemini (AIza…)", prefs.geminiKey,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        geminiModelEdit = field("Модель Gemini", prefs.geminiModel, InputType.TYPE_CLASS_TEXT)
        button("Где взять ключ Gemini (бесплатно)") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }
        note("Поменял мозг или ключ — нажми «Сохранить» и перезапусти Ари.")

        // ---------- Характер ----------
        card("Характер и поведение", "❄")
        festiveSw = switch("🎄 Новогодний режим — снег, гирлянда, шапка и шарф", prefs.festive)
        festiveSw.setOnCheckedChangeListener { _, on ->
            save()
            prefs.festive = on
            if (YukiService.running) toast("Перезапусти Ари, чтобы она переоделась")
            recreate()
        }
        wakeEdit = field("Как её звать (слова через запятую)", prefs.wakeWords, InputType.TYPE_CLASS_TEXT)
        pitchEdit = field("Высота голоса (1.0 — обычная, 1.3 — выше)", prefs.pitch.toString(),
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        voiceBtn = button("🎙  Голос: " + prefs.voiceLabel.ifBlank { "системный по умолчанию" }) { pickVoice() }
        note("Онлайн-голоса звучат живее, но нужен интернет. Нет русских голосов — установи «Распознавание и синтез речи от Google» и скачай русский голос в его настройках.")
        wanderSw = switch("Гулять по экрану", prefs.wander)
        beepSw = switch("Глушить писк микрофона в режиме ожидания (заодно глушит уведомления, пока Ари слушает)", prefs.muteBeep)
        blockedEdit = field("Приватные приложения — сюда Ари не смотрит (пакеты через запятую)",
            prefs.blocked, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        button("💾  Сохранить", primary = true) { save(); toast("Сохранено") }

        col = root
        root.addView(text(if (pal.festive) "❄ С любовью, Ари ❄" else "Ари 0.2", 12f, pal.muted).apply {
            gravity = Gravity.CENTER
        }, lpTop(24))

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        }
        setContentView(FrameLayout(this).apply {
            addView(SkyView(this@MainActivity, pal), FrameLayout.LayoutParams(-1, -1))
            addView(scroll, FrameLayout.LayoutParams(-1, -1))
        })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    // ---------- Праздник ----------

    private fun greeting(): String {
        if (!pal.festive) return "Коснись её — покажет эмоции"
        val c = Calendar.getInstance()
        val m = c.get(Calendar.MONTH)
        val year = c.get(Calendar.YEAR)
        return when (m) {
            Calendar.DECEMBER -> "С наступающим ${year + 1}! ✨"
            Calendar.JANUARY -> "С Новым ${year} годом! ✨"
            else -> "Зимний режим ❄"
        }
    }

    private fun countdown(): String? {
        if (!pal.festive) return null
        val now = Calendar.getInstance()
        if (now.get(Calendar.MONTH) != Calendar.DECEMBER) return null
        val ny = Calendar.getInstance().apply {
            set(now.get(Calendar.YEAR) + 1, Calendar.JANUARY, 1, 0, 0, 0)
        }
        val days = ((ny.timeInMillis - now.timeInMillis) / 86_400_000L).toInt()
        return when {
            days <= 0 -> "🎆 Последние часы года!"
            else -> "🎄 До Нового года: $days ${plural(days, "день", "дня", "дней")}"
        }
    }

    private fun plural(n: Int, one: String, few: String, many: String): String {
        val n10 = n % 10
        val n100 = n % 100
        return when {
            n10 == 1 && n100 != 11 -> one
            n10 in 2..4 && n100 !in 12..14 -> few
            else -> many
        }
    }

    // ---------- Логика ----------

    private fun save() {
        prefs.apiKey = keyEdit.text.toString()
        prefs.model = modelEdit.text.toString()
        prefs.autoModel = autoModelSw.isChecked
        prefs.geminiKey = geminiKeyEdit.text.toString()
        prefs.geminiModel = geminiModelEdit.text.toString()
        prefs.provider = if (providerGroup.checkedRadioButtonId == claudeRadioId) "claude" else "gemini"
        prefs.wakeWords = wakeEdit.text.toString()
        pitchEdit.text.toString().replace(',', '.').toFloatOrNull()?.let { prefs.pitch = it }
        prefs.blocked = blockedEdit.text.toString()
        prefs.wander = wanderSw.isChecked
        prefs.muteBeep = beepSw.isChecked
    }

    private fun toggle() {
        val svc = Intent(this, YukiService::class.java)
        if (YukiService.running) {
            stopService(svc)
        } else {
            save()
            if (!Settings.canDrawOverlays(this)) { toast("Сначала разреши «Поверх других окон»"); return }
            if (!granted(Manifest.permission.RECORD_AUDIO)) { toast("Нужен доступ к микрофону"); askRuntimePermissions(); return }
            if (prefs.activeKey.isBlank()) toast("Без ключа API она сможет только смущённо молчать")
            startForegroundService(svc)
        }
        Handler(Looper.getMainLooper()).postDelayed({ refresh() }, 600)
    }

    private fun askRuntimePermissions() {
        val list = arrayListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
        )
        if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(list.toTypedArray(), 1)
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun a11yEnabled(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains("$packageName/")
    }

    private fun refresh() {
        fun mark(ok: Boolean) = if (ok) "✅" else "⭕"
        statusView.text = buildString {
            append(mark(Settings.canDrawOverlays(this@MainActivity))).append("  Поверх окон\n")
            append(mark(granted(Manifest.permission.RECORD_AUDIO))).append("  Микрофон\n")
            append(mark(a11yEnabled())).append("  Спецвозможности (руки и глаза)\n")
            append(mark(prefs.activeKey.isNotBlank())).append("  Ключ API (").append(if (prefs.useGemini) "Gemini" else "Claude").append(")\n")
            append(if (YukiService.running) "💜  Ари на экране" else "💤  Ари спит")
        }
        startBtn.text = if (YukiService.running) "■  Убрать Ари" else "▶  Запустить Ари"
    }

    // ---------- Мини-конструктор интерфейса ----------

    private fun lpTop(top: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    private fun centered(top: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top); gravity = Gravity.CENTER_HORIZONTAL }

    private fun rounded(color: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun chip(s: String) = text(s, 14f, pal.ink, bold = true).apply {
        setPadding(dp(16), dp(8), dp(16), dp(8))
        background = rounded(if (pal.festive) Color.argb(60, 229, 72, 77) else pal.button, 20, pal.cardStroke)
    }

    /** Новая карточка-секция; следующие элементы попадут в неё. */
    private fun card(title: String, icon: String) {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = rounded(pal.card, 20, pal.cardStroke)
            if (!pal.festive) elevation = dp(2).toFloat()
        }
        root.addView(c, lpTop(16))
        c.addView(text("$icon  $title", 18f, pal.header, bold = true))
        col = c
    }

    private fun note(s: String) {
        col.addView(text(s, 13f, pal.muted), lpTop(8))
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            setTextColor(if (primary) Color.WHITE else pal.ink)
            if (primary) typeface = Typeface.DEFAULT_BOLD
            stateListAnimator = null
            background = if (primary) {
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(pal.primaryA, pal.primaryB)).apply {
                    cornerRadius = dp(16).toFloat()
                }
            } else {
                rounded(pal.button, 14, if (pal.festive) pal.cardStroke else 0)
            }
            setPadding(dp(14), dp(13), dp(14), dp(13))
            setOnClickListener { onClick() }
        }
        col.addView(b, lpTop(if (primary) 14 else 8))
        return b
    }

    private fun field(label: String, value: String, type: Int): EditText {
        col.addView(text(label, 13f, pal.muted), lpTop(12))
        val e = EditText(this).apply {
            setText(value)
            inputType = type
            textSize = 15f
            setTextColor(pal.ink)
            setHintTextColor(pal.muted)
            background = rounded(pal.field, 12, pal.cardStroke)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        col.addView(e, lpTop(4))
        return e
    }

    private fun radio(label: String) = RadioButton(this).apply {
        id = View.generateViewId()
        text = label
        textSize = 15f
        setTextColor(pal.ink)
        buttonTintList = ColorStateList.valueOf(pal.accent)
        setPadding(dp(4), dp(6), 0, dp(6))
    }

    private fun switch(label: String, checked: Boolean): Switch {
        val sw = Switch(this).apply {
            text = label
            isChecked = checked
            textSize = 14f
            setTextColor(pal.ink)
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(pal.accent, Color.parseColor("#C9C9D6"))
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.argb(140, Color.red(pal.accent), Color.green(pal.accent), Color.blue(pal.accent)), Color.argb(90, 150, 150, 170))
            )
        }
        col.addView(sw, lpTop(12))
        return sw
    }


    // ---------- Выбор голоса ----------

    private fun currentPitch(): Float =
        pitchEdit.text.toString().replace(',', '.').toFloatOrNull()?.coerceIn(0.5f, 2f) ?: prefs.pitch

    private fun pickVoice() {
        voiceBtn.isEnabled = false
        voiceBtn.text = "🎙  Ищу голоса…"
        VoiceCatalog.load(this) { list ->
            voiceBtn.isEnabled = true
            voiceBtn.text = "🎙  Голос: " + prefs.voiceLabel.ifBlank { "системный по умолчанию" }
            if (isFinishing) return@load
            if (list.isEmpty()) {
                toast("Русских голосов не нашла. Установи «Распознавание и синтез речи от Google» и скачай русский голос.")
                return@load
            }
            val pv = VoicePreview(this).also { preview = it }
            var chosen = list.indexOfFirst { it.name == prefs.voiceName && it.engine == prefs.ttsEngine }
            android.app.AlertDialog.Builder(this)
                .setTitle("Голос Ари — коснись, чтобы послушать")
                .setSingleChoiceItems(list.map { it.label }.toTypedArray(), chosen) { _, which ->
                    chosen = which
                    pv.play(list[which], currentPitch())
                }
                .setPositiveButton("Выбрать") { _, _ ->
                    if (chosen >= 0) {
                        val o = list[chosen]
                        prefs.ttsEngine = o.engine
                        prefs.voiceName = o.name
                        prefs.voiceLabel = o.label
                        voiceBtn.text = "🎙  Голос: " + o.label
                        toast(if (YukiService.running) "Голос выбран. Перезапусти Ари." else "Голос выбран.")
                    }
                }
                .setNeutralButton("Системный") { _, _ ->
                    prefs.ttsEngine = ""; prefs.voiceName = ""; prefs.voiceLabel = ""
                    voiceBtn.text = "🎙  Голос: системный по умолчанию"
                }
                .setNegativeButton("Отмена", null)
                .setOnDismissListener { pv.shutdown(); preview = null }
                .show()
        }
    }

    override fun onDestroy() {
        preview?.shutdown()
        super.onDestroy()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
