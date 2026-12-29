package app.medicinely

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.MotionEvent
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private lateinit var p: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private var screen = "home"
    private var setupStep = 1
    private var updateUrl: String? = null
    private var scroller: ScrollView? = null
    private var draft: MutableList<Dot> = mutableListOf()
    private var draftSaved = ""
    private val c: Pal get() = T.c

    private val tick = object : Runnable {
        override fun run() {
            if (screen == "home") render(keepScroll = true)
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)
        Fonts.init(this)
        Alerts.channels(this)
        screen = if (p.setupDone) "home" else "setup"
        Updater.check(this) { url ->
            updateUrl = url
            if (screen == "home") render(keepScroll = true)
        }
    }

    override fun onResume() {
        super.onResume()
        Engine.reschedule(this)
        if (p.nightSource == 1) refreshLocationQuietly()
        render(keepScroll = true)
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 30_000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            screen == "settings" -> { screen = "home"; render() }
            screen == "schedule" -> leaveSchedule()
            screen == "history" -> { screen = "home"; render() }
            screen == "setup" && setupStep > 1 -> { setupStep -= 1; render() }
            else -> super.onBackPressed()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) findLocation()
            else toast("Location not allowed. The night look stays 7 pm to 7 am.")
        }
        render(keepScroll = true)
    }

    private fun render(keepScroll: Boolean = false) {
        T.use(this)
        window.statusBarColor = c.bg
        window.navigationBarColor = c.bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            if (c.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val y = if (keepScroll) (scroller?.scrollY ?: 0) else 0
        val content = when (screen) {
            "setup" -> setupView()
            "settings" -> settingsView()
            "schedule" -> scheduleView()
            "history" -> historyView()
            else -> homeView()
        }
        val sv = ScrollView(this)
        sv.setBackgroundColor(c.bg)
        sv.isFillViewport = true
        sv.addView(content)
        setContentView(sv)
        scroller = sv
        if (y > 0) sv.post { sv.scrollTo(0, y) }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun bigTime(t: Long, sp: Float): View {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.BOTTOM
        r.isBaselineAligned = true
        r.addView(label(SimpleDateFormat("h:mm", Locale.ENGLISH).format(Date(t)), sp, c.text, true).apply {
            letterSpacing = -0.03f
            includeFontPadding = false
        })
        val ampm = label(SimpleDateFormat("a", Locale.ENGLISH).format(Date(t)).lowercase(), sp * 0.34f, c.text, true)
        r.addView(ampm, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        return r
    }

    // ---------------- Home ----------------

    /** Everything fits on one screen: the spacer takes up any room left over. */
    private fun homeView(): View {
        val now = System.currentTimeMillis()
        val compact = resources.configuration.screenHeightDp < 760
        val tileH = if (compact) 52 else 60
        val gap = if (compact) 8 else 10
        val col = column(20)

        val head = row()
        head.add(label("Medicinely", 22f, c.text, true))
        head.addView(iconBtn(R.drawable.ic_history, "History", c.tile, c.text, c.dark) { screen = "history"; render() },
            LinearLayout.LayoutParams(dp(52), dp(52)))
        head.addView(iconBtn(R.drawable.ic_settings, "Settings", c.tile, c.text, c.dark) { screen = "settings"; render() },
            LinearLayout.LayoutParams(dp(52), dp(52)).apply { marginStart = dp(10) })
        col.add(head)

        var extras = 0
        updateUrl?.let { url ->
            extras++
            val u = card(c.tile, 14)
            val r = row()
            r.add(label("A new version is ready", 18f, c.text, true))
            r.addView(btn("Update", c.acc, c.ink, 17f, bold = true) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }, LinearLayout.LayoutParams(dp(112), dp(48)).apply { marginStart = dp(10) })
            u.add(r)
            col.add(u, 14)
        }

        val napping = p.napUntilMs > now
        if (napping) {
            extras++
            val n = card(c.tile, 16)
            n.add(label("Napping until " + Engine.fmt(p.napUntilMs), 20f, c.text, true))
            n.add(label("No chimes until then. Doses still show as silent notifications.", 15f, c.muted), 2)
            val r = row()
            r.add(btn("I'm awake", c.acc, c.ink, 17f, bold = true) { Engine.awake(this); render() }, 0, 50)
            r.add(btn("Extend 30 min", c.bg, c.text, 17f, stroke = c.line) { Engine.extendNap(this); render() }, 10, 50)
            n.add(r, 12)
            col.add(n, 14)
        }

        val sleepHours = p.anyOn && Engine.inSleepHours(p, now)
        val anyPending = p.pendingDueMs > 0 || p.schedPendingMs > 0
        if (anyPending) extras++
        val numSp = if (compact || extras > 0) 60f else 76f
        if (!p.anyOn) {
            col.add(label("No reminders running", 30f, c.text, true), 24)
            col.add(label("Choose how often, or set a daily schedule.", 18f, c.muted), 4)
        } else {
            val next = Engine.nextDose(p, now)
            if (next == null) {
                col.add(label("Course ends today", 28f, c.text, true), 24)
            } else {
                val src = when {
                    next.iv && next.sc -> "two reminders"
                    next.sc -> Engine.schedNameAt(p, next.time).ifEmpty { "daily schedule" }
                    next.sleep -> "before sleep"
                    p.schedOn -> Engine.intervalName(p).lowercase()
                    else -> ""
                }
                val kicker = when {
                    sleepHours && !anyPending && !next.sc -> "Reminders start at"
                    !Engine.isToday(next.time) -> "Tomorrow" + if (src.isNotEmpty()) " · $src" else ""
                    else -> "Next dose" + if (src.isNotEmpty()) " · $src" else ""
                }
                col.add(label(kicker, 17f, c.muted), if (extras > 0) 14 else 22)
                col.add(bigTime(next.time, numSp), 2)
                val sub = if (sleepHours && !anyPending && !next.sc) "Sleep hours. Chimes are paused."
                          else "in " + Engine.duration(next.time - now)
                val subLine = if (p.lastTakenMs > 0 && extras == 0) "$sub · last taken ${Engine.fmtDay(p.lastTakenMs)}" else sub
                col.add(label(subLine, 17f, c.text).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, 6)
            }
            if (anyPending) {
                val m = card(c.warnBg, 14)
                val r = row()
                val msg = when {
                    p.pendingDueMs > 0 && p.schedPendingMs > 0 -> "2 reminders aren't marked taken"
                    p.pendingDueMs > 0 -> "The " + Engine.fmt(p.pendingDueMs) + " dose isn't marked taken"
                    else -> Engine.schedLabel(p.schedName) + " at " + Engine.fmt(p.schedPendingMs) + " isn't marked taken"
                }
                r.add(label(msg, 17f, c.warnText, true))
                r.addView(btn("Taken", c.acc, c.ink, 17f, bold = true) { Engine.taken(this); render() },
                    LinearLayout.LayoutParams(dp(104), dp(48)).apply { marginStart = dp(10) })
                m.add(r)
                col.add(m, 12)
            }
            if (!anyPending && Engine.canWakeEarly(p, now)) {
                col.add(btn("I'm up, start reminders", c.acc, c.ink, 19f, bold = true) { Engine.wakeEarly(this); render() }, 14, tileH)
            }
        }

        col.add(label("Repeat every", 17f, c.muted), if (compact) 18 else 24)
        val presets = listOf(15 to "15 min", 30 to "30 min", 60 to "1 hour", 180 to "3 hours")
        val customActive = p.mode == Mode.INTERVAL && presets.none { it.first == p.intervalMin }
        val tiles = presets.map { (iv, name) ->
            val active = p.mode == Mode.INTERVAL && p.intervalMin == iv
            if (active) btn(name, c.acc, c.ink, 18f, bold = true) {}
            else btn(name, c.tile, c.text, 18f) { choose(iv) }
        }
        col.add(grid(tiles, 2, tileH, gap), 8)
        val customLabel = if (customActive) "Custom · every " + Engine.intervalText(p.intervalMin) else "Custom interval"
        col.add(iconTile(R.drawable.ic_clock, customLabel,
            if (customActive) c.acc else c.custom, if (customActive) c.ink else c.text) { askCustom() }, gap, tileH)

        val orRow = row()
        orRow.add(View(this).apply { setBackgroundColor(c.line) }, 0, 1)
        orRow.add(label("and / or", 15f, c.muted).apply { gravity = Gravity.CENTER }, 12, 0, 0f)
        orRow.add(View(this).apply { setBackgroundColor(c.line) }, 12, 1)
        col.add(orRow, if (compact) 10 else 14)
        col.add(scheduleCard(compact), if (compact) 10 else 14)

        if (p.anyOn) {
            val bottom = row()
            if (!napping && !sleepHours) bottom.add(btn("Take a nap", c.tile, c.text, 17f) { askNap() }, 0, 52)
            bottom.add(btn("Stop reminders", c.bg, c.red, 17f, stroke = c.line) { askStop() }, if (bottom.childCount > 0) 10 else 0, 52)
            col.add(bottom, if (compact) 12 else 16)
        }
        col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        return col
    }

    private fun choose(iv: Int) {
        if (p.schedOn && p.mode != Mode.INTERVAL) {
            bothSheet(true, "every " + (if (iv == 60) "hour" else Engine.intervalText(iv)),
                { p.sleepDoseOn = true; Engine.start(this, Mode.INTERVAL, iv) }, { render() })
            return
        }
        val now = System.currentTimeMillis()
        val starting = p.mode != Mode.INTERVAL
        val anchor = if (starting) now else p.anchorMs
        val ev = Engine.intervalDose(p, now, iv, anchor, sleepOn = true)
        val expected = anchor + iv * Engine.MIN
        val span = Engine.intervalText(iv)
        val why = when {
            ev.sleep -> "This is the before-sleep reminder"
            abs(ev.time - expected) < 60_000L ->
                if (starting) "$span from now"
                else if (anchor == p.lastTakenMs) "$span after your last dose at ${Engine.fmt(anchor)}"
                else "$span after the last reminder at ${Engine.fmt(anchor)}"
            expected < now -> "Your next dose is already due"
            else -> "The first chime after you wake up"
        }
        val name = "every " + (if (iv == 60) "hour" else span)
        confirm(
            if (starting) "Start $name?" else "Switch to $name?",
            "Next chime", Engine.fmtDay(ev.time), why,
            if (starting) "Start" else "Switch",
            if (starting) "Cancel" else "Keep current"
        ) {
            p.sleepDoseOn = true
            Engine.start(this, Mode.INTERVAL, iv)
            render()
        }
    }

    // ---------------- Custom interval ----------------

    private fun View.holdRepeat(action: () -> Unit) {
        setOnClickListener { action() } // screen readers
        var r: Runnable? = null
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    action()
                    val run = object : Runnable {
                        override fun run() {
                            if (!v.isEnabled || !v.isPressed) return
                            action()
                            handler.postDelayed(this, 70L)
                        }
                    }
                    r = run
                    handler.postDelayed(run, 450L)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    r?.let { handler.removeCallbacks(it) }
                    r = null
                }
            }
            true
        }
    }

    private fun numberSheet(title: String, initial: Int, range: IntRange, onNumber: (Int) -> Unit) {
        val v = column(24)
        v.add(label(title, 24f, c.text, true))
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER
        input.setText(initial.toString())
        input.setSelection(input.text.length)
        input.textSize = 28f
        input.typeface = Fonts.bold
        input.setTextColor(c.text)
        input.backgroundTintList = ColorStateList.valueOf(c.acc)
        v.add(input, 12)
        val d = sheet(v)
        v.add(btn("OK", c.acc, c.ink, bold = true) {
            val n = input.text.toString().toIntOrNull()
            if (n != null && n in range) { d.dismiss(); onNumber(n) }
            else toast("Enter a number from ${range.first} to ${range.last}")
        }, 16, 58)
        v.add(btn("Cancel", c.tile, c.text) { d.dismiss() }, 10, 58)
        d.show()
    }

    private fun askCustom() {
        val now = System.currentTimeMillis()
        val running = p.mode == Mode.INTERVAL
        val startTotal = if (running) p.intervalMin else 60
        var h = startTotal / 60
        var m = startTotal % 60
        var sleepOn = if (running) p.sleepDoseOn else startTotal <= 360
        var sleepTouched = running
        var note = false

        val v = column(24)
        val head = row()
        head.add(label("Custom interval", 26f, c.text, true))
        val readout = label("", 28f, c.text, true)

        fun stepCard(title: String): Triple<LinearLayout, android.widget.TextView, Pair<View, View>> {
            val k = card(c.bg, 14, stroke = c.line)
            k.add(label(title, 17f, c.muted).apply { gravity = Gravity.CENTER })
            val num = label("", 52f, c.text, true).apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
            }
            k.add(num, 4, 66)
            val r = row()
            r.gravity = Gravity.CENTER
            val minus = btn("−", c.tile, c.text, 28f, bold = true) {}
            val plus = btn("+", c.tile, c.text, 28f, bold = true) {}
            minus.contentDescription = "Fewer " + title.lowercase()
            plus.contentDescription = "More " + title.lowercase()
            r.addView(minus, LinearLayout.LayoutParams(dp(56), dp(56)))
            r.addView(plus, LinearLayout.LayoutParams(dp(56), dp(56)).apply { marginStart = dp(12) })
            k.add(r, 8)
            return Triple(k, num, minus to plus)
        }
        val (hCard, hNum, hBtns) = stepCard("Hours")
        val (mCard, mNum, mBtns) = stepCard("Minutes")
        val steppers = row()
        steppers.gravity = Gravity.TOP
        steppers.add(hCard)
        steppers.add(mCard, 10)

        val noteCard = card(c.warnBg, 14)
        noteCard.add(label("24 hours is the longest gap between reminders, so minutes went back to 0.", 16f, c.warnText))

        val preview = card(c.tile, 16)
        val pv1 = label("", 18f, c.text, true)
        val pv2 = label("", 16f, c.muted)
        preview.add(pv1)
        preview.add(pv2, 4)

        val toggleRow = row()
        val sw = themedSwitch(false, onAccent = false)
        toggleRow.add(label("Before-sleep reminder", 18f, c.text))
        toggleRow.add(sw, 12, 0, 0f)
        val toggleNote = label("", 15f, c.muted)

        val start = btn("", c.acc, c.ink, 19f, bold = true) {}

        var update: () -> Unit = {}
        val d = sheet(ScrollView(this).apply { addView(v) })

        update = {
            val tot = h * 60 + m
            readout.text = if (tot == 0) "Choose an interval" else "Every " + Engine.intervalText(tot)
            hNum.text = h.toString()
            mNum.text = String.format(Locale.ENGLISH, "%02d", m)
            mNum.setTextColor(if (h == 24) c.muted else c.text)
            fun state(view: View, on: Boolean) { view.isEnabled = on; view.alpha = if (on) 1f else 0.35f }
            state(hBtns.first, h > 0)
            state(hBtns.second, h < 24)
            state(mBtns.first, h < 24 && (m > 0 || h > 0))
            state(mBtns.second, h < 24)
            noteCard.visibility = if (note) View.VISIBLE else View.GONE
            if (!sleepTouched) sleepOn = tot <= 360
            sw.setOnCheckedChangeListener(null)
            sw.isChecked = sleepOn
            sw.setOnCheckedChangeListener { _, on -> sleepOn = on; sleepTouched = true; update() }
            toggleNote.text = if (sleepOn) "Adds a chime 5 minutes before bedtime." else "No extra chime at bedtime."
            if (tot < 5) {
                pv1.text = "Choose at least 5 minutes"
                pv2.text = "Use the buttons, or tap a number to type it."
                start.alpha = 0.45f
                start.text = "Choose an interval"
            } else {
                val anchor = if (p.mode != Mode.INTERVAL) now else p.anchorMs
                val e1 = Engine.intervalDose(p, now, tot, anchor, sleepOn)
                pv1.text = (if (Engine.isToday(e1.time)) "First chime at " + Engine.fmt(e1.time)
                            else "First chime " + Engine.fmtDay(e1.time).replaceFirst("Tomorrow, ", "tomorrow at ")) +
                           (if (e1.sleep) " (before sleep)" else "")
                var awake = (p.sleepMin - p.wakeMin + 1440) % 1440
                if (awake == 0) awake = 1440
                pv2.text = (if (tot > awake) "That's longer than your waking day (${Engine.intervalText(awake)}), so you'll get about one chime a day"
                            else "About ${awake / tot} a day while you're awake" + if (sleepOn) ", plus the before-sleep reminder" else "") +
                           ". Repeats every day until you stop it."
                start.alpha = 1f
                start.text = (if (running) "Switch to every " else "Start every ") + Engine.intervalText(tot)
            }
        }

        hBtns.first.holdRepeat { if (h > 0) { h--; note = false; update() } }
        hBtns.second.holdRepeat { if (h < 24) { h++; if (h == 24 && m > 0) { m = 0; note = true }; update() } }
        mBtns.first.holdRepeat {
            if (h < 24) {
                if (m > 0) m-- else if (h > 0) { h--; m = 59 }
                note = false; update()
            }
        }
        mBtns.second.holdRepeat {
            if (h < 24) {
                if (m < 59) m++ else { m = 0; h++ }
                note = false; update()
            }
        }
        hNum.setOnClickListener {
            numberSheet("Hours", h, 0..24) { n ->
                h = n
                note = false
                if (h == 24 && m > 0) { m = 0; note = true }
                update()
            }
        }
        mNum.setOnClickListener {
            if (h == 24) { note = true; update(); return@setOnClickListener }
            numberSheet("Minutes", m, 0..59) { n -> m = n; note = false; update() }
        }

        head.addView(btn("Cancel", c.tile, c.text, 16f) { d.dismiss() }, LinearLayout.LayoutParams(dp(96), dp(44)).apply { marginStart = dp(12) })
        v.add(head)
        v.add(readout, 10)
        v.add(steppers, 14)
        v.add(noteCard, 12)
        v.add(preview, 16)
        v.add(toggleRow, 14, 44)
        v.add(toggleNote, 2)
        start.setOnClickListener {
            val tot = h * 60 + m
            if (tot < 5) { toast("Choose at least 5 minutes"); return@setOnClickListener }
            d.dismiss()
            val go = { p.sleepDoseOn = sleepOn; Engine.start(this, Mode.INTERVAL, tot) }
            if (p.schedOn && !running) bothSheet(true, "every " + Engine.intervalText(tot), go, { render() })
            else { go(); render() }
        }
        v.add(start, 16, 62)
        update()
        d.show()
    }

    /** A switch in Medicinely colours. On an apricot card the "on" track turns dark so it still shows. */
    private fun themedSwitch(checked: Boolean, onAccent: Boolean): android.widget.Switch {
        val sw = android.widget.Switch(this)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(if (onAccent) c.acc else c.ink, if (c.dark) c.muted else 0xFFFFFFFF.toInt()))
        sw.trackTintList = ColorStateList(states, intArrayOf(if (onAccent) c.ink else c.acc, c.line))
        sw.isChecked = checked
        return sw
    }

    // ---------------- Time picker in Medicinely's own look ----------------

    private fun timePickerView(initial: Int, onChange: (Int) -> Unit): View {
        var h24 = (initial / 60) % 24
        var mm = initial % 60
        val hourNum = label("", 48f, c.text, true).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        val minNum = label("", 48f, c.text, true).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        val am = btn("am", c.tile, c.text, 18f) {}
        val pm = btn("pm", c.tile, c.text, 18f) {}
        fun sel(b: android.widget.Button, on: Boolean) {
            b.background = ShapeBg(ShapeBg.SQUIRCLE, if (on) c.acc else c.tile, maxCorner = dpf(20))
            b.setTextColor(if (on) c.ink else c.text)
            b.typeface = if (on) Fonts.bold else Fonts.regular
        }
        fun upd() {
            val h12 = if (h24 % 12 == 0) 12 else h24 % 12
            hourNum.text = h12.toString()
            minNum.text = String.format(Locale.ENGLISH, "%02d", mm)
            sel(am, h24 < 12)
            sel(pm, h24 >= 12)
            onChange(h24 * 60 + mm)
        }
        fun colOf(num: android.widget.TextView, what: String, up: () -> Unit, down: () -> Unit): LinearLayout {
            val k = column(0)
            k.gravity = Gravity.CENTER_HORIZONTAL
            val plus = btn("+", c.tile, c.text, 26f, bold = true) {}
            val minus = btn("−", c.tile, c.text, 26f, bold = true) {}
            plus.contentDescription = "Later $what"
            minus.contentDescription = "Earlier $what"
            plus.holdRepeat { up(); upd() }
            minus.holdRepeat { down(); upd() }
            k.addView(plus, LinearLayout.LayoutParams(dp(76), dp(48)))
            k.addView(num, LinearLayout.LayoutParams(dp(84), dp(68)))
            k.addView(minus, LinearLayout.LayoutParams(dp(76), dp(48)))
            return k
        }
        val hourCol = colOf(hourNum, "hour", { h24 = (h24 + 1) % 24 }, { h24 = (h24 + 23) % 24 })
        val minCol = colOf(minNum, "minute", { mm = (mm + 1) % 60 }, { mm = (mm + 59) % 60 })
        hourNum.setOnClickListener {
            numberSheet("Hour", if (h24 % 12 == 0) 12 else h24 % 12, 1..12) { n -> h24 = (n % 12) + (if (h24 >= 12) 12 else 0); upd() }
        }
        minNum.setOnClickListener { numberSheet("Minutes", mm, 0..59) { n -> mm = n; upd() } }
        am.setOnClickListener { if (h24 >= 12) h24 -= 12; upd() }
        pm.setOnClickListener { if (h24 < 12) h24 += 12; upd() }
        val ap = column(0)
        ap.addView(am, LinearLayout.LayoutParams(dp(64), dp(52)))
        ap.addView(pm, LinearLayout.LayoutParams(dp(64), dp(52)).apply { topMargin = dp(8) })

        val r = row()
        r.gravity = Gravity.CENTER
        r.addView(hourCol)
        r.addView(label(":", 40f, c.text, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(18), LinearLayout.LayoutParams.WRAP_CONTENT))
        r.addView(minCol)
        r.addView(ap, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) })
        upd()
        return r
    }

    private fun pickTime(title: String, initial: Int, onPicked: (Int) -> Unit) {
        val v = column(24)
        v.add(label(title, 24f, c.text, true))
        var cur = initial
        v.add(timePickerView(initial) { cur = it }, 16)
        val d = sheet(ScrollView(this).apply { addView(v) })
        v.add(btn("Set", c.acc, c.ink, 19f, bold = true) { d.dismiss(); onPicked(cur) }, 20, 60)
        v.add(btn("Cancel", c.tile, c.text) { d.dismiss() }, 10, 56)
        d.show()
    }

    // ---------------- Daily schedule ----------------

    private fun scheduleCard(compact: Boolean): View {
        val list = p.schedule()
        val has = list.isNotEmpty()
        val on = has && p.schedOn
        val fill = if (on) c.acc else c.bg
        val fg = if (on) c.ink else c.text
        val k = column(if (compact) 14 else 16)
        k.background = ShapeBg(ShapeBg.SQUIRCLE, fill, if (on) 0 else c.line, if (on) 0f else dpf(2), dpf(28))
        k.foreground = ripple(ShapeBg.SQUIRCLE, c.dark, dpf(28))
        k.isClickable = true
        k.isFocusable = true
        k.setOnClickListener { openSchedule() }
        val head = row()
        head.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_calendar)
            imageTintList = ColorStateList.valueOf(fg)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(22), dp(22)))
        head.add(label(if (has) "Daily schedule" else "Set daily schedule", 19f, fg, true), 10)
        if (has) {
            val sw = themedSwitch(on, onAccent = on)
            sw.contentDescription = "Daily schedule on or off"
            sw.setOnCheckedChangeListener { _, checked ->
                if (checked) turnOnSchedule() else {
                    Engine.stopSchedule(this)
                    toast("Daily schedule off. Your times are kept.")
                    render()
                }
            }
            head.add(sw, 8, 0, 0f)
        }
        k.add(head)
        val sub = if (has) {
            val times = list.map { Engine.fmtMin(it.first) }
            val shown = if (times.size <= 3) times.joinToString(", ") else times.take(3).joinToString(", ") + " +${times.size - 3}"
            (if (list.size == 1) "1 time" else "${list.size} times") + " · " + shown + if (!on) " · off" else ""
        } else "Put reminders at specific times through the day"
        k.add(label(sub, 15f, if (on) c.ink else c.muted).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, 4)
        k.add(DayStripView(this, p.wakeMin, p.sleepMin, list.map { it.first }, c.dark), if (compact) 10 else 12, 28)
        return k
    }

    private fun turnOnSchedule() {
        if (p.schedule().isEmpty()) { render(); return }
        if (p.mode == Mode.INTERVAL) {
            bothSheet(false, Engine.intervalName(p).lowercase(), { Engine.startSchedule(this) }, { render() })
        } else {
            Engine.startSchedule(this)
            toast("Daily schedule on")
            render()
        }
    }

    /** Asked when the second kind of reminder is switched on while the other is running. */
    private fun bothSheet(newIsInterval: Boolean, ivName: String, startNew: () -> Unit, after: () -> Unit) {
        val newL = if (newIsInterval) ivName else "the daily schedule"
        val oldL = if (newIsInterval) "the daily schedule" else ivName
        val v = column(24)
        v.add(label("Run your interval reminders and daily schedule together?", 24f, c.text, true))
        v.add(label("You'd get your $ivName reminders and your daily schedule. If two land on the same minute, they come as one double reminder.", 17f, c.muted), 10)
        val d = sheet(ScrollView(this).apply { addView(v) })
        var done = false
        fun finish() { if (!done) { done = true; after() } }
        v.add(btn("Yes, both", c.acc, c.ink, 18f, bold = true) { d.dismiss(); startNew(); finish() }, 20, 60)
        v.add(btn("Only " + newL, c.tile, c.text, 17f) {
            d.dismiss()
            if (newIsInterval) Engine.stopSchedule(this) else Engine.stopInterval(this)
            startNew()
            finish()
        }, 10, 58)
        v.add(btn("Keep only " + oldL, c.bg, c.text, 17f, stroke = c.line) { d.dismiss(); finish() }, 10, 58)
        d.setOnDismissListener { finish() }
        d.show()
    }

    private fun draftKey(list: List<Dot>) = list.sortedBy { it.m }.joinToString("|") { "${it.m}:${it.name.trim()}" }

    private fun openSchedule() {
        draft = p.schedule().map { Dot(it.first, it.second) }.toMutableList()
        draftSaved = draftKey(draft)
        if (draft.isEmpty()) showTemplates() else { screen = "schedule"; render() }
    }

    private fun showTemplates() {
        val v = column(24)
        val head = row()
        head.add(label("Set daily schedule", 26f, c.text, true))
        v.add(head)
        v.add(label("Put reminders at specific times through the day. Pick a starting point, then move, add or remove times.", 17f, c.muted), 8)
        val d = sheet(ScrollView(this).apply { addView(v) })
        head.addView(btn("Cancel", c.tile, c.text, 16f) { d.dismiss() }, LinearLayout.LayoutParams(dp(96), dp(44)).apply { marginStart = dp(12) })
        val templates = listOf(
            Triple("Twice a day", "${Engine.fmtMin(p.dayMin)} and ${Engine.fmtMin(p.nightMin)}", listOf(p.dayMin, p.nightMin)),
            Triple("4 times a day", "${Engine.fmtMin(p.dayMin)}, 2:00 pm, 6:00 pm and ${Engine.fmtMin(p.nightMin)}", listOf(p.dayMin, 14 * 60, 18 * 60, p.nightMin)),
            Triple("Start blank", "Place your own times on the day scale", emptyList())
        )
        for ((title, sub, mins) in templates) {
            val k = card(c.tile, 18)
            k.add(label(title, 19f, c.text, true))
            k.add(label(sub, 16f, c.muted), 4)
            k.add(DayStripView(this, p.wakeMin, p.sleepMin, mins, c.dark), 12, 28)
            k.foreground = ripple(ShapeBg.SQUIRCLE, c.dark, dpf(30))
            k.isClickable = true
            k.setOnClickListener {
                draft = mins.distinct().map { Dot(it, "") }.toMutableList()
                draftSaved = ""
                d.dismiss()
                screen = "schedule"
                render()
            }
            v.add(k, 12)
        }
        d.show()
    }

    /** The whole day fits on screen: the scale takes whatever height is left. */
    private fun scheduleView(): View {
        val col = column(20)
        val head = row()
        head.addView(btn("Back", c.tile, c.text, 17f) { leaveSchedule() }, LinearLayout.LayoutParams(dp(88), dp(48)))
        head.add(label("Daily schedule", 22f, c.text, true).apply { gravity = Gravity.CENTER })
        head.addView(View(this), LinearLayout.LayoutParams(dp(88), dp(48)))
        col.add(head)
        col.add(label("Tap to add · drag to move · tap a time to edit", 15f, c.muted).apply { gravity = Gravity.CENTER }, 8)
        col.addView(DayScaleView(this, p.wakeMin, p.sleepMin, draft, c, { render() }, { dot -> editDot(dot) }),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(8) })

        val night = draft.filter { Sched.isNight(it.m, p.wakeMin, p.sleepMin) }
        if (night.isNotEmpty()) {
            val np = Pals.NIGHT
            val k = card(Sched.nightBand(c.dark), 12)
            val r = row()
            val t = if (night.size == 1) "1 time is in sleep hours, so it comes silently" else "${night.size} times are in sleep hours, so they come silently"
            r.add(label(t, 15f, np.text))
            r.addView(btn("Sleep hours", np.acc, np.ink, 15f, bold = true, dark = true) { sleepHoursSheet() },
                LinearLayout.LayoutParams(dp(116), dp(44)).apply { marginStart = dp(10) })
            k.add(r)
            col.add(k, 10)
        }

        val n = draft.size
        val savedCount = p.schedule().size
        val bottom = row()
        bottom.add(btn("Add a time", c.bg, c.text, 17f, bold = true, stroke = c.line) {
            pickTime("Add a time", 12 * 60) { m ->
                val nd = Dot(m, "")
                draft.add(nd)
                Sched.settle(draft, nd, 1)
                render()
            }
        }, 0, 56)
        val save = when {
            n > 0 -> btn(if (p.schedOn) "Save" else "Save and turn on", c.acc, c.ink, 17f, bold = true) { saveSchedule() }
            savedCount > 0 -> btn("Remove all", c.red, c.bg, 17f, bold = true) { saveSchedule() }
            else -> btn("Save", c.tile, c.muted, 17f) { toast("Tap the scale to add a time") }
        }
        bottom.add(save, 10, 56)
        col.add(bottom, 12)
        return col
    }

    private fun saveSchedule() {
        if (draft.isEmpty()) {
            val v = column(24)
            v.add(label("Remove all reminders?", 26f, c.text, true))
            v.add(label("Your daily schedule will be empty and turned off. You can set it up again any time.", 17f, c.muted), 8)
            val d = sheet(v)
            v.add(btn("Remove all reminders", c.red, c.bg, bold = true) {
                d.dismiss()
                p.setSchedule(emptyList())
                if (p.schedOn) Engine.stopSchedule(this) else Engine.reschedule(this)
                draftSaved = ""
                toast("Daily schedule removed")
                screen = "home"
                render()
            }, 20, 60)
            v.add(btn("Keep editing", c.tile, c.text) { d.dismiss() }, 10, 60)
            d.show()
            return
        }
        p.setSchedule(draft.map { it.m to it.name.trim() })
        draftSaved = draftKey(draft)
        val done = { toast("Daily schedule saved"); screen = "home"; render() }
        when {
            p.schedOn -> { Engine.reschedule(this); done() }
            p.mode == Mode.INTERVAL -> bothSheet(false, Engine.intervalName(p).lowercase(), { Engine.startSchedule(this) }, done)
            else -> { Engine.startSchedule(this); done() }
        }
    }

    private fun leaveSchedule() {
        if (draftKey(draft) == draftSaved) { screen = "home"; render(); return }
        val v = column(24)
        v.add(label("Discard your changes?", 26f, c.text, true))
        v.add(label("The schedule stays as it was before you opened it.", 17f, c.muted), 8)
        val d = sheet(v)
        v.add(btn("Discard changes", c.red, c.bg, bold = true) { d.dismiss(); screen = "home"; render() }, 20, 60)
        v.add(btn("Keep editing", c.tile, c.text) { d.dismiss() }, 10, 60)
        d.show()
    }

    private fun editDot(dot: Dot) {
        val v = column(24)
        v.add(label("Edit reminder", 24f, c.text, true))
        val nightLbl = label("In your sleep hours, so it comes as a silent notification.", 15f, c.muted)
        val input = EditText(this)
        val suggBox = column(0)
        fun refresh() {
            nightLbl.visibility = if (Sched.isNight(dot.m, p.wakeMin, p.sleepMin)) View.VISIBLE else View.GONE
            val ideas = Sched.suggestions(dot.m, p.wakeMin, p.sleepMin)
            input.hint = ideas[0]
            suggBox.removeAllViews()
            suggBox.add(grid(ideas.map { s -> btn(s, c.tile, c.text, 16f) { input.setText(s); input.setSelection(s.length) } }, 2, 48))
        }
        v.add(timePickerView(dot.m) { m -> dot.m = m; refresh() }, 14)
        v.add(nightLbl, 8)
        v.add(label("Name (optional)", 16f, c.muted), 14)
        input.setText(dot.name)
        input.setHintTextColor(c.muted)
        input.setTextColor(c.text)
        input.highlightColor = c.line
        input.textSize = 19f
        input.typeface = Fonts.regular
        input.isSingleLine = true
        input.background = ShapeBg(ShapeBg.SQUIRCLE, c.bg, c.line, dpf(2), dpf(16))
        input.setPadding(dp(16), 0, dp(16), 0)
        v.add(input, 8, 56)
        v.add(label("Ideas for this time", 15f, c.muted), 12)
        v.add(suggBox, 8)
        val d = sheet(ScrollView(this).apply { addView(v) })
        v.add(btn("Done", c.acc, c.ink, 19f, bold = true) {
            dot.name = input.text.toString().trim()
            Sched.settle(draft, dot, 1)
            d.dismiss()
        }, 16, 60)
        v.add(btn("Remove this reminder", c.bg, c.red, 17f, stroke = c.line) {
            draft.remove(dot)
            d.dismiss()
        }, 10, 52)
        d.setOnDismissListener { render() }
        refresh()
        d.show()
    }

    private fun sleepHoursSheet() {
        val v = column(24)
        v.add(label("Sleep hours", 26f, c.text, true))
        v.add(label("Reminders during sleep hours come as silent notifications.", 17f, c.muted), 8)
        val d = sheet(v)
        val rows = column(0)
        settingRow(rows, "Wake up", Engine.fmtMin(p.wakeMin)) {
            pickTime("Wake up", p.wakeMin) { raw ->
                checkNoon(raw, "wake-up time") { m ->
                    if (m == p.sleepMin) toast("Wake-up and sleep times need to be different")
                    else { p.wakeMin = m; Engine.reschedule(this); d.dismiss(); render() }
                }
            }
        }
        settingRow(rows, "Sleep", Engine.fmtMin(p.sleepMin), last = true) {
            pickTime("Sleep", p.sleepMin) { raw ->
                checkNoon(raw, "sleep time") { m ->
                    if (m == p.wakeMin) toast("Wake-up and sleep times need to be different")
                    else { p.sleepMin = m; Engine.reschedule(this); d.dismiss(); render() }
                }
            }
        }
        v.add(rows, 12)
        v.add(btn("Done", c.tile, c.text) { d.dismiss() }, 16, 56)
        d.show()
    }

    // ---------------- History ----------------

    private fun isMarker(s: String) = s.startsWith("Started") || s.startsWith("Switched") || s.startsWith("Stopped") || s == "Course finished"

    private fun dayTitle(t: Long): String {
        val today = Engine.dayStart(System.currentTimeMillis())
        val d = Engine.dayStart(t)
        return when (d) {
            today -> "Today"
            Engine.at(today, 0, -1) -> "Yesterday"
            else -> SimpleDateFormat("EEE d MMM", Locale.ENGLISH).format(Date(t))
        }
    }

    private fun historyView(): View {
        val col = column(20)
        val head = row()
        head.addView(btn("Back", c.tile, c.text, 17f) { screen = "home"; render() }, LinearLayout.LayoutParams(dp(88), dp(48)))
        head.add(label("History", 22f, c.text, true).apply { gravity = Gravity.CENTER })
        head.addView(View(this), LinearLayout.LayoutParams(dp(88), dp(48)))
        col.add(head)

        val log = p.allLog()
        if (log.none { !isMarker(it.second) }) {
            col.add(label("Nothing here yet", 26f, c.text, true), 28)
            col.add(label("Doses you take, miss or put off will show up here.", 17f, c.muted), 6)
            return col
        }

        // This run: everything since the most recent start.
        val startIdx = log.indexOfLast { it.second.startsWith("Started") }
        val run = if (startIdx >= 0) log.subList(startIdx, log.size) else log
        val taken = run.count { it.second.startsWith("Taken") }
        val missed = run.count { it.second.startsWith("Missed") }
        val k = card(c.tile, 18)
        if (p.anyOn) {
            k.add(label("This run · " + Engine.modeName(p), 19f, c.text, true))
            if (startIdx >= 0) k.add(label("Since " + dayTitle(log[startIdx].first).lowercase().replaceFirstChar { it.uppercase() } + ", " + Engine.fmt(log[startIdx].first), 16f, c.muted), 2)
        } else {
            k.add(label("Last run", 19f, c.text, true))
        }
        k.add(label("$taken taken · $missed missed", 22f, c.text, true), 10)
        col.add(k, 16)

        var lastDay = -1L
        val list = column(0)
        for ((t, s) in log.asReversed().take(400)) {
            val day = Engine.dayStart(t)
            if (day != lastDay) {
                lastDay = day
                list.add(label(dayTitle(t), 17f, c.muted, true), if (list.childCount == 0) 0 else 18)
            }
            if (isMarker(s)) {
                val m = card(c.custom, 12)
                val r = row()
                val text = when {
                    s.startsWith("Started") -> "Started" + s.removePrefix("Started").replace(":", " ·")
                    s.startsWith("Switched") -> "Switched to" + s.removePrefix("Switched:").let { " $it".replace("  ", " ") }
                    s.startsWith("Stopped:") -> "Stopped" + s.removePrefix("Stopped").replace(":", " ·")
                    else -> s
                }
                r.add(label(text, 16f, c.text, true))
                r.add(label(Engine.fmt(t), 16f, c.muted).apply { gravity = Gravity.END }, 8, 0, 0f)
                m.add(r)
                list.add(m, 8)
            } else {
                val r = row()
                r.setPadding(0, dp(9), 0, dp(9))
                r.add(label(Engine.fmt(t), 18f, c.text))
                val missedRow = s.startsWith("Missed")
                val takenRow = s.startsWith("Taken")
                val color = when { missedRow -> c.red; takenRow -> c.text; else -> c.muted }
                r.add(label(s.replace(" · ", "\n"), 16f, color, missedRow || takenRow).apply { gravity = Gravity.END })
                list.add(r)
                list.add(View(this).apply { setBackgroundColor(c.line) }, 0, 1)
            }
        }
        col.add(list, 18)
        return col
    }

    private fun askNap() {
        val v = column(24)
        v.add(label("Nap for how long?", 26f, c.text, true))
        v.add(label("No chimes during the nap. Doses still appear as silent notifications.", 17f, c.muted), 8)
        val d = sheet(v)
        val lengths = listOf("30 min" to 30, "1 hour" to 60, "1.5 hours" to 90, "2 hours" to 120)
        v.add(grid(lengths.map { (n, m) -> btn(n, c.tile, c.text) { d.dismiss(); Engine.startNap(this, m); render() } }, 2, 60), 16)
        v.add(btn("Other length", c.bg, c.text, stroke = c.line) {
            d.dismiss()
            askNumber("Nap length in minutes", 45) { n -> Engine.startNap(this, n); render() }
        }, 10, 56)
        d.show()
    }

    private fun askStop() {
        val v = column(24)
        val both = p.mode == Mode.INTERVAL && p.schedOn
        v.add(label(if (both) "Stop which reminders?" else "Stop all reminders?", 26f, c.text, true))
        v.add(label(if (both) "Your daily schedule keeps its times when it's off." else "No more chimes until you turn reminders on again.", 17f, c.muted), 8)
        val d = sheet(v)
        if (both) {
            v.add(btn("Stop " + Engine.intervalName(p).lowercase(), c.tile, c.text, 17f) { d.dismiss(); Engine.stopInterval(this); render() }, 20, 58)
            v.add(btn("Stop the daily schedule", c.tile, c.text, 17f) { d.dismiss(); Engine.stopSchedule(this); render() }, 10, 58)
            v.add(btn("Stop both", c.red, c.bg, bold = true) { d.dismiss(); Engine.stop(this); render() }, 10, 58)
        } else {
            v.add(btn("Stop reminders", c.red, c.bg, bold = true) { d.dismiss(); Engine.stop(this); render() }, 20, 62)
        }
        v.add(btn("Keep them", c.bg, c.text, stroke = c.line) { d.dismiss() }, 10, 58)
        d.show()
    }

    // ---------------- Dialog helpers ----------------

    private fun confirm(
        title: String, kicker: String, big: String, why: String,
        yes: String, no: String, onNo: () -> Unit = {}, onYes: () -> Unit
    ) {
        val v = column(24)
        v.add(label(title, 26f, c.text, true))
        val box = card(c.tile)
        box.add(label(kicker, 17f, c.muted))
        box.add(label(big, 34f, c.text, true))
        box.add(label(why, 17f, c.text))
        v.add(box, 16)
        val d = sheet(v)
        v.add(btn(yes, c.acc, c.ink, bold = true) { d.dismiss(); onYes() }, 20, 62)
        v.add(btn(no, c.tile, c.text) { d.dismiss(); onNo() }, 10, 62)
        d.setOnCancelListener { onNo() }
        d.show()
    }

    /** Catches a 12 o'clock AM/PM slip: noon for a sleep or night time, midnight for a wake-up time. */
    private fun checkNoon(m: Int, what: String, onResult: (Int) -> Unit) {
        val wake = what == "wake-up time"
        if ((!wake && m != 12 * 60) || (wake && m != 0)) { onResult(m); return }
        val v = column(24)
        if (wake) {
            v.add(label("Midnight or 12 noon?", 28f, c.text, true))
            v.add(label("You set your wake-up time to 12:00 am, which is midnight.", 18f, c.text), 10)
            v.add(label("Did you mean 12 noon?", 18f, c.text, true), 10)
        } else {
            v.add(label("12 noon or midnight?", 28f, c.text, true))
            val extra = if (what == "sleep time") " Your last chime would come at 11:55 am." else ""
            v.add(label("You set your $what to 12:00 pm, which is noon.$extra", 18f, c.text), 10)
            v.add(label("Did you mean midnight?", 18f, c.text, true), 10)
        }
        val d = sheet(v)
        d.setCancelable(false)
        val fixed = if (wake) 12 * 60 else 0
        v.add(btn(if (wake) "12 noon (12:00 pm)" else "Midnight (12:00 am)", c.acc, c.ink, bold = true) {
            d.dismiss(); onResult(fixed)
        }, 20, 62)
        v.add(btn(if (wake) "Yes, midnight" else "Yes, 12 noon", c.tile, c.text) { d.dismiss(); onResult(m) }, 10, 62)
        d.show()
    }

    private fun askNumber(title: String, initial: Int, onNumber: (Int) -> Unit) {
        val v = column(24)
        v.add(label(title, 24f, c.text, true))
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER
        input.setText(initial.toString())
        input.textSize = 26f
        input.typeface = Fonts.bold
        input.setTextColor(c.text)
        input.backgroundTintList = ColorStateList.valueOf(c.acc)
        v.add(input, 12)
        val d = sheet(v)
        v.add(btn("OK", c.acc, c.ink, bold = true) {
            val n = input.text.toString().toIntOrNull() ?: 0
            if (n in 1..999) { d.dismiss(); onNumber(n) } else toast("Enter a number between 1 and 999")
        }, 16, 58)
        v.add(btn("Cancel", c.tile, c.text) { d.dismiss() }, 10, 58)
        d.show()
    }

    // ---------------- Setup ----------------

    private fun setupView(): View {
        val col = column(24)
        col.add(label("Step $setupStep of 3", 18f, c.muted), 28)
        when (setupStep) {
            1 -> {
                col.add(label("When do you wake up and go to sleep?", 32f, c.text, true), 12)
                col.add(label("Chimes only ring while you're awake. The first one comes 5 minutes after you wake up, the last 5 minutes before you sleep.", 19f, c.muted), 12)
                col.add(timeRows(), 20)
                col.add(label("You can change these later in Settings.", 17f, c.muted), 12)
                col.add(btn("Continue", c.acc, c.ink, 21f, bold = true) { setupStep = 2; render() }, 32, 64)
            }
            2 -> {
                col.add(label("Let Medicinely ring reliably", 32f, c.text, true), 12)
                col.add(label("Allow each of these so the phone never blocks a chime.", 19f, c.muted), 12)
                col.add(permissionsBlock(), 20)
                col.add(btn("Continue", c.acc, c.ink, 21f, bold = true) { setupStep = 3; render() }, 32, 64)
            }
            else -> {
                col.add(label("Play a test chime", 32f, c.text, true), 12)
                col.add(label("Try it with your phone on silent. You should still hear it.", 19f, c.muted), 12)
                col.add(btn("Play test chime", c.bg, c.text, 20f, bold = true, stroke = c.line) {
                    Chime.play(this, p.chime, ignoreNap = true)
                }, 24, 64)
                col.add(btn("I heard it, finish setup", c.acc, c.ink, 20f, bold = true) {
                    p.setupDone = true; screen = "home"; render()
                }, 12, 64)
                col.add(btn("I didn't hear it", c.tile, c.text) { setupStep = 2; render() }, 12, 58)
                col.add(label("If you didn't hear it, check the permissions on the previous step and make sure Do Not Disturb allows alarms.", 16f, c.muted), 12)
            }
        }
        return col
    }

    private fun settingRow(parent: LinearLayout, key: String, value: String, last: Boolean = false, onClick: () -> Unit) {
        val r = row()
        r.minimumHeight = dp(60)
        r.add(label(key, 19f, c.text))
        r.add(label(value, 19f, c.text, true).apply { gravity = Gravity.END })
        r.isClickable = true
        r.setOnClickListener { onClick() }
        parent.add(r)
        if (!last) parent.add(View(this).apply { setBackgroundColor(c.line) }, 0, 1)
    }

    private fun timeRows(): View {
        val list = column(0)
        settingRow(list, "Wake up", Engine.fmtMin(p.wakeMin)) {
            pickTime("Wake up", p.wakeMin) { raw ->
                checkNoon(raw, "wake-up time") { m ->
                    if (m == p.sleepMin) toast("Wake-up and sleep times need to be different")
                    else { p.wakeMin = m; Engine.reschedule(this); render(keepScroll = true) }
                }
            }
        }
        settingRow(list, "Sleep", Engine.fmtMin(p.sleepMin), last = true) {
            pickTime("Sleep", p.sleepMin) { raw ->
                checkNoon(raw, "sleep time") { m ->
                    if (m == p.wakeMin) toast("Wake-up and sleep times need to be different")
                    else { p.sleepMin = m; Engine.reschedule(this); render(keepScroll = true) }
                }
            }
        }
        return list
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun permissionsBlock(): View {
        val col = column(0)
        val nm = getSystemService(NotificationManager::class.java)
        val pm = getSystemService(PowerManager::class.java)

        col.add(permRow("Notifications", "So reminders can appear", nm.areNotificationsEnabled()) {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            else openAppSettings()
        })
        if (Build.VERSION.SDK_INT >= 34) {
            col.add(permRow("Reminder screen", "Shows Medicine Time over the lock screen", nm.canUseFullScreenIntent()) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                } catch (e: Exception) { openAppSettings() }
            }, 12)
        }
        col.add(permRow("No battery limits", "Stops the phone from blocking chimes to save battery", pm.isIgnoringBatteryOptimizations(packageName)) {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (e: Exception) { openAppSettings() }
        }, 12)
        val brand = Build.MANUFACTURER.lowercase()
        val strict = listOf("xiaomi", "redmi", "poco", "oppo", "vivo", "realme", "oneplus", "huawei", "honor", "iqoo")
        if (strict.any { brand.contains(it) }) {
            col.add(permRow(
                "Autostart",
                "This phone needs one more step: in App info, turn on Autostart and set Battery to No restrictions.",
                false, "Open app info"
            ) { openAppSettings() }, 12)
        }
        return col
    }

    private fun permRow(title: String, desc: String, ok: Boolean, button: String = "Allow", onClick: () -> Unit): View {
        val k = card(c.tile, 18)
        k.add(label(title, 20f, c.text, true))
        k.add(label(desc, 16f, c.muted), 4)
        if (ok) k.add(label("Done", 18f, c.text, true), 10)
        else k.add(btn(button, c.acc, c.ink, bold = true) { onClick() }, 12, 54)
        return k
    }

    // ---------------- Settings ----------------

    private fun settingsView(): View {
        val col = column(24)
        val head = row()
        head.add(label("Settings", 30f, c.text, true))
        head.add(btn("Back", c.tile, c.text, 17f) { screen = "home"; render() }, 0, 48, 0f).apply {
            minimumWidth = dp(96)
        }
        col.add(head)

        col.add(timeRows(), 16)
        val more = column(0)
        more.add(View(this).apply { setBackgroundColor(c.line) }, 0, 1)
        val sched = p.schedule().isNotEmpty()
        settingRow(more, "Reminders run", if (p.courseDays > 0) "${p.courseDays} days" else "Until stopped", last = !sched) { askCourse() }
        if (sched) {
            val n = p.schedule().size
            settingRow(more, "Daily schedule", if (n == 1) "1 time" else "$n times", last = true) { openSchedule() }
        }
        col.add(more)

        col.add(label("App look", 18f, c.muted), 24)
        val looks = listOf("Day to night", "Always light", "Always dark")
        col.add(grid(looks.mapIndexed { i, n ->
            if (p.themeMode == i) btn(n, c.acc, c.ink, 16f, bold = true) {}
            else btn(n, c.tile, c.text, 16f) { p.themeMode = i; render(keepScroll = true) }
        }, 3, 58, 8), 10)

        if (p.themeMode == 0) {
            col.add(label("Night look runs", 18f, c.muted), 22)
            val sunOn = p.nightSource == 1 && p.hasLoc
            col.add(choice("7:00 pm to 7:00 am", null, !sunOn) { p.nightSource = 0; render(keepScroll = true) }, 10)
            val sun = Theme.sunTimes(p, System.currentTimeMillis())
            val sunSub = if (sunOn && sun != null) "Today: ${Engine.fmt(sun[1])} to ${Engine.fmt(sun[0])}"
                         else "Uses your approximate location"
            col.add(choice("Sunset to sunrise", sunSub, sunOn) { if (!sunOn) askLocation() }, 10)
        }

        col.add(label("Chime", 18f, c.muted), 24)
        col.add(grid(Chime.names.mapIndexed { i, name ->
            if (p.chime == i) btn(name, c.acc, c.ink, 17f, bold = true) { Chime.play(this, i, true) }
            else btn(name, c.tile, c.text, 17f) { p.chime = i; Chime.play(this, i, true); render(keepScroll = true) }
        }, 2, 56, 8), 10)

        col.add(label("Chime volume", 18f, c.muted), 24)
        val sb = SeekBar(this)
        sb.max = 90
        sb.progress = p.volume - 10
        sb.progressTintList = ColorStateList.valueOf(c.acc)
        sb.thumbTintList = ColorStateList.valueOf(c.acc)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, value: Int, fromUser: Boolean) {}
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {
                p.volume = s.progress + 10
                Chime.play(this@MainActivity, p.chime, true)
            }
        })
        col.add(sb, 8, 48)

        col.add(btn("Play test chime", c.bg, c.text, bold = true, stroke = c.line) { Chime.play(this, p.chime, true) }, 16, 60)

        col.add(label("Permissions", 18f, c.muted), 28)
        col.add(permissionsBlock(), 8)

        col.add(label("Version ${BuildConfig.VERSION_NAME}", 15f, c.muted), 24)
        return col
    }

    private fun choice(title: String, sub: String?, on: Boolean, onClick: () -> Unit): View {
        val k = card(if (on) c.acc else c.tile, 16)
        k.add(label(title, 19f, if (on) c.ink else c.text, on))
        if (sub != null) k.add(label(sub, 16f, if (on) c.ink else c.muted), 2)
        k.isClickable = true
        k.setOnClickListener { onClick() }
        return k
    }

    private fun askCourse() {
        val v = column(24)
        v.add(label("How long should reminders run?", 24f, c.text, true))
        val d = sheet(v)
        v.add(btn("Until I stop them", c.tile, c.text) {
            d.dismiss(); Engine.setCourse(this, 0); render(keepScroll = true)
        }, 16, 60)
        v.add(btn("A set number of days", c.tile, c.text) {
            d.dismiss()
            askNumber("Number of days, counting today", if (p.courseDays > 0) p.courseDays else 7) { n ->
                Engine.setCourse(this, n); render(keepScroll = true)
            }
        }, 10, 60)
        d.show()
    }

    // ---------------- Sunset location (asked only from Settings) ----------------

    private fun askLocation() {
        val v = column(24)
        v.add(label("Use your local sunset?", 28f, c.text, true))
        v.add(label("Medicinely will ask for your approximate location, only to work out sunset and sunrise where you are. It isn't used for anything else.", 18f, c.text), 12)
        v.add(label("If you'd rather not, the night look runs from 7:00 pm to 7:00 am.", 17f, c.muted), 10)
        val d = sheet(v)
        v.add(btn("Yes, use my location", c.acc, c.ink, bold = true) {
            d.dismiss()
            if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) findLocation()
            else requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOCATION)
        }, 20, 62)
        v.add(btn("Keep 7 pm to 7 am", c.tile, c.text) { d.dismiss() }, 10, 62)
        v.add(label("You can switch back any time in Settings.", 15f, c.muted).apply { gravity = Gravity.CENTER }, 12)
        d.show()
    }

    private fun saveLocation(l: Location) {
        // Rounded to about 1 km: plenty for sunset times.
        p.lat = ((l.latitude * 100).roundToInt() / 100.0).toFloat()
        p.lon = ((l.longitude * 100).roundToInt() / 100.0).toFloat()
        p.hasLoc = true
    }

    private fun lastKnown(lm: LocationManager): Location? {
        var best: Location? = null
        for (prov in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)) {
            try {
                val l = lm.getLastKnownLocation(prov)
                if (l != null && (best == null || l.time > best.time)) best = l
            } catch (e: Exception) { }
        }
        return best
    }

    private fun refreshLocationQuietly() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val lm = getSystemService(LocationManager::class.java) ?: return
        lastKnown(lm)?.let { saveLocation(it) }
    }

    private fun locationFound(l: Location?) {
        if (l == null) {
            toast("Couldn't find your location. The night look stays 7 pm to 7 am.")
            return
        }
        saveLocation(l)
        p.nightSource = 1
        val s = Theme.sunTimes(p, System.currentTimeMillis())
        if (s != null) toast("Night look now runs from sunset (${Engine.fmt(s[1])}) to sunrise (${Engine.fmt(s[0])})")
        render(keepScroll = true)
    }

    private fun findLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val lm = getSystemService(LocationManager::class.java) ?: return
        val known = lastKnown(lm)
        if (known != null) { locationFound(known); return }
        val prov = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> null
        }
        if (prov == null) {
            toast("Turn on location in your phone's settings, then try again.")
            return
        }
        toast("Finding your location…")
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                lm.getCurrentLocation(prov, null, mainExecutor) { l -> locationFound(l) }
            } else {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(prov, object : LocationListener {
                    override fun onLocationChanged(l: Location) { locationFound(l) }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }, Looper.getMainLooper())
            }
        } catch (e: Exception) {
            locationFound(null)
        }
    }

    companion object {
        private const val REQ_LOCATION = 7
    }
}
