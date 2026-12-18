package com.example.snowoverlay

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File

class MainActivity : Activity() {

    private companion object {
        const val REQ_IMG = 101
        const val REQ_AUDIO = 102
        val BG = Color.parseColor("#0B1424")
        val CARD = Color.parseColor("#14233B")
        val ACCENT = Color.parseColor("#4FB3FF")
        val ACCENT_DARK = Color.parseColor("#1B4B78")
        val DIM = Color.parseColor("#9FB4D0")
        val FAINT = Color.parseColor("#6C819E")
        val TAB_OFF = Color.parseColor("#1A2B45")
    }

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences(Keys.PREFS, MODE_PRIVATE) }
    private val d by lazy { resources.displayMetrics.density }

    private lateinit var status: TextView
    private lateinit var toggleBtn: Button
    private lateinit var a11yStatus: TextView
    private lateinit var a11yBtn: Button
    private lateinit var customSwitch: Switch
    private lateinit var particleInfo: TextView
    private lateinit var thumbs: LinearLayout
    private lateinit var soundSwitch: Switch
    private lateinit var soundInfo: TextView
    private val srcBtns = ArrayList<TextView>()
    private val modeRows = ArrayList<TextView>()
    private lateinit var appsHolder: LinearLayout
    private val appSubs = HashMap<String, TextView>()
    private val appsPrefs by lazy { getSharedPreferences(Keys.APPS_PREFS, MODE_PRIVATE) }

    private class AppItem(val pkg: String, val label: String, val icon: Drawable?)
    private lateinit var swatch: View
    private lateinit var startBtn: Button
    private lateinit var endBtn: Button

    private val tabs = ArrayList<LinearLayout>()
    private val tabBtns = ArrayList<TextView>()
    private val effectRows = ArrayList<TextView>()
    private val colorModeBtns = ArrayList<TextView>()

    private fun dp(v: Int) = (v * d).toInt()

    private fun round(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun lp(top: Int = 10) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    // ---------- построение интерфейса ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(16), dp(36), dp(16), 0)
        }

        root.addView(TextView(this).apply {
            text = "✨ Effect Overlays"
            textSize = 26f
            setTextColor(Color.WHITE)
            setPadding(dp(4), 0, 0, dp(10))
        })

        // вкладки
        val tabBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val titles = listOf("Главная", "Эффекты", "Вид", "Приложения", "Система")
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (i in titles.indices) {
            val btn = TextView(this).apply {
                text = titles[i]
                textSize = 11.5f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener { selectTab(i) }
            }
            tabBtns.add(btn)
            tabBar.addView(
                btn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) leftMargin = dp(6)
                }
            )
            val tab = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, dp(32))
            }
            tabs.add(tab)
            content.addView(tab)
        }
        root.addView(tabBar)
        root.addView(
            ScrollView(this).apply { addView(content) },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        )

        buildHomeTab(tabs[0])
        buildEffectsTab(tabs[1])
        buildSoundCard(tabs[1])
        buildLookTab(tabs[2])
        buildAppsTab(tabs[3])
        buildSystemTab(tabs[4])

        setContentView(root)
        selectTab(0)
    }

    private fun selectTab(index: Int) {
        for (i in tabs.indices) {
            tabs[i].visibility = if (i == index) View.VISIBLE else View.GONE
            tabBtns[i].background = round(if (i == index) ACCENT_DARK else TAB_OFF, 12)
        }
    }

    private fun card(parent: LinearLayout, title: String? = null): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(CARD, 16)
            setPadding(dp(16), dp(12), dp(16), dp(14))
        }
        if (title != null) {
            c.addView(TextView(this).apply {
                text = title
                textSize = 16f
                setTextColor(ACCENT)
                setPadding(0, 0, 0, dp(4))
            })
        }
        parent.addView(c, lp(12))
        return c
    }

    private fun note(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(FAINT)
            setPadding(0, dp(8), 0, 0)
        })
    }

    private fun button(parent: LinearLayout, text: String, onClick: () -> Unit): Button {
        val b = Button(this).apply {
            this.text = text
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = round(ACCENT_DARK, 12)
            setOnClickListener { onClick() }
        }
        parent.addView(b, lp(8))
        return b
    }

    private fun slider(
        parent: LinearLayout, title: String, key: String,
        lo: Int, hi: Int, def: Int, suffix: String = "", onChange: (() -> Unit)? = null
    ) {
        val label = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, dp(10), 0, 0)
        }
        val bar = SeekBar(this).apply {
            this.max = hi - lo
            progress = (prefs.getInt(key, def) - lo).coerceIn(0, hi - lo)
            progressTintList = ColorStateList.valueOf(ACCENT)
            thumbTintList = ColorStateList.valueOf(ACCENT)
        }
        fun render() {
            label.text = "$title: ${bar.progress + lo}$suffix"
        }
        render()
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                render()
                if (!fromUser) return
                prefs.edit().putInt(key, p + lo).apply()
                onChange?.invoke()
            }

            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        parent.addView(label)
        parent.addView(bar)
    }

    private fun switchRow(
        parent: LinearLayout, title: String, key: String, def: Boolean,
        onChange: ((Boolean) -> Unit)? = null
    ): Switch {
        val sw = Switch(this).apply {
            text = title
            textSize = 15f
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean(key, def)
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(key, checked).apply()
                onChange?.invoke(checked)
            }
        }
        parent.addView(sw)
        return sw
    }

    // ---------- вкладка «Главная» ----------

    private fun buildHomeTab(tab: LinearLayout) {
        val c = card(tab)
        status = TextView(this).apply {
            textSize = 16f
            setTextColor(DIM)
            setPadding(0, 0, 0, dp(8))
        }
        c.addView(status)
        toggleBtn = Button(this).apply {
            textSize = 18f
            isAllCaps = false
            setTextColor(Color.parseColor("#06223A"))
            background = round(ACCENT, 14)
            setOnClickListener { toggle() }
        }
        c.addView(toggleBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(60)
        ))
        button(c, "📸 Скрыть эффекты на 10 секунд (для скриншота)") {
            if (!OverlayService.running) {
                toast("Эффекты сейчас выключены")
            } else {
                OverlayState.hideUntil = SystemClock.elapsedRealtime() + 10_000
                OverlayService.instance?.evaluate()
                toast("Эффекты скрыты на 10 секунд")
            }
        }
        note(
            c, "Касания проходят сквозь эффекты — телефоном можно пользоваться как обычно. " +
                "Остановить или поставить на паузу можно и кнопками в шторке уведомлений."
        )

        val t = card(tab, "Отталкивание при нажатии")
        switchRow(t, "Частицы отталкиваются от места нажатия", Keys.TOUCH, true)
        slider(t, "Сила", Keys.TOUCH_POWER, 20, 200, Defaults.TOUCH_POWER, " %")
        note(
            t, "Нажал кнопку или иконку — частицы рядом разлетаются от этого места, а по нему расходится кольцо. " +
                "Работает через спец. возможности, нажатия по-прежнему проходят в приложения — экран не блокируется."
        )

        val acc = card(tab, "Спец. возможности")
        a11yStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(DIM)
        }
        acc.addView(a11yStatus)
        a11yBtn = button(acc, "Открыть спец. возможности") {
            toast("Найди «Effect Overlays» в списке и включи")
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        note(
            acc, "Зачем: эффекты рисуются в доверенном слое Android — поэтому кнопки в окнах Google " +
                "(вход в аккаунт, разрешения) продолжают нажиматься. Служба ничего не нажимает и не сохраняет.\n\n" +
                "Android 13+: если «Effect Overlays» серый в спец. возможностях, открой Настройки → Приложения → " +
                "Effect Overlays → ⋮ → «Разрешить ограниченные настройки»."
        )

        val caps = card(tab, "Снег на ярлыках")
        switchRow(caps, "Шапки снега на иконках (для снежных эффектов)", Keys.CAPS, true)
        slider(caps, "Размер шапок", Keys.CAP_SIZE, 50, 200, Defaults.CAP_SIZE, " %")
        slider(caps, "Сдвиг шапок по вертикали", Keys.CAP_OFFSET, -30, 30, Defaults.CAP_OFFSET, " dp")
        note(caps, "Шапки появляются на рабочем столе. Если у лаунчера они сидят криво — поправь размер и сдвиг.")
    }

    // ---------- вкладка «Эффекты» ----------

    private fun buildEffectsTab(tab: LinearLayout) {
        val c = card(tab, "Выбери эффект")
        for (i in Effects.list.indices) {
            val spec = Effects.list[i]
            val row = TextView(this).apply {
                text = "${spec.emoji}  ${spec.title}"
                textSize = 16f
                setTextColor(Color.WHITE)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setOnClickListener {
                    prefs.edit().putInt(Keys.EFFECT, i).apply()
                    refreshEffects()
                }
            }
            effectRows.add(row)
            c.addView(row, lp(6))
        }

        val r = card(tab, "Случайная смена")
        switchRow(r, "Менять эффект случайно", Keys.RANDOM_MODE, false)
        slider(r, "Как часто менять", Keys.RANDOM_SEC, 5, 300, Defaults.RANDOM_SEC, " с")

        val p = card(tab, "Свои картинки (PNG)")
        particleInfo = TextView(this).apply {
            textSize = 13f
            setTextColor(DIM)
        }
        p.addView(particleInfo)
        customSwitch = switchRow(p, "Рисовать свои картинки вместо частиц", Keys.CUSTOM_IMG, false)
        thumbs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        p.addView(HorizontalScrollView(this).apply { addView(thumbs) })
        button(p, "Добавить картинки") { pickImage() }
        button(p, "Убрать все картинки") { clearParticles() }
        note(
            p, "Можно выбрать сразу несколько (до ${Particles.MAX}): каждая частица берёт случайную. " +
                "Нажми на миниатюру, чтобы убрать одну картинку. Лучше всего подходит PNG с прозрачным фоном; " +
                "размер, скорость, ветер, прозрачность и остальные настройки работают так же."
        )
        refreshEffects()
        refreshParticles()
    }

    private fun refreshEffects() {
        val cur = prefs.getInt(Keys.EFFECT, Defaults.EFFECT)
        for (i in effectRows.indices) {
            effectRows[i].background = round(if (i == cur) ACCENT_DARK else TAB_OFF, 12)
        }
    }

    private fun refreshParticles() {
        val files = Particles.files(this)
        particleInfo.text =
            if (files.isEmpty()) "Картинок нет" else "Загружено: ${files.size} из ${Particles.MAX}"
        thumbs.removeAllViews()
        for (f in files) {
            val bmp = (try {
                BitmapFactory.decodeFile(f.path)
            } catch (e: Exception) {
                null
            }) ?: continue
            thumbs.addView(
                ImageView(this).apply {
                    setImageBitmap(bmp)
                    background = round(TAB_OFF, 10)
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setOnClickListener {
                        f.delete()
                        particlesChanged()
                        refreshParticles()
                    }
                },
                LinearLayout.LayoutParams(dp(60), dp(60)).apply { rightMargin = dp(8) }
            )
        }
    }

    /** Список картинок изменился: сообщаем сервису и выключаем режим, если картинок не осталось. */
    private fun particlesChanged() {
        prefs.edit().putLong(Keys.IMG_STAMP, System.currentTimeMillis()).apply()
        if (Particles.files(this).isEmpty()) customSwitch.isChecked = false
    }

    private fun clearParticles() {
        Particles.files(this).forEach { it.delete() }
        particlesChanged()
        refreshParticles()
    }

    private fun pickImage() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(i, REQ_IMG)
        } catch (e: Exception) {
            toast("Не нашлось приложения для выбора картинки")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_IMG || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        } else {
            data.data?.let { uris.add(it) }
        }
        var added = 0
        for (u in uris) {
            if (Particles.files(this).size >= Particles.MAX) {
                toast("Максимум ${Particles.MAX} картинок")
                break
            }
            if (saveParticle(u)) added++
        }
        if (added > 0) {
            prefs.edit()
                .putLong(Keys.IMG_STAMP, System.currentTimeMillis())
                .putBoolean(Keys.CUSTOM_IMG, true)
                .apply()
            customSwitch.isChecked = true
            toast("Добавлено: $added")
        } else if (uris.isNotEmpty()) {
            toast("Не удалось открыть картинку")
        }
        refreshParticles()
    }

    private fun saveParticle(uri: Uri): Boolean {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: throw IllegalStateException("decode failed")
            val big = maxOf(bmp.width, bmp.height)
            if (big > 128) {
                val k = 128f / big
                bmp = Bitmap.createScaledBitmap(
                    bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true
                )
            }
            File(Particles.dir(this), "p_${System.nanoTime()}.png").outputStream().use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    // ---------- реакция на звук ----------

    private fun buildSoundCard(tab: LinearLayout) {
        val c = card(tab, "Реакция на звук")
        soundSwitch = switchRow(c, "Эффект реагирует на звук", Keys.SOUND, false) { on ->
            if (on && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO)
            }
            handler.postDelayed({ refresh() }, 700)
        }
        val names = listOf("Звук телефона", "Микрофон")
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in names.indices) {
            val b = TextView(this).apply {
                text = names[i]
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener {
                    prefs.edit().putInt(Keys.SOUND_SRC, i).apply()
                    refreshSoundSrc()
                    handler.postDelayed({ refresh() }, 700)
                }
            }
            srcBtns.add(b)
            row.addView(
                b,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) leftMargin = dp(6)
                }
            )
        }
        c.addView(row, lp(6))
        val modes = listOf(
            "Стоп на бит — замирают на удар и плавно продолжают",
            "Стоп и рывок — замирают на удар, потом рывок вперёд",
            "Только пока играет — тишина останавливает частицы",
            "Подпрыгивание — удар подбрасывает частицы",
            "Мерцание в такт — частицы мерцают под музыку",
            "Пульс — громче: быстрее, крупнее, ярче"
        )
        // порядок на экране: 1, 2, 3, 4, 5, 0 (сохраняемые номера режимов не меняются)
        val order = listOf(1, 2, 3, 4, 5, 0)
        for (k in order.indices) {
            val mode = order[k]
            val t = TextView(this).apply {
                text = modes[k]
                textSize = 14f
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener {
                    prefs.edit().putInt(Keys.SOUND_MODE, mode).apply()
                    refreshSoundMode()
                }
            }
            t.tag = mode
            modeRows.add(t)
            c.addView(t, lp(6))
        }
        slider(c, "Длина остановки (режимы со стопом)", Keys.FREEZE_MS, 50, 500, Defaults.FREEZE_MS, " мс")
        slider(c, "Чувствительность", Keys.SOUND_POWER, 20, 300, Defaults.SOUND_POWER, " %")
        soundInfo = TextView(this).apply {
            textSize = 13f
            setTextColor(DIM)
            setPadding(0, dp(10), 0, 0)
        }
        c.addView(soundInfo)
        note(
            c, "Выбери режим: бит ловится по басу, так что стопы идут ровно под барабан. " +
                "«Звук телефона» слушает всё, что играет в системе (музыка, видео, уведомления), но Android " +
                "разрешает это не на всех телефонах — тогда приложение само перейдёт на микрофон. " +
                "Если реакции нет, выбери «Микрофон»: он слышит звук из динамика. Нужно разрешение на запись звука; " +
                "сам звук нигде не сохраняется — считается только громкость."
        )
        refreshSoundSrc()
        refreshSoundMode()
    }

    private fun refreshSoundMode() {
        val cur = prefs.getInt(Keys.SOUND_MODE, Defaults.SOUND_MODE)
        for (t in modeRows) {
            t.background = round(if (t.tag == cur) ACCENT_DARK else TAB_OFF, 12)
        }
    }

    private fun refreshSoundSrc() {
        val cur = prefs.getInt(Keys.SOUND_SRC, 0)
        for (i in srcBtns.indices) {
            srcBtns[i].background = round(if (i == cur) ACCENT_DARK else TAB_OFF, 12)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_AUDIO) {
            val ok = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (ok) {
                prefs.edit().putLong(Keys.SOUND_NONCE, System.currentTimeMillis()).apply()
            } else {
                soundSwitch.isChecked = false
                toast("Без разрешения на запись звука реакция не работает")
            }
            handler.postDelayed({ refresh() }, 700)
        }
    }

    // ---------- вкладка «Вид» ----------

    private fun buildLookTab(tab: LinearLayout) {
        val m = card(tab, "Частицы")
        slider(m, "Количество", Keys.DENSITY, 10, 500, Defaults.DENSITY)
        slider(m, "Размер", Keys.SIZE, 30, 300, Defaults.SIZE, " %")
        slider(m, "Скорость падения", Keys.SPEED, 10, 300, Defaults.SPEED, " %")
        slider(m, "Прозрачность", Keys.OPACITY, 10, 100, Defaults.OPACITY, " %")
        slider(m, "Частота появления", Keys.FREQ, 10, 100, Defaults.FREQ, " %")
        slider(m, "Случайность (разброс размеров и скоростей)", Keys.VARIATION, 0, 100, Defaults.VARIATION, " %")

        val w = card(tab, "Ветер и движение")
        slider(w, "Ветер (минус — влево, плюс — вправо)", Keys.WIND, -100, 100, Defaults.WIND)
        switchRow(w, "Порывы ветра", Keys.GUSTS, false)
        switchRow(w, "Наклон телефона меняет угол падения", Keys.TILT, true)
        slider(w, "Сила наклона", Keys.TILT_POWER, 20, 200, Defaults.TILT_POWER, " %")
        slider(w, "Покачивание", Keys.SWAY, 0, 200, Defaults.SWAY, " %")
        switchRow(w, "Физика: отскок от краёв экрана", Keys.BOUNCE, false)

        val g = card(tab, "Свет и глубина")
        slider(g, "Размытие", Keys.BLUR, 0, 10, Defaults.BLUR)
        slider(g, "Свечение", Keys.GLOW, 0, 100, Defaults.GLOW, " %")
        slider(g, "Мерцание", Keys.TWINKLE, 0, 100, Defaults.TWINKLE, " %")
        slider(g, "Скорость мерцания", Keys.TWINKLE_SPEED, 20, 400, Defaults.TWINKLE_SPEED, " %")
        switchRow(g, "Мерцание у всех эффектов", Keys.TWINKLE_ALL, false)
        slider(g, "Глубина и перспектива", Keys.DEPTH, 0, 100, Defaults.DEPTH, " %")
        slider(g, "Слоёв глубины", Keys.LAYERS, 1, 8, Defaults.LAYERS)

        val col = card(tab, "Цвет частиц")
        val modes = listOf("Родной", "Свой", "Радуга")
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in modes.indices) {
            val b = TextView(this).apply {
                text = modes[i]
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener {
                    prefs.edit().putInt(Keys.COLOR_MODE, i).apply()
                    refreshColorMode()
                }
            }
            colorModeBtns.add(b)
            modeRow.addView(
                b,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) leftMargin = dp(6)
                }
            )
        }
        col.addView(modeRow, lp(6))
        swatch = View(this)
        col.addView(swatch, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(28)
        ).apply { topMargin = dp(10) })
        slider(col, "Оттенок", Keys.HUE, 0, 359, Defaults.HUE) { refreshSwatch() }
        slider(col, "Насыщенность", Keys.SAT, 0, 100, Defaults.SAT, " %") { refreshSwatch() }
        slider(col, "Яркость", Keys.BRI, 0, 100, Defaults.BRI, " %") { refreshSwatch() }
        note(col, "«Родной» — цвета самого эффекта, «Свой» — цвет по ползункам, «Радуга» — каждая частица своего цвета.")
        refreshColorMode()
        refreshSwatch()
    }

    private fun refreshColorMode() {
        val cur = prefs.getInt(Keys.COLOR_MODE, 0)
        for (i in colorModeBtns.indices) {
            colorModeBtns[i].background = round(if (i == cur) ACCENT_DARK else TAB_OFF, 12)
        }
    }

    private fun refreshSwatch() {
        val hue = prefs.getInt(Keys.HUE, Defaults.HUE).coerceIn(0, 359)
        val sat = prefs.getInt(Keys.SAT, Defaults.SAT)
        val bri = prefs.getInt(Keys.BRI, Defaults.BRI)
        val color = Color.HSVToColor(floatArrayOf(hue.toFloat(), sat / 100f, bri / 100f))
        swatch.background = round(color, 8)
    }

    // ---------- вкладка «Приложения» ----------

    private fun buildAppsTab(tab: LinearLayout) {
        val c = card(tab, "Эффект для приложений")
        switchRow(c, "Только в выбранных приложениях", Keys.APP_ONLY, false) { refreshAppSubtitles() }
        note(
            c, "Нажми на приложение и выбери для него свой эффект или выключи эффект в нём совсем. " +
                "Если включено «только в выбранных», эффект виден лишь там, где ты что-то выбрал " +
                "(рабочий стол тоже в списке). Работает через спец. возможности."
        )
        appsHolder = card(tab)
        appsHolder.addView(TextView(this).apply {
            text = "Загружаю список приложений…"
            textSize = 14f
            setTextColor(DIM)
        })
        Thread {
            val items = loadApps()
            runOnUiThread { fillApps(items) }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun loadApps(): List<AppItem> {
        val pm = packageManager
        val out = LinkedHashMap<String, AppItem>()
        fun add(intent: Intent, suffix: String) {
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg == packageName || out.containsKey(pkg)) continue
                val icon = try {
                    ri.loadIcon(pm)
                } catch (e: Exception) {
                    null
                }
                out[pkg] = AppItem(pkg, ri.loadLabel(pm).toString() + suffix, icon)
            }
        }
        add(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), " (рабочий стол)")
        add(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), "")
        return out.values.sortedBy { it.label.lowercase() }
    }

    private fun fillApps(items: List<AppItem>) {
        appsHolder.removeAllViews()
        appSubs.clear()
        for (item in items) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
                setOnClickListener { chooseEffect(item) }
            }
            row.addView(
                ImageView(this).apply { setImageDrawable(item.icon) },
                LinearLayout.LayoutParams(dp(36), dp(36))
            )
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            col.addView(TextView(this).apply {
                text = item.label
                textSize = 15f
                setTextColor(Color.WHITE)
            })
            val sub = TextView(this).apply {
                textSize = 12.5f
                setTextColor(DIM)
            }
            appSubs[item.pkg] = sub
            col.addView(sub)
            row.addView(col)
            appsHolder.addView(row)
        }
        if (items.isEmpty()) {
            appsHolder.addView(TextView(this).apply {
                text = "Список приложений недоступен"
                setTextColor(DIM)
            })
        }
        refreshAppSubtitles()
    }

    private fun chooseEffect(item: AppItem) {
        val names = ArrayList<String>()
        names.add("По умолчанию")
        names.add("Выключить эффект")
        for (e in Effects.list) names.add("${e.emoji}  ${e.title}")
        android.app.AlertDialog.Builder(this)
            .setTitle(item.label)
            .setItems(names.toTypedArray()) { _, which ->
                val ed = appsPrefs.edit()
                if (which == 0) {
                    ed.remove(item.pkg)
                } else if (which == 1) {
                    ed.putInt(item.pkg, -1)
                } else {
                    ed.putInt(item.pkg, which - 2)
                }
                ed.apply()
                refreshAppSubtitles()
            }
            .show()
    }

    private fun refreshAppSubtitles() {
        val only = prefs.getBoolean(Keys.APP_ONLY, false)
        for ((pkg, tv) in appSubs) {
            val v = appsPrefs.getInt(pkg, Keys.NO_RULE)
            tv.text = when {
                v == Keys.NO_RULE -> if (only) "эффекта нет" else "как везде"
                v < 0 -> "выключено"
                else -> {
                    val e = Effects.list[v.coerceIn(0, Effects.list.size - 1)]
                    "${e.emoji} ${e.title}"
                }
            }
        }
    }

    // ---------- вкладка «Система» ----------

    private fun buildSystemTab(tab: LinearLayout) {
        val s = card(tab, "Расписание")
        switchRow(s, "Показывать эффекты только по времени", Keys.SCHED_ON, false)
        startBtn = button(s, "") { pickTime(Keys.SCHED_START, Defaults.SCHED_START) }
        endBtn = button(s, "") { pickTime(Keys.SCHED_END, Defaults.SCHED_END) }
        refreshSchedule()
        note(
            s, "Служба должна быть включена: вне расписания эффекты просто скрываются, а в нужное время " +
                "появляются сами. Окно может переходить через полночь (например, 20:00 — 08:00)."
        )

        val b = card(tab, "Работа")
        switchRow(b, "Экономия батареи (меньше частиц, 30 кадров/с)", Keys.BATTERY, false)
        switchRow(b, "Запускать после перезагрузки телефона", Keys.AUTOSTART, false)

        val g = card(tab, "Окна Google и системные диалоги")
        switchRow(g, "Автопауза в окнах Google и разрешений", Keys.AUTOPAUSE, true)
        note(
            g, "Android защищает кнопки входа в аккаунт Google и запросов разрешений: если поверх них есть " +
                "любое окно, нажатия не доходят. Если включены спец. возможности, эффекты рисуются в доверенном " +
                "слое и мешать не должны. Автопауза — страховка: на время таких окон эффекты исчезают, потом возвращаются. " +
                "Если у тебя всё нажимается и так — можно выключить."
        )

        val r = card(tab, "Сброс")
        button(r, "Сбросить все настройки") {
            prefs.edit().clear().apply()
            appsPrefs.edit().clear().apply()
            Particles.files(this).forEach { it.delete() }
            toast("Настройки сброшены")
            recreate()
        }
    }

    private fun fmt(min: Int) = "%02d:%02d".format(min / 60, min % 60)

    private fun refreshSchedule() {
        startBtn.text = "Начало: ${fmt(prefs.getInt(Keys.SCHED_START, Defaults.SCHED_START))}"
        endBtn.text = "Конец: ${fmt(prefs.getInt(Keys.SCHED_END, Defaults.SCHED_END))}"
    }

    private fun pickTime(key: String, def: Int) {
        val cur = prefs.getInt(key, def)
        TimePickerDialog(this, { _, h, m ->
            prefs.edit().putInt(key, h * 60 + m).apply()
            refreshSchedule()
        }, cur / 60, cur % 60, true).show()
    }

    // ---------- запуск / остановка ----------

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun toggle() {
        if (OverlayService.running) {
            stopService(Intent(this, OverlayService::class.java))
            handler.postDelayed({ refresh() }, 300)
            return
        }
        if (!OverlayState.connected && !Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Разреши «Поверх других приложений» и вернись назад (или включи спец. возможности)",
                Toast.LENGTH_LONG
            ).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        handler.postDelayed({ refresh() }, 400)
    }

    private fun refresh() {
        val on = OverlayService.running
        status.text = when {
            on && OverlayState.manualPause -> "Эффекты на паузе ⏸"
            on -> "Эффекты включены ✨"
            !OverlayState.connected && !Settings.canDrawOverlays(this) ->
                "Нужно разрешение «Поверх других приложений»"
            else -> "Эффекты выключены"
        }
        toggleBtn.text = if (on) "Выключить" else "Включить"

        val connected = OverlayState.connected
        a11yStatus.text = if (connected) {
            "Включены ✓ — эффекты в доверенном слое, шапки на ярлыках доступны"
        } else {
            "Выключены. Включи, чтобы кнопки в окнах Google работали, а на ярлыках лежали шапки снега."
        }
        a11yBtn.visibility = if (connected) View.GONE else View.VISIBLE

        soundInfo.text = when {
            !prefs.getBoolean(Keys.SOUND, false) -> ""
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                "Нет разрешения на запись звука"
            !OverlayService.running -> "Заработает, когда включишь эффекты"
            OverlayState.soundStatus == null -> "Сейчас не слушаю (эффекты скрыты)"
            OverlayState.soundStatus == "" -> "Не удалось начать слушать звук"
            else -> "Слушаю: ${OverlayState.soundStatus}"
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        refreshParticles()
    }
}
