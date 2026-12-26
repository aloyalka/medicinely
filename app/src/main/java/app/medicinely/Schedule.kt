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
    const val DAY_BAND = 0xFFF3E2CF.toInt()
    const val DAY_LINE = 0xFFE6CDB2.toInt()
    const val DAY_TEXT = 0xFF3A2A1E.toInt()
    const val DAY_MUTED = 0xFF7A6553.toInt()
    const val STRIP_DAY = 0xFFF3D3B0.toInt()

    fun nightBand(dark: Boolean): Int = if (dark) 0xFF1E1724.toInt() else 0xFF2B2230.toInt()

    fun isNight(m: Int, wake: Int, sleep: Int): Boolean =
        if (sleep > wake) m < wake || m >= sleep else m >= sleep && m < wake

    fun nightRanges(wake: Int, sleep: Int): List<IntArray> =
        if (sleep > wake) listOf(intArrayOf(0, wake), intArrayOf(sleep, 1440)) else listOf(intArrayOf(sleep, wake))

    /** Keeps two times from landing on the same minute. */
    fun settle(dots: List<Dot>, d: Dot) {
        var guard = 0
        while (dots.any { it !== d && it.m == d.m } && guard < 300) {
            d.m = if (d.m + 5 <= 1435) d.m + 5 else 0
            guard++
        }
    }

    fun hourLabel(h: Int): String = when {
        h == 0 -> "12 am"
        h == 12 -> "12 pm"
        h < 12 -> "$h am"
        else -> "${h - 12} pm"
    }
}

/** A small bar of the day: sleep hours dark, waking hours apricot, with a dot for each time. */
class DayStripView(
    ctx: Context, private val wake: Int, private val sleep: Int,
    private val mins: List<Int>, private val dark: Boolean
) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        clip.reset()
        clip.addRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        paint.style = Paint.Style.FILL
        paint.color = Sched.STRIP_DAY
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.color = Sched.nightBand(dark)
        for (r in Sched.nightRanges(wake, sleep)) canvas.drawRect(r[0] / 1440f * w, 0f, r[1] / 1440f * w, h, paint)
        canvas.restore()
        val rad = h * 0.3f
        for (m in mins) {
            val x = (m / 1440f * w).coerceIn(rad + 2, w - rad - 2)
            paint.style = Paint.Style.FILL
            paint.color = Pals.DAY.ink
            canvas.drawCircle(x, h / 2, rad, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = h * 0.09f
            paint.color = Pals.DAY.bg
            canvas.drawCircle(x, h / 2, rad, paint)
        }
    }
}

/** The full day scale: tap to add a time, drag a dot to move it, tap a dot to edit it. */
class DayScaleView(
    ctx: Context,
    private val wake: Int,
    private val sleep: Int,
    private val dots: MutableList<Dot>,
    private val pal: Pal,
    private val onChange: () -> Unit,
    private val onEdit: (Dot) -> Unit
) : View(ctx) {
    private val rowH = ctx.dpf(36)
    private val labelW = ctx.dpf(52)
    private val gapX = ctx.dpf(10)
    private val pad = ctx.dpf(12)
    private val dotR = ctx.dpf(13)
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = ctx.dpf(13); typeface = Fonts.regular; textAlign = Paint.Align.RIGHT }
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = ctx.dpf(13); typeface = Fonts.regular; textAlign = Paint.Align.RIGHT }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = ctx.dpf(15); typeface = Fonts.bold }
    private val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = ctx.dpf(15); typeface = Fonts.regular }
    private val clip = Path()

    private var dragging: Dot? = null
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var tapCancelled = false

    init {
        contentDescription = "Day scale from 12 am to 11:59 pm. Tap to add a reminder."
    }

    private fun yFor(m: Int) = pad + m / 60f * rowH
    private fun minFor(y: Float) = (y - pad) / rowH * 60f
    private fun snap(v: Float): Int = ((v / 5f).roundToInt() * 5).coerceIn(0, 1435)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (pad * 2 + 24 * rowH).roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        val bx0 = labelW + gapX
        val bx1 = width.toFloat()
        val top = pad
        val bot = pad + 24 * rowH
        val nightBand = Sched.nightBand(pal.dark)

        clip.reset()
        clip.addRoundRect(RectF(bx0, top, bx1, bot), context.dpf(18), context.dpf(18), Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        fill.style = Paint.Style.FILL
        fill.color = Sched.DAY_BAND
        canvas.drawRect(bx0, top, bx1, bot, fill)
        fill.color = nightBand
        for (r in Sched.nightRanges(wake, sleep)) canvas.drawRect(bx0, yFor(r[0]), bx1, yFor(r[1]), fill)
        for (h in 1..23) {
            fill.color = if (Sched.isNight(h * 60, wake, sleep)) 0xFF4C3F53.toInt() else Sched.DAY_LINE
            canvas.drawRect(bx0, yFor(h * 60), bx1, yFor(h * 60) + context.dpf(1), fill)
        }
        val mx = bx1 - context.dpf(12)
        markPaint.color = Sched.DAY_MUTED
        canvas.drawText("Wake " + Engine.fmtMin(wake), mx, yFor(wake) + context.dpf(20), markPaint)
        markPaint.color = 0xFFC7B6C4.toInt()
        canvas.drawText("Sleep " + Engine.fmtMin(sleep), mx, yFor(sleep) + context.dpf(20), markPaint)
        canvas.restore()

        labelPaint.color = pal.muted
        for (h in 0..23) {
            val y = if (h == 0) top + labelPaint.textSize * 0.85f else yFor(h * 60) + labelPaint.textSize * 0.35f
            canvas.drawText(Sched.hourLabel(h), labelW, y, labelPaint)
        }

        val cx = bx0 + context.dpf(26)
        for (d in dots.sortedBy { it.m }) {
            val y = yFor(d.m)
            val night = Sched.isNight(d.m, wake, sleep)
            val time = Engine.fmtMin(d.m)
            val name = if (night) "Silent" else d.name
            val tw = timePaint.measureText(time)
            val nw = if (name.isEmpty()) 0f else context.dpf(8) + namePaint.measureText(name)
            val chipX = cx + dotR + context.dpf(10)
            val chipW = minOf(context.dpf(24) + tw + nw, bx1 - context.dpf(8) - chipX)
            val chip = RectF(chipX, y - context.dpf(16), chipX + chipW, y + context.dpf(16))
            fill.color = if (night) 0xFF3A2F40.toInt() else Pals.DAY.bg
            canvas.drawRoundRect(chip, context.dpf(11), context.dpf(11), fill)
            stroke.strokeWidth = context.dpf(1)
            stroke.color = if (night) 0xFF4C3F53.toInt() else Sched.DAY_LINE
            canvas.drawRoundRect(chip, context.dpf(11), context.dpf(11), stroke)
            val base = y + timePaint.textSize * 0.35f
            canvas.save()
            canvas.clipRect(chip)
            timePaint.color = if (night) 0xFFF3E9F1.toInt() else Sched.DAY_TEXT
            canvas.drawText(time, chipX + context.dpf(12), base, timePaint)
            if (name.isNotEmpty()) {
                namePaint.color = if (night) 0xFFC7B6C4.toInt() else Sched.DAY_MUTED
                canvas.drawText(name, chipX + context.dpf(20) + tw, base, namePaint)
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
                dragging = if (near != null && abs(yFor(near.m) - e.y) < context.dpf(20) && e.x > labelW) near else null
                if (dragging != null) parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val d = dragging
                if (d != null) {
                    if (!moved && abs(e.y - downY) > slop) moved = true
                    if (moved) {
                        d.m = snap(minFor(e.y))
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
                    val m = snap(minFor(e.y))
                    val near = dots.firstOrNull { abs(it.m - m) < 10 }
                    if (near != null) onEdit(near) else {
                        val nd = Dot(m, "")
                        dots.add(nd)
                        Sched.settle(dots, nd)
                        onChange()
                    }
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
