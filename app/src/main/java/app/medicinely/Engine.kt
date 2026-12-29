package app.medicinely

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** All the scheduling rules live here. */
object Engine {
    const val MIN = 60_000L
    const val NUDGE_MS = 5 * MIN
    const val EDGE_MS = 5 * MIN
    const val TYPE_DOSE = 0
    const val TYPE_NUDGE = 1
    const val TYPE_DELAY = 2
    const val ACTION_FIRE = "app.medicinely.FIRE"
    const val ACTION_TAKEN = "app.medicinely.TAKEN"
    const val ACTION_DELAY = "app.medicinely.DELAY"
    const val ACTION_AWAKE = "app.medicinely.AWAKE"
    const val ACTION_WATCH = "app.medicinely.WATCH"
    const val EXTRA_MIN = "minutes"

    class Event(val time: Long, val type: Int, val sleep: Boolean, val iv: Boolean = false, val sc: Boolean = false)

    // ---------- time helpers ----------

    fun dayStart(t: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = t
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun at(day: Long, minutes: Int, addDays: Int = 0): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = day
        c.add(Calendar.DAY_OF_YEAR, addDays)
        c.set(Calendar.HOUR_OF_DAY, minutes / 60); c.set(Calendar.MINUTE, minutes % 60)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    /** Awake window (wake, sleep) as set in Settings, for the day [offset] days from [day]. Handles sleep after midnight. */
    fun rawWindow(p: Prefs, day: Long, offset: Int): LongArray {
        val s = at(day, p.wakeMin, offset)
        var e = at(day, p.sleepMin, offset)
        if (e <= s) e = at(day, p.sleepMin, offset + 1)
        return longArrayOf(s, e)
    }

    /** Awake window including one-off changes: an early wake-up or a moved bedtime. */
    fun window(p: Prefs, day: Long, offset: Int): LongArray {
        val w = rawWindow(p, day, offset)
        if (p.earlyOrigStart > 0 && w[0] == p.earlyOrigStart) w[0] = p.earlyStart
        if (p.bedOrigEnd > 0 && w[1] == p.bedOrigEnd) w[1] = p.bedNewEnd
        return w
    }

    fun inSleepHours(p: Prefs, now: Long): Boolean {
        val today = dayStart(now)
        for (i in -1..0) {
            val w = window(p, today, i)
            if (now >= w[0] && now < w[1]) return false
        }
        return true
    }

    /** End of the awake window we're in now, or 0 during sleep hours. */
    fun awakeEnd(p: Prefs, now: Long): Long {
        val today = dayStart(now)
        for (i in -1..0) {
            val w = window(p, today, i)
            if (now >= w[0] && now < w[1]) return w[1]
        }
        return 0L
    }

    private fun nextWakeRaw(p: Prefs, now: Long): Long {
        val today = dayStart(now)
        for (i in 0..1) {
            val w = rawWindow(p, today, i)
            if (w[0] > now) return w[0]
        }
        return 0L
    }

    /** "I'm up" is offered during sleep hours, up to 8 hours before the usual wake-up. */
    fun canWakeEarly(p: Prefs, now: Long): Boolean {
        if (!p.anyOn || !inSleepHours(p, now)) return false
        val s = nextWakeRaw(p, now)
        return s > 0 && s - now <= 8 * 60 * MIN
    }

    fun intervalName(p: Prefs): String = "Every " + (if (p.intervalMin == 60) "hour" else intervalText(p.intervalMin))

    /** What's running: the interval, the daily schedule, or both. */
    fun modeName(p: Prefs): String {
        val iv = p.mode == Mode.INTERVAL
        return when {
            iv && p.schedOn -> intervalName(p) + " + daily schedule"
            iv -> intervalName(p)
            p.schedOn -> "Daily schedule"
            else -> ""
        }
    }

    fun fmt(t: Long): String = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(t)).lowercase()
    fun fmtMin(m: Int): String = fmt(at(dayStart(System.currentTimeMillis()), m))

    fun fmtDay(t: Long): String {
        val today = dayStart(System.currentTimeMillis())
        val d = dayStart(t)
        return when {
            d == today -> fmt(t)
            d == at(today, 0, 1) -> "Tomorrow, " + fmt(t)
            else -> SimpleDateFormat("EEE", Locale.ENGLISH).format(Date(t)) + ", " + fmt(t)
        }
    }

    fun isToday(t: Long): Boolean = dayStart(t) == dayStart(System.currentTimeMillis())

    fun duration(ms: Long): String {
        val mins = ((ms + MIN - 1) / MIN).toInt()
        val h = mins / 60
        val m = mins % 60
        return when {
            h == 0 -> "$m min"
            m == 0 -> "$h hr"
            else -> "$h hr $m min"
        }
    }

    fun span(interval: Int): String = intervalText(interval)

    /** 18 -> "18 min", 60 -> "1 hour", 270 -> "4 hr 30 min" */
    fun intervalText(m: Int): String {
        val h = m / 60
        val mm = m % 60
        return when {
            h == 0 -> "$mm min"
            mm == 0 -> if (h == 1) "1 hour" else "$h hours"
            else -> "$h hr $mm min"
        }
    }

    // ---------- the schedule ----------

    /** Next repeating dose: one interval after [anchor], kept inside waking hours, plus the before-sleep dose. Repeats every day until stopped. */
    fun intervalDose(p: Prefs, now: Long, interval: Int, anchor: Long, sleepOn: Boolean = p.sleepDoseOn): Event {
        val earliest = now + 5_000L
        var c = maxOf(anchor + interval * MIN, earliest)
        val today = dayStart(now)
        for (i in -1..3) {
            val w = window(p, today, i)
            val first = w[0] + EDGE_MS
            val last = w[1] - EDGE_MS
            if (last < earliest) continue
            val sleepDone = p.lastSleepDoseMs >= first
            if (sleepOn) {
                if (c >= last - EDGE_MS) {
                    // The regular dose would land at or after bedtime: the before-sleep dose comes first.
                    if (!sleepDone) return Event(maxOf(last, earliest), TYPE_DOSE, true, iv = true)
                    continue
                }
            } else if (c > last) {
                continue
            }
            if (c < first) c = first
            return Event(c, TYPE_DOSE, false, iv = true)
        }
        return Event(earliest + interval * MIN, TYPE_DOSE, false, iv = true)
    }

    const val AFTERNOON_MIN = 14 * 60
    const val EVENING_MIN = 18 * 60

    /** The old Day and night / 4 times a day times (used once, to move people onto the daily schedule). */
    fun fixedTimes(mode: Int, dayMin: Int, nightMin: Int): IntArray =
        if (mode == Mode.FOURDAY) intArrayOf(dayMin, AFTERNOON_MIN, EVENING_MIN, nightMin).distinct().sorted().toIntArray()
        else intArrayOf(dayMin, nightMin)

    fun timesFor(p: Prefs): IntArray = p.schedule().map { it.first }.distinct().sorted().toIntArray()

    /** Older versions kept one mode. Now the interval and the daily schedule are switched on separately. */
    fun migrate(p: Prefs) {
        if (p.mode == Mode.DAYNIGHT || p.mode == Mode.FOURDAY) {
            p.setSchedule(fixedTimes(p.mode, p.dayMin, p.nightMin).map { it to "" })
            p.mode = Mode.SCHEDULE
        }
        if (p.mode == Mode.SCHEDULE) {
            p.mode = Mode.NONE
            p.schedOn = true
            if (p.pendingDueMs > 0) {
                p.schedPendingMs = p.pendingDueMs
                p.schedName = p.currentName
                p.pendingDueMs = 0L
            }
        }
    }

    fun minuteOfDay(t: Long): Int {
        val c = Calendar.getInstance()
        c.timeInMillis = t
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    fun schedNameAt(p: Prefs, t: Long): String {
        val m = minuteOfDay(t)
        return p.schedule().firstOrNull { it.first == m }?.second ?: ""
    }

    fun schedLabel(name: String): String = if (name.isNotEmpty()) name else "Daily schedule"

    /** Next of a set of daily clock times. */
    fun fixedDose(p: Prefs, now: Long, times: IntArray): Event {
        val today = dayStart(now)
        var best = Long.MAX_VALUE
        val morning = times.firstOrNull { it >= p.wakeMin } ?: times.firstOrNull() ?: -1
        for (d in 0..1) for (m in times) {
            var t = at(today, m, d)
            // Up early: the morning dose moves to 5 minutes after "I'm up".
            if (p.earlyStart > 0 && m == morning && dayStart(t) == dayStart(p.earlyOrigStart)) t = p.earlyStart + EDGE_MS
            if (t > now + 1_000L && t > p.lastFireMs + 1_000L && t < best) best = t
        }
        return Event(best, TYPE_DOSE, false, sc = true)
    }

    private fun ivNext(p: Prefs, now: Long): Event? {
        if (p.mode != Mode.INTERVAL) return null
        if (p.delayUntilMs > 0 && p.pendingDueMs > 0) return null
        return intervalDose(p, now, p.intervalMin, p.anchorMs)
    }

    private fun scNext(p: Prefs, now: Long): Event? {
        if (!p.schedOn) return null
        val times = timesFor(p)
        if (times.isEmpty()) return null
        return fixedDose(p, now, times)
    }

    /** The next dose from either source. If both land on the same minute it is one double reminder. */
    fun nextDose(p: Prefs, now: Long): Event? {
        val list = listOfNotNull(ivNext(p, now), scNext(p, now)).filter { p.endMs == 0L || it.time <= p.endMs }
        if (list.isEmpty()) return null
        if (list.size == 2 && list[0].time / MIN == list[1].time / MIN) {
            return Event(minOf(list[0].time, list[1].time), TYPE_DOSE, list[0].sleep, iv = true, sc = true)
        }
        return list.minByOrNull { it.time }
    }

    fun computeNext(p: Prefs, now: Long): Event? {
        if (!p.anyOn) return null
        val d = nextDose(p, now) ?: return null
        var best: Event = d
        if (p.nudgeAtMs > now && p.nudgeAtMs < best.time) best = Event(p.nudgeAtMs, TYPE_NUDGE, false)
        if (p.delayUntilMs > 0) {
            val t = maxOf(p.delayUntilMs, now + 1_000L)
            if (t < best.time) best = Event(t, TYPE_DELAY, false)
        }
        return best
    }

    private fun firePending(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 0,
            Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_FIRE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Works out the next event and sets exactly one alarm for it. Safe to call any time. */
    fun reschedule(ctx: Context) {
        val p = Prefs(ctx)
        migrate(p)
        val now = System.currentTimeMillis()
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = firePending(ctx)
        am.cancel(pi)
        val watch = PendingIntent.getBroadcast(
            ctx, 9, Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_WATCH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!p.anyOn) am.cancel(watch)
        else am.setInexactRepeating(AlarmManager.RTC_WAKEUP, now + 3 * 60 * MIN, 3 * 60 * MIN, watch)
        val ev = computeNext(p, now)
        if (ev == null) {
            if (p.anyOn) {
                p.addLog(now, "Course finished")
                clear(p)
                p.courseDays = 0
            }
            p.nextAt = 0L
            return
        }
        p.nextAt = ev.time
        p.nextType = ev.type
        p.nextSleep = ev.sleep
        p.nextIv = ev.iv
        p.nextSc = ev.sc
        val show = PendingIntent.getActivity(
            ctx, 1, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(ev.time, show), pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ev.time, pi)
        }
    }

    /** Called when the alarm goes off. Returns true if a chime should play. */
    fun onFire(ctx: Context): Boolean {
        val p = Prefs(ctx)
        val now = System.currentTimeMillis()
        if (!p.anyOn || p.nextAt == 0L || p.nextAt - now > 60_000L) {
            reschedule(ctx)
            return false
        }
        var alert = false
        var nudge = false
        val anyPending = { p.pendingDueMs > 0 || p.schedPendingMs > 0 }
        when (p.nextType) {
            TYPE_DOSE -> {
                if (p.nextIv) {
                    if (p.pendingDueMs > 0) {
                        // The previous dose was never marked taken.
                        p.addLog(p.pendingDueMs, "Missed · " + intervalName(p))
                        p.missedFlag = true
                        p.missedAtMs = p.pendingDueMs
                    }
                    p.pendingDueMs = now
                    p.currentIsSleep = p.nextSleep
                    p.anchorMs = now
                    if (p.nextSleep) p.lastSleepDoseMs = now
                }
                if (p.nextSc) {
                    if (p.schedPendingMs > 0) {
                        p.addLog(p.schedPendingMs, "Missed · " + schedLabel(p.schedName))
                        p.schedMissed = true
                        p.schedMissedAtMs = p.schedPendingMs
                    }
                    p.schedPendingMs = now
                    p.schedName = schedNameAt(p, p.nextAt)
                    p.lastFireMs = p.nextAt
                }
                p.delayUntilMs = 0L
                // A daily-schedule time during sleep hours is a silent notification, with no nudge.
                p.nudgeAtMs = if (!p.nextIv && inSleepHours(p, now)) 0L else now + NUDGE_MS
                alert = true
            }
            TYPE_DELAY -> {
                p.delayUntilMs = 0L
                if (anyPending()) {
                    p.nudgeAtMs = now + NUDGE_MS
                    alert = true
                }
            }
            else -> {
                p.nudgeAtMs = 0L
                if (anyPending()) {
                    alert = true
                    nudge = true
                }
            }
        }
        reschedule(ctx)
        if (!alert) return false
        val napping = p.napUntilMs > now
        val silent = napping || (p.pendingDueMs == 0L && inSleepHours(p, now))
        Alerts.show(ctx, nudge, silent, napping)
        return !silent
    }

    // ---------- actions ----------

    /** [which]: 0 = everything waiting, 1 = only the interval dose, 2 = only the daily-schedule dose. */
    fun taken(ctx: Context, which: Int = 0) {
        val p = Prefs(ctx)
        val now = System.currentTimeMillis()
        if (which != 2 && p.pendingDueMs > 0) {
            p.anchorMs = now
            p.lastTakenMs = now
            p.pendingDueMs = 0L
            p.missedFlag = false
            p.addLog(now, "Taken · " + intervalName(p))
        }
        if (which != 1 && p.schedPendingMs > 0) {
            p.lastTakenMs = now
            p.schedPendingMs = 0L
            p.schedMissed = false
            p.addLog(now, "Taken · " + schedLabel(p.schedName))
        }
        if (p.pendingDueMs == 0L && p.schedPendingMs == 0L) {
            p.nudgeAtMs = 0L
            p.delayUntilMs = 0L
            Alerts.cancel(ctx)
        }
        reschedule(ctx)
    }

    fun delay(ctx: Context, minutes: Int) {
        val p = Prefs(ctx)
        val now = System.currentTimeMillis()
        p.delayUntilMs = now + minutes * MIN
        p.nudgeAtMs = 0L
        p.addLog(now, "Delayed $minutes min")
        Alerts.cancel(ctx)
        reschedule(ctx)
    }

    private fun beginRun(p: Prefs, now: Long) {
        p.nudgeAtMs = 0L
        p.delayUntilMs = 0L
        p.endMs = if (p.courseDays > 0) window(p, dayStart(now), p.courseDays - 1)[1] else 0L
    }

    /** Starts the interval, or changes its gap if it's already running. The daily schedule is left as it is. */
    fun start(ctx: Context, mode: Int, interval: Int) {
        val p = Prefs(ctx)
        val now = System.currentTimeMillis()
        val anyBefore = p.anyOn
        val ivWasOn = p.mode == Mode.INTERVAL
        val before = if (ivWasOn) intervalName(p) else ""
        p.mode = Mode.INTERVAL
        if (interval > 0) p.intervalMin = interval
        if (ivWasOn && intervalName(p) != before) p.addLog(now, "Switched: " + intervalName(p))
        if (!ivWasOn) {
            p.anchorMs = now
            p.pendingDueMs = 0L
            p.missedFlag = false
            p.lastSleepDoseMs = 0L
            p.addLog(now, "Started: " + intervalName(p))
        }
        if (!anyBefore) beginRun(p, now)
        reschedule(ctx)
    }

    fun startSchedule(ctx: Context) {
        val p = Prefs(ctx)
        val now = System.currentTimeMillis()
        if (!p.schedOn) {
            val anyBefore = p.anyOn
            p.schedOn = true
            p.schedPendingMs = 0L
            p.schedMissed = false
            p.lastFireMs = now
            p.addLog(now, "Started: Daily schedule")
            if (!anyBefore) beginRun(p, now)
        }
        reschedule(ctx)
    }

    private fun afterStop(ctx: Context, p: Prefs) {
        if (!p.anyOn) {
            p.nudgeAtMs = 0L
            p.delayUntilMs = 0L
            p.endMs = 0L
            // A set number of days applies to one run only, so it can't cut a later run short.
            p.courseDays = 0
        }
        if (p.pendingDueMs == 0L && p.schedPendingMs == 0L) Alerts.cancel(ctx)
        reschedule(ctx)
    }

    fun stopInterval(ctx: Context) {
        val p = Prefs(ctx)
        if (p.mode != Mode.INTERVAL) return
        p.addLog(System.currentTimeMillis(), "Stopped: " + intervalName(p))
        p.mode = Mode.NONE
        p.pendingDueMs = 0L
        p.missedFlag = false
        afterStop(ctx, p)
    }

    fun stopSchedule(ctx: Context) {
        val p = Prefs(ctx)
        if (!p.schedOn) return
        p.addLog(System.currentTimeMillis(), "Stopped: Daily schedule")
        p.schedOn = false
        p.schedPendingMs = 0L
        p.schedMissed = false
        afterStop(ctx, p)
    }

    fun stop(ctx: Context) {
        stopInterval(ctx)
        stopSchedule(ctx)
    }

    private fun clear(p: Prefs) {
        p.mode = Mode.NONE
        p.schedOn = false
        p.pendingDueMs = 0L
        p.schedPendingMs = 0L
        p.nudgeAtMs = 0L
        p.delayUntilMs = 0L
        p.missedFlag = false
        p.schedMissed = false
        p.endMs = 0L
    }

    fun setCourse(ctx: Context, days: Int) {
        val p = Prefs(ctx)
        p.courseDays = days
        if (p.anyOn) {
            p.endMs = if (days > 0) window(p, dayStart(System.currentTimeMillis()), days - 1)[1] else 0L
        }
        reschedule(ctx)
    }

    fun wakeEarly(ctx: Context) {
        val p = Prefs(ctx)
        val now = System.currentTimeMillis()
        val s = nextWakeRaw(p, now)
        if (s == 0L) return
        p.earlyOrigStart = s
        p.earlyStart = now
        p.addLog(now, "Up early")
        reschedule(ctx)
    }

    /** Moves tonight's bedtime later. The current reminder stays open as a regular dose. Returns the new bedtime. */
    fun moveBedtime(ctx: Context, minutes: Int): Long {
        val p = Prefs(ctx)
        val now = System.currentTimeMillis()
        val today = dayStart(now)
        for (i in -1..0) {
            val raw = rawWindow(p, today, i)
            val w = window(p, today, i)
            if (now >= w[0] && now <= w[1] + 3 * 60 * MIN) {
                p.bedOrigEnd = raw[1]
                p.bedNewEnd = maxOf(w[1] + minutes * MIN, now + 10 * MIN)
                p.lastSleepDoseMs = 0L
                p.currentIsSleep = false
                p.addLog(now, "Bedtime moved to " + fmt(p.bedNewEnd))
                reschedule(ctx)
                return p.bedNewEnd
            }
        }
        return 0L
    }

    fun startNap(ctx: Context, minutes: Int) {
        Prefs(ctx).napUntilMs = System.currentTimeMillis() + minutes * MIN
    }

    fun extendNap(ctx: Context) {
        val p = Prefs(ctx)
        p.napUntilMs = maxOf(p.napUntilMs, System.currentTimeMillis()) + 30 * MIN
    }

    fun awake(ctx: Context) {
        Prefs(ctx).napUntilMs = 0L
    }
}
