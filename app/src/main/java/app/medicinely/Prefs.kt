package app.medicinely

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object Mode {
    const val NONE = 0
    const val INTERVAL = 1
    const val DAYNIGHT = 2
    const val FOURDAY = 3
    const val SCHEDULE = 4
}

/** Everything Medicinely remembers, stored on the phone. */
class Prefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("medicinely", Context.MODE_PRIVATE)

    private fun gi(k: String, d: Int): Int = p.getInt(k, d)
    private fun si(k: String, v: Int) { p.edit().putInt(k, v).commit() }
    private fun gl(k: String): Long = p.getLong(k, 0L)
    private fun sl(k: String, v: Long) { p.edit().putLong(k, v).commit() }
    private fun gb(k: String): Boolean = p.getBoolean(k, false)
    private fun gf(k: String): Float = p.getFloat(k, 0f)
    private fun sf(k: String, v: Float) { p.edit().putFloat(k, v).commit() }
    private fun sb(k: String, v: Boolean) { p.edit().putBoolean(k, v).commit() }

    var setupDone: Boolean
        get() = gb("setupDone")
        set(v) = sb("setupDone", v)
    var wakeMin: Int
        get() = gi("wakeMin", 600)
        set(v) = si("wakeMin", v)
    var sleepMin: Int
        get() = gi("sleepMin", 1380)
        set(v) = si("sleepMin", v)
    var mode: Int
        get() = gi("mode", Mode.NONE)
        set(v) = si("mode", v)
    var intervalMin: Int
        get() = gi("intervalMin", 60)
        set(v) = si("intervalMin", v)
    var dayMin: Int
        get() = gi("dayMin", 605)
        set(v) = si("dayMin", v)
    var nightMin: Int
        get() = gi("nightMin", 1375)
        set(v) = si("nightMin", v)
    var courseDays: Int
        get() = gi("courseDays", 0)
        set(v) = si("courseDays", v)
    var chime: Int
        get() = gi("chime", 0)
        set(v) = si("chime", v)
    var volume: Int
        get() = gi("volume", 70)
        set(v) = si("volume", v)

    /** The daily schedule runs on its own switch, so it can run alongside the interval. */
    var schedOn: Boolean
        get() = gb("schedOn")
        set(v) = sb("schedOn", v)
    val anyOn: Boolean get() = mode == Mode.INTERVAL || schedOn
    /** A daily-schedule time that has rung and isn't marked taken yet. */
    var schedPendingMs: Long
        get() = gl("schedPendingMs")
        set(v) = sl("schedPendingMs", v)
    var schedMissed: Boolean
        get() = gb("schedMissed")
        set(v) = sb("schedMissed", v)
    var schedMissedAtMs: Long
        get() = gl("schedMissedAtMs")
        set(v) = sl("schedMissedAtMs", v)
    var schedName: String
        get() = p.getString("schedName", "") ?: ""
        set(v) { p.edit().putString("schedName", v).commit() }
    var nextIv: Boolean
        get() = gb("nextIv")
        set(v) = sb("nextIv", v)
    var nextSc: Boolean
        get() = gb("nextSc")
        set(v) = sb("nextSc", v)

    /** Whether repeating reminders add a before-sleep dose. */
    var sleepDoseOn: Boolean
        get() = p.getBoolean("sleepDoseOn", true)
        set(v) { p.edit().putBoolean("sleepDoseOn", v).commit() }
    /** Name of the dose that is ringing now (daily schedule only). */
    var currentName: String
        get() = p.getString("currentName", "") ?: ""
        set(v) { p.edit().putString("currentName", v).commit() }

    /** The daily schedule: minutes after midnight, with an optional name. */
    fun schedule(): MutableList<Pair<Int, String>> {
        val arr = JSONArray(p.getString("schedule", "[]"))
        val out = ArrayList<Pair<Int, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(o.getInt("m") to o.optString("n", ""))
        }
        return out.sortedBy { it.first }.toMutableList()
    }

    fun setSchedule(list: List<Pair<Int, String>>) {
        val arr = JSONArray()
        for ((m, n) in list.sortedBy { it.first }) arr.put(JSONObject().put("m", m).put("n", n))
        p.edit().putString("schedule", arr.toString()).commit()
    }

    /** 0 = day to night, 1 = always light, 2 = always dark */
    var themeMode: Int
        get() = gi("themeMode", 0)
        set(v) = si("themeMode", v)
    /** 0 = 7 pm to 7 am, 1 = sunset to sunrise */
    var nightSource: Int
        get() = gi("nightSource", 0)
        set(v) = si("nightSource", v)
    var hasLoc: Boolean
        get() = gb("hasLoc")
        set(v) = sb("hasLoc", v)
    var lat: Float
        get() = gf("lat")
        set(v) = sf("lat", v)
    var lon: Float
        get() = gf("lon")
        set(v) = sf("lon", v)

    /** Tonight's bedtime, moved from the before-sleep reminder. */
    var bedOrigEnd: Long
        get() = gl("bedOrigEnd")
        set(v) = sl("bedOrigEnd", v)
    var bedNewEnd: Long
        get() = gl("bedNewEnd")
        set(v) = sl("bedNewEnd", v)
    /** Today's wake-up, moved earlier with "I'm up". */
    var earlyOrigStart: Long
        get() = gl("earlyOrigStart")
        set(v) = sl("earlyOrigStart", v)
    var earlyStart: Long
        get() = gl("earlyStart")
        set(v) = sl("earlyStart", v)

    /** The clock for the next dose counts from here. */
    var anchorMs: Long
        get() = gl("anchorMs")
        set(v) = sl("anchorMs", v)
    var lastTakenMs: Long
        get() = gl("lastTakenMs")
        set(v) = sl("lastTakenMs", v)
    var endMs: Long
        get() = gl("endMs")
        set(v) = sl("endMs", v)
    var napUntilMs: Long
        get() = gl("napUntilMs")
        set(v) = sl("napUntilMs", v)
    var delayUntilMs: Long
        get() = gl("delayUntilMs")
        set(v) = sl("delayUntilMs", v)
    /** A dose that chimed and hasn't been marked taken yet. */
    var pendingDueMs: Long
        get() = gl("pendingDueMs")
        set(v) = sl("pendingDueMs", v)
    var nudgeAtMs: Long
        get() = gl("nudgeAtMs")
        set(v) = sl("nudgeAtMs", v)
    var missedFlag: Boolean
        get() = gb("missedFlag")
        set(v) = sb("missedFlag", v)
    var missedAtMs: Long
        get() = gl("missedAtMs")
        set(v) = sl("missedAtMs", v)
    var currentIsSleep: Boolean
        get() = gb("currentIsSleep")
        set(v) = sb("currentIsSleep", v)
    var lastSleepDoseMs: Long
        get() = gl("lastSleepDoseMs")
        set(v) = sl("lastSleepDoseMs", v)
    var lastFireMs: Long
        get() = gl("lastFireMs")
        set(v) = sl("lastFireMs", v)

    /** The one alarm currently set with the phone. */
    var nextAt: Long
        get() = gl("nextAt")
        set(v) = sl("nextAt", v)
    var nextType: Int
        get() = gi("nextType", 0)
        set(v) = si("nextType", v)
    var nextSleep: Boolean
        get() = gb("nextSleep")
        set(v) = sb("nextSleep", v)

    fun addLog(t: Long, status: String) {
        val arr = JSONArray(p.getString("log", "[]"))
        arr.put(JSONObject().put("t", t).put("s", status))
        val trimmed = JSONArray()
        val start = maxOf(0, arr.length() - 600)
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        p.edit().putString("log", trimmed.toString()).commit()
    }

    fun allLog(): List<Pair<Long, String>> = logSince(0L)

    fun logSince(from: Long): List<Pair<Long, String>> {
        val arr = JSONArray(p.getString("log", "[]"))
        val out = ArrayList<Pair<Long, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val t = o.getLong("t")
            if (t >= from) out.add(t to o.getString("s"))
        }
        return out.sortedBy { it.first }
    }
}
