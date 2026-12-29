package app.medicinely

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.roundToInt

/** One time in the daily schedule. */
class Dot(var m: Int, var name: String)

object Sched {
    /** The day scale runs from 4:00 am to 3:59 am, so waking hours sit near the middle. */
    const val DAY_START = 4 * 60
    const val SNAP = 15
    const val DAY_BAND = 0xFFF3E2CF.toInt()
    const val DAY_LINE = 0xFFE6CDB2.toInt()
    const val DAY_TEXT = 0xFF3A2A1E.toInt()
    const val DAY_MUTED = 0xFF7A6553.toInt()
    const val STRIP_DAY = 0xFFF3D3B0.toInt()
    const val NIGHT_DOT = 0xFFE3C4DD.toInt()

    fun nightBand(dark: Boolean): Int = if (dark) 0xFF1E1724.toInt() else 0xFF2B2230.toInt()

    /** Minutes after 4:00 am. */
    fun pos(m: Int): Int = (m - DAY_START + 1440) % 1440
    fun fromPos(p: Int): Int = (p + DAY_START) % 1440

    fun isNight(m: Int, wake: Int, sleep: Int): Boolean =
        if (sleep > wake) m < wake || m >= sleep else m >= sleep && m < wake

    /** Day and night stretches along the 4 am to 4 am scale: (startPos, endPos, night). */
    fun segments(wake: Int, sleep: Int): List<Triple<Int, Int, Boolean>> {
        val out = ArrayList<Triple<Int, Int, Boolean>>()
        var start = 0
        var night = isNight(fromPos(0), wake, sleep)
        var p = 5
        while (p <= 1440) {
            val n = if (p == 1440) !night else isNight(fromPos(p), wake, sleep)
            if (n != night) {
                out.add(Triple(start, p, night))
                start = p
                night = n
            }
            p += 5
        }
        return out
    }

    /** Keeps two times from landing on the same minute. */
    fun settle(dots: List<Dot>, d: Dot, step: Int = SNAP) {
        var guard = 0
        while (dots.any { it !== d && it.m == d.m } && guard < 200) {
            d.m = (d.m + step) % 1440
            guard++
        }
    }

    fun hourLabel(h: Int): String = when {
        h == 0 -> "12 am"
        h == 12 -> "12 pm"
        h < 12 -> "$h am"
        else -> "${h - 12} pm"
    }

    /** Name ideas that fit the time of day. The first is shown as the hint. */
    fun suggestions(m: Int, wake: Int, sleep: Int): List<String> {
        val sinceWake = (m - wake + 1440) % 1440
        val toSleep = (sleep - m + 1440) % 1440
        return when {
            isNight(m, wake, sleep) -> listOf("Overnight", "If awake", "Early morning", "With water")
            toSleep in 1..120 -> listOf("Before bed", "At bedtime", "After dinner", "With water")
            sinceWake < 90 -> listOf("On waking", "Empty stomach", "Before breakfast", "With breakfast")
            m in 4 * 60 until 12 * 60 -> listOf("With breakfast", "After breakfast", "Mid-morning", "With water")
            m in 12 * 60 until 16 * 60 -> listOf("Before lunch", "With lunch", "After lunch", "With water")
            m in 16 * 60 until 19 * 60 -> listOf("Afternoon", "With tea", "Before dinner", "With water")
            m in 19 * 60 until 22 * 60 -> listOf("Before dinner", "With dinner", "After dinner", "With water")
            else -> listOf("Late evening", "After dinner", "Before bed", "With water")
        }
    }
}

/** The day as a bar from 4 am to 4 am: sleep dark with a moon, waking hours apricot with a sun, a dot per time. */
class DayStripView(
    ctx: Context, private val wake: Int, private val sleep: Int,
    private val mins: List<Int>, private val dark: Boolean
) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val sun = ctx.getDrawable(R.drawable.ic_sun)?.mutate()
    private val moon = ctx.getDrawable(R.drawable.ic_moon)?.mutate()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        fun x(p: Int) = p / 1440f * w
        clip.reset()
        clip.addRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        paint.style = Paint.Style.FILL
        val segs = Sched.segments(wake, sleep)
        for ((a, b, night) in segs) {
            paint.color = if (night) Sched.nightBand(dark) else Sched.STRIP_DAY
            canvas.drawRect(x(a), 0f, x(b), h, paint)
        }
        // A tick every 4 hours shows this is a line through the day.
        for (k in 1..5) {
            val px = x(k * 240)
            val night = Sched.isNight(Sched.fromPos(k * 240), wake, sleep)
            paint.color = if (night) 0x55FFFFFF else 0x553A2A1E
            canvas.drawRect(px - context.dpf(1) / 2, h * 0.22f, px + context.dpf(1) / 2, h * 0.78f, paint)
        }
        canvas.restore()

        val icon = (h * 0.6f).roundToInt()
        for ((a, b, night) in segs) {
            if (x(b) - x(a) < icon * 2.2f) continue
            val d = (if (night) moon else sun) ?: continue
            d.setTint(if (night) 0xFFC7B6C4.toInt() else 0xFF8A5A2B.toInt())
            val cx = ((x(a) + x(b)) / 2).roundToInt()
            val top = ((h - icon) / 2).roundToInt()
            d.setBounds(cx - icon / 2, top, cx + icon / 2, top + icon)
            d.draw(canvas)
        }

        val rad = h * 0.26f
        for (m in mins) {
            val px = x(Sched.pos(m)).coerceIn(rad + 2, w - rad - 2)
            val night = Sched.isNight(m, wake, sleep)
            paint.style = Paint.Style.FILL
            paint.color = if (night) Sched.NIGHT_DOT else Pals.DAY.ink
            canvas.drawCircle(px, h / 2, rad, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = h * 0.08f
            paint.color = if (night) Sched.nightBand(dark) else Pals.DAY.bg
            canvas.drawCircle(px, h / 2, rad, paint)
        }
    }
}

/** The full day scale, 4 am to 4 am, sized to fit the screen: tap to add, drag a dot to move it, tap a dot to edit it. */
class DayScaleView(
    ctx: Context,
    private val wake: Int,
    private val sleep: Int,
    private val dots: MutableList<Dot>,
    private val pal: Pal,
    private val onChange: () -> Unit,
    private val onEdit: (Dot) -> Unit
) : View(ctx) {
    private var rowH = ctx.dpf(30)
    private val labelW = ctx.dpf(48)
    private val gapX = ctx.dpf(10)
    private val pad = ctx.dpf(10)
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = ctx.dpf(12); typeface = Fonts.regular; textAlign = Paint.Align.RIGHT }
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = ctx.dpf(12); typeface = Fonts.regular; textAlign = Paint.Align.RIGHT }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.bold }
    private val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.regular }
    private val clip = Path()

    private var dragging: Dot? = null
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var tapCancelled = false

    init {
        contentDescription = "Day scale from 4 am to 3:59 am. Tap to add a reminder."
    }

    private fun yFor(m: Int) = pad + Sched.pos(m) / 60f * rowH
    private fun snapAt(y: Float): Int {
        val p = ((y - pad) / rowH * 60f / Sched.SNAP).roundToInt() * Sched.SNAP
        return Sched.fromPos(p.coerceIn(0, 1440 - Sched.SNAP))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec)
                else (pad * 2 + 24 * context.dpf(16)).roundToInt()
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        rowH = ((h - pad * 2) / 24f).coerceAtLeast(context.dpf(12))
    }

    override fun onDraw(canvas: Canvas) {
        val bx0 = labelW + gapX
        val bx1 = width.toFloat()
        val top = pad
        val bot = pad + 24 * rowH
        val nightBand = Sched.nightBand(pal.dark)
        fun yPos(p: Int) = pad + p / 60f * rowH

        clip.reset()
        clip.addRoundRect(RectF(bx0, top, bx1, bot), context.dpf(16), context.dpf(16), Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        fill.style = Paint.Style.FILL
        for ((a, b, night) in Sched.segments(wake, sleep)) {
            fill.color = if (night) nightBand else Sched.DAY_BAND
            canvas.drawRect(bx0, yPos(a), bx1, yPos(b), fill)
        }
        for (k in 1..23) {
            val night = Sched.isNight(Sched.fromPos(k * 60), wake, sleep)
            val strong = k % 4 == 0
            fill.color = when {
                night && strong -> 0xFF6A5A73.toInt()
                night -> 0xFF4C3F53.toInt()
                strong -> 0xFFD6B48F.toInt()
                else -> Sched.DAY_LINE
            }
            val th = context.dpf(if (strong) 2 else 1)
            canvas.drawRect(bx0, yPos(k * 60) - th / 2, bx1, yPos(k * 60) + th / 2, fill)
        }
        val mx = bx1 - context.dpf(12)
        markPaint.color = Sched.DAY_MUTED
        canvas.drawText("Wake " + Engine.fmtMin(wake), mx, yFor(wake) + markPaint.textSize + context.dpf(3), markPaint)
        markPaint.color = 0xFFC7B6C4.toInt()
        canvas.drawText("Sleep " + Engine.fmtMin(sleep), mx, yFor(sleep) + markPaint.textSize + context.dpf(3), markPaint)
        canvas.restore()

        labelPaint.color = pal.muted
        val every = if (rowH < context.dpf(22)) 2 else 1
        for (k in 0..23) {
            if (k % every != 0) continue
            val y = if (k == 0) top + labelPaint.textSize * 0.85f else yPos(k * 60) + labelPaint.textSize * 0.35f
            canvas.drawText(Sched.hourLabel((4 + k) % 24), labelW, y, labelPaint)
        }

        val dotR = minOf(context.dpf(12), rowH * 0.55f)
        val chipH = minOf(context.dpf(28), rowH * 1.25f).coerceAtLeast(context.dpf(20))
        timePaint.textSize = minOf(context.dpf(14), chipH * 0.52f)
        namePaint.textSize = timePaint.textSize
        val cx = bx0 + dotR + context.dpf(12)
        for (d in dots.sortedBy { Sched.pos(it.m) }) {
            val y = yFor(d.m)
            val night = Sched.isNight(d.m, wake, sleep)
            val time = Engine.fmtMin(d.m)
            val name = if (night) "Silent" else d.name
            val tw = timePaint.measureText(time)
            val nw = if (name.isEmpty()) 0f else context.dpf(8) + namePaint.measureText(name)
            val chipX = cx + dotR + context.dpf(8)
            val chipW = minOf(context.dpf(22) + tw + nw, bx1 - context.dpf(8) - chipX)
            val chip = RectF(chipX, y - chipH / 2, chipX + chipW, y + chipH / 2)
            fill.color = if (night) 0xFF3A2F40.toInt() else Pals.DAY.bg
            canvas.drawRoundRect(chip, chipH * 0.38f, chipH * 0.38f, fill)
            stroke.strokeWidth = context.dpf(1)
            stroke.color = if (night) 0xFF4C3F53.toInt() else Sched.DAY_LINE
            canvas.drawRoundRect(chip, chipH * 0.38f, chipH * 0.38f, stroke)
            val base = y + timePaint.textSize * 0.36f
            canvas.save()
            canvas.clipRect(chip)
            timePaint.color = if (night) 0xFFF3E9F1.toInt() else Sched.DAY_TEXT
            canvas.drawText(time, chipX + context.dpf(11), base, timePaint)
            if (name.isNotEmpty()) {
                namePaint.color = if (night) 0xFFC7B6C4.toInt() else Sched.DAY_MUTED
                canvas.drawText(name, chipX + context.dpf(19) + tw, base, namePaint)
            }
            canvas.restore()

            fill.color = if (night) nightBand else Pals.DAY.acc
            canvas.drawCircle(cx, y, dotR, fill)
            stroke.strokeWidth = context.dpf(3)
            stroke.color = if (night) Pals.NIGHT.acc else Pals.DAY.ink
            canvas.drawCircle(cx, y, dotR - context.dpf(1) * 1.5f, stroke)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                moved = false
                tapCancelled = false
                val near = dots.minByOrNull { abs(yFor(it.m) - e.y) }
                val reach = maxOf(rowH * 0.6f, context.dpf(14))
                dragging = if (near != null && abs(yFor(near.m) - e.y) < reach && e.x > labelW) near else null
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val d = dragging
                if (d != null) {
                    if (!moved && abs(e.y - downY) > slop) moved = true
                    if (moved) {
                        d.m = snapAt(e.y)
                        invalidate()
                    }
                } else if (abs(e.y - downY) > slop || abs(e.x - downX) > slop) {
                    tapCancelled = true
                }
            }
            MotionEvent.ACTION_UP -> {
                val d = dragging
                dragging = null
                if (d != null) {
                    if (!moved) onEdit(d) else {
                        Sched.settle(dots, d)
                        onChange()
                    }
                } else if (!tapCancelled && e.x > labelW) {
                    val m = snapAt(e.y)
                    val nd = Dot(m, "")
                    dots.add(nd)
                    Sched.settle(dots, nd)
                    onChange()
                }
                invalidate()
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = null
                invalidate()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
