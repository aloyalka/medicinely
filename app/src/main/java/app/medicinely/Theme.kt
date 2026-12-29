package app.medicinely

import android.content.Context
import java.util.Calendar
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/** One colour set. */
class Pal(
    val bg: Int, val text: Int, val muted: Int, val tile: Int, val line: Int,
    val acc: Int, val ink: Int, val red: Int, val warnBg: Int, val warnText: Int, val dark: Boolean,
    /** Slightly deeper tile for the Custom interval button. */
    val custom: Int
)

object Pals {
    /** Apricot, for daytime. */
    val DAY = Pal(
        bg = 0xFFFBF5EE.toInt(), text = 0xFF3A2A1E.toInt(), muted = 0xFF7A6553.toInt(),
        tile = 0xFFF3E2CF.toInt(), line = 0xFFE6CDB2.toInt(), acc = 0xFFE9A66B.toInt(),
        ink = 0xFF5C300E.toInt(), red = 0xFFA1302A.toInt(),
        warnBg = 0xFFF8DCCB.toInt(), warnText = 0xFF8A2A12.toInt(), dark = false,
        custom = 0xFFE8CBAB.toInt()
    )
    /** Mauve, after dark. */
    val NIGHT = Pal(
        bg = 0xFF2B2230.toInt(), text = 0xFFF3E9F1.toInt(), muted = 0xFFC7B6C4.toInt(),
        tile = 0xFF3A2F40.toInt(), line = 0xFF4C3F53.toInt(), acc = 0xFFB48AAE.toInt(),
        ink = 0xFF2B2230.toInt(), red = 0xFFF0A8A0.toInt(),
        warnBg = 0xFF4A2E35.toInt(), warnText = 0xFFF6C3B8.toInt(), dark = true,
        custom = 0xFF4C3F53.toInt()
    )
    /** Deep plum, only for the before-sleep reminder. */
    val SLEEP = Pal(
        bg = 0xFF1E1724.toInt(), text = 0xFFF3E9F1.toInt(), muted = 0xFFC7B6C4.toInt(),
        tile = 0xFF3A2F40.toInt(), line = 0xFF4C3F53.toInt(), acc = 0xFFE3C4DD.toInt(),
        ink = 0xFF1E1724.toInt(), red = 0xFFF0A8A0.toInt(),
        warnBg = 0xFF4A2E35.toInt(), warnText = 0xFFF6C3B8.toInt(), dark = true,
        custom = 0xFF4C3F53.toInt()
    )
}

/** The palette in use right now. */
object T {
    var c: Pal = Pals.DAY
    fun use(ctx: Context) { c = if (Theme.isNight(ctx)) Pals.NIGHT else Pals.DAY }
}

object Theme {
    fun isNight(ctx: Context): Boolean {
        val p = Prefs(ctx)
        return when (p.themeMode) {
            1 -> false
            2 -> true
            else -> p.napUntilMs > System.currentTimeMillis() || nightNow(p, System.currentTimeMillis())
        }
    }

    fun nightNow(p: Prefs, now: Long): Boolean {
        val s = sunTimes(p, now)
        if (s != null) return now < s[0] || now >= s[1]
        val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        return h >= 19 || h < 7
    }

    /** Sunrise and sunset today, if the sunset option is on and a location is saved. */
    fun sunTimes(p: Prefs, now: Long): LongArray? =
        if (p.nightSource == 1 && p.hasLoc) Sun.times(p.lat.toDouble(), p.lon.toDouble(), now) else null
}

/** Sunrise and sunset worked out on the phone, from latitude and longitude only. */
object Sun {
    fun times(lat: Double, lon: Double, t: Long): LongArray? {
        val noon = Engine.at(Engine.dayStart(t), 12 * 60)
        val jd = noon / 86_400_000.0 + 2440587.5
        val n = Math.round(jd - 2451545.0 + 0.0008).toDouble()
        val js = n - lon / 360.0
        val m = ((357.5291 + 0.98560028 * js) % 360.0 + 360.0) % 360.0
        val mr = Math.toRadians(m)
        val c = 1.9148 * sin(mr) + 0.02 * sin(2 * mr) + 0.0003 * sin(3 * mr)
        val lam = Math.toRadians((m + c + 180.0 + 102.9372) % 360.0)
        val jt = 2451545.0 + js + 0.0053 * sin(mr) - 0.0069 * sin(2 * lam)
        val dec = asin(sin(lam) * sin(Math.toRadians(23.4397)))
        val phi = Math.toRadians(lat)
        val cosw = (sin(Math.toRadians(-0.833)) - sin(phi) * sin(dec)) / (cos(phi) * cos(dec))
        if (cosw < -1.0 || cosw > 1.0) return null
        val w = Math.toDegrees(acos(cosw))
        fun ms(j: Double) = ((j - 2440587.5) * 86_400_000.0).toLong()
        return longArrayOf(ms(jt - w / 360.0), ms(jt + w / 360.0))
    }
}
