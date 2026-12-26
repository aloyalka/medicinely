package app.medicinely

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** The full-screen "Medicine Time" card, shown over the lock screen. */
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

    private fun build() {
        val p = Prefs(this)
        if (p.pendingDueMs == 0L) { finish(); return }
        T.use(this)
        val sleep = p.currentIsSleep
        val c = if (sleep) Pals.SLEEP else T.c
        window.statusBarColor = c.bg
        window.navigationBarColor = c.bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            if (c.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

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
            if (p.currentName.isNotEmpty()) root.add(centered(p.currentName, 22f, c.text, true), 6)
            root.add(centered(Engine.modeName(p), 18f, c.muted), 6)
            if (movedTo > 0) {
                val b = card(c.tile, 14)
                b.add(centered("Bedtime moved to " + Engine.fmt(movedTo) + " tonight", 18f, c.text, true))
                root.add(b, 14)
            }
            if (p.missedFlag) {
                val m = card(c.warnBg, 16)
                m.add(centered("You may have missed a dose", 19f, c.warnText, true))
                if (p.missedAtMs > 0) m.add(centered("The " + Engine.fmt(p.missedAtMs) + " dose wasn't marked taken", 17f, c.warnText), 4)
                root.add(m, 14)
            }
        }

        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val takenLabel = if (p.missedFlag && !sleep) "Taken now" else "Taken"
        val taken = blobButton(takenLabel, c.acc, c.ink, c.dark) { taken() }
        val size = dp(if (sleep) 200 else 224)
        root.addView(taken, LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        if (sleep) {
            root.add(centered("Still up? Move bedtime by", 18f, c.muted), 8)
            val opts = listOf("30 min" to 30, "1 hr" to 60, "1.5 hrs" to 90)
            root.add(grid(opts.map { (n, m) -> btn(n, c.tile, c.text, 18f, dark = true) { move(m) } }, 3, 60, 8), 10)
            root.add(centered("Chimes carry on until your new bedtime, tonight only.", 15f, c.muted), 8)
            root.add(btn("Remind me in 15 min", c.bg, c.text, 17f, stroke = c.line, dark = true) { later(15) }, 12, 52)
        } else {
            root.add(centered("Not now, remind me in", 18f, c.muted), 8)
            val opts = listOf("15 min" to 15, "30 min" to 30, "1 hour" to 60)
            root.add(grid(opts.map { (n, m) -> btn(n, c.tile, c.text, 18f, dark = c.dark) { later(m) } }, 3, 60, 8), 10)
        }
        setContentView(root)
    }

    private fun taken() {
        Engine.taken(this)
        finish()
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
