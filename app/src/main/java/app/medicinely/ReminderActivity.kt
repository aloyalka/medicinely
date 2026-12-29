package app.medicinely

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** The full-screen reminder, shown over the lock screen. */
class ReminderActivity : Activity() {
    private var movedTo = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        build()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        build()
    }

    private fun centered(s: String, sp: Float, color: Int, bold: Boolean = false) =
        label(s, sp, color, bold).apply { gravity = Gravity.CENTER }

    private fun bars(bg: Int, dark: Boolean) {
        window.statusBarColor = bg
        window.navigationBarColor = bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            if (dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }

    private fun build() {
        val p = Prefs(this)
        val iv = p.pendingDueMs > 0
        val sc = p.schedPendingMs > 0
        if (!iv && !sc) { finish(); return }
        T.use(this)
        when {
            iv && sc -> buildDouble(p)
            iv -> buildInterval(p)
            else -> buildSchedule(p)
        }
    }

    private fun snoozeRow(root: LinearLayout, c: Pal, fill: Int = c.tile, text: Int = c.text) {
        root.add(centered("Not now, remind me in", 17f, c.muted), 8)
        val opts = listOf("15 min" to 15, "30 min" to 30, "1 hour" to 60)
        root.add(grid(opts.map { (n, m) -> btn(n, fill, text, 17f, dark = c.dark) { later(m) } }, 3, 56, 8), 10)
    }

    private fun takenBlob(root: LinearLayout, c: Pal, label: String, sizeDp: Int, which: Int) {
        val taken = blobButton(label, c.acc, c.ink, c.dark) { take(which) }
        val size = dp(sizeDp)
        root.addView(taken, LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
    }

    /** An interval reminder (the before-sleep one gets the deep plum look and the move-bedtime buttons). */
    private fun buildInterval(p: Prefs) {
        val sleep = p.currentIsSleep
        val c = if (sleep) Pals.SLEEP else T.c
        bars(c.bg, c.dark)
        val root = column(24)
        root.setBackgroundColor(c.bg)
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.add(centered(Engine.fmt(System.currentTimeMillis()), 22f, c.muted), 36)
        root.add(centered("Medicine Time", 46f, c.text, true), 4)
        if (sleep) {
            val pill = card(c.tile, 12)
            pill.add(centered("Before-sleep dose", 19f, c.text, true))
            root.add(pill, 14)
            root.add(centered("Last reminder until " + Engine.fmtMin(p.wakeMin + 5), 17f, c.muted), 8)
        } else {
            root.add(centered(Engine.intervalName(p), 18f, c.muted), 6)
            if (movedTo > 0) {
                val b = card(c.tile, 14)
                b.add(centered("Bedtime moved to " + Engine.fmt(movedTo) + " tonight", 18f, c.text, true))
                root.add(b, 14)
            }
            if (p.missedFlag) missedCard(root, c, p.missedAtMs)
        }
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        takenBlob(root, c, if (p.missedFlag && !sleep) "Taken now" else "Taken", if (sleep) 200 else 224, 0)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        if (sleep) {
            root.add(centered("Still up? Move bedtime by", 18f, c.muted), 8)
            val opts = listOf("30 min" to 30, "1 hr" to 60, "1.5 hrs" to 90)
            root.add(grid(opts.map { (n, m) -> btn(n, c.tile, c.text, 18f, dark = true) { move(m) } }, 3, 60, 8), 10)
            root.add(centered("Chimes carry on until your new bedtime, tonight only.", 15f, c.muted), 8)
            root.add(btn("Remind me in 15 min", c.bg, c.text, 17f, stroke = c.line, dark = true) { later(15) }, 12, 52)
        } else {
            snoozeRow(root, c)
        }
        setContentView(root)
    }

    /** A daily-schedule reminder: its name is the headline, or "Medicine Time" if it has none. */
    private fun buildSchedule(p: Prefs) {
        val c = T.c
        bars(c.bg, c.dark)
        val root = column(24)
        root.setBackgroundColor(c.bg)
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.add(centered(Engine.fmt(System.currentTimeMillis()), 22f, c.muted), 36)
        val named = p.schedName.isNotEmpty()
        root.add(centered(if (named) p.schedName else "Medicine Time", if (named) 42f else 46f, c.text, true), 4)
        root.add(centered("Daily schedule · " + Engine.fmt(p.schedPendingMs), 18f, c.muted), 6)
        if (p.schedMissed) missedCard(root, c, p.schedMissedAtMs)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        takenBlob(root, c, if (p.schedMissed) "Taken now" else "Taken", 224, 0)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        snoozeRow(root, c)
        setContentView(root)
    }

    private fun missedCard(root: LinearLayout, c: Pal, at: Long) {
        val m = card(c.warnBg, 16)
        m.add(centered("You may have missed a dose", 18f, c.warnText, true))
        if (at > 0) m.add(centered("The " + Engine.fmt(at) + " dose wasn't marked taken", 16f, c.warnText), 4)
        root.add(m, 14)
    }

    /** Two reminders on the same minute: the top half is the interval, the bottom half the daily schedule. */
    private fun buildDouble(p: Prefs) {
        val dark = T.c.dark
        val topBg = if (dark) 0xFF2B2230.toInt() else 0xFFF6DCC0.toInt()
        val topText = if (dark) 0xFFF3E9F1.toInt() else 0xFF3A2A1E.toInt()
        val topMuted = if (dark) 0xFFC7B6C4.toInt() else 0xFF7A5A3E.toInt()
        val topBtn = if (dark) 0xFF3A2F40.toInt() else 0xFFFBF5EE.toInt()
        val botBg = if (dark) 0xFF3B2A22.toInt() else 0xFFEED6E0.toInt()
        val botText = if (dark) 0xFFF5E6D8.toInt() else 0xFF3E2430.toInt()
        val botMuted = if (dark) 0xFFD2B8A2.toInt() else 0xFF6E4A5C.toInt()
        val botBtn = if (dark) 0xFF4A3529.toInt() else 0xFFFBF5EE.toInt()
        val blobPal = T.c
        bars(topBg, dark)
        window.navigationBarColor = botBg
        val blob = dp(184)

        val top = column(24)
        top.setBackgroundColor(topBg)
        top.gravity = Gravity.CENTER_HORIZONTAL
        top.setPadding(dp(24), dp(28), dp(24), blob / 2 + dp(12))
        top.add(centered(Engine.fmt(System.currentTimeMillis()) + " · two reminders at once", 17f, topMuted))
        top.add(centered(Engine.intervalName(p), 30f, topText, true), 10)
        top.add(centered("Interval reminder" + if (p.currentIsSleep) " · before sleep" else "", 16f, topMuted), 4)
        if (p.missedFlag) top.add(centered("You may have missed the " + Engine.fmt(p.missedAtMs) + " dose", 15f, topMuted), 6)
        top.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        top.addView(btn("Only this one", topBtn, topText, 16f, dark = dark) { take(1) },
            LinearLayout.LayoutParams(dp(180), dp(46)).apply { gravity = Gravity.CENTER_HORIZONTAL })

        val bot = column(24)
        bot.setBackgroundColor(botBg)
        bot.gravity = Gravity.CENTER_HORIZONTAL
        bot.setPadding(dp(24), blob / 2 + dp(12), dp(24), dp(24))
        val named = p.schedName.isNotEmpty()
        bot.add(centered(if (named) p.schedName else "Daily schedule", 30f, botText, true))
        bot.add(centered(if (named) "Daily schedule · " + Engine.fmt(p.schedPendingMs) else Engine.fmt(p.schedPendingMs) + " reminder", 16f, botMuted), 4)
        bot.addView(btn("Only this one", botBtn, botText, 16f, dark = dark) { take(2) },
            LinearLayout.LayoutParams(dp(180), dp(46)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(12) })
        bot.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        bot.add(centered("Not now, remind me in", 16f, botMuted), 8)
        val opts = listOf("15 min" to 15, "30 min" to 30, "1 hour" to 60)
        bot.add(grid(opts.map { (n, m) -> btn(n, botBtn, botText, 17f, dark = dark) { later(m) } }, 3, 54, 8), 8)

        val halves = LinearLayout(this)
        halves.orientation = LinearLayout.VERTICAL
        halves.addView(top, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        halves.addView(bot, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val frame = FrameLayout(this)
        frame.addView(halves, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val taken = blobButton("Taken both", blobPal.acc, blobPal.ink, dark) { take(0) }
        taken.textSize = 26f
        frame.addView(taken, FrameLayout.LayoutParams(blob, blob, Gravity.CENTER))
        setContentView(frame)
    }

    private fun take(which: Int) {
        Engine.taken(this, which)
        val p = Prefs(this)
        if (p.pendingDueMs == 0L && p.schedPendingMs == 0L) finish() else build()
    }

    private fun later(minutes: Int) {
        Engine.delay(this, minutes)
        finish()
    }

    private fun move(minutes: Int) {
        movedTo = Engine.moveBedtime(this, minutes)
        build()
    }
}
