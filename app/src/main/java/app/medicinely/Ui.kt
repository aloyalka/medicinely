package app.medicinely

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView

/** The Outfit font, bundled with the app. */
object Fonts {
    var regular: Typeface = Typeface.DEFAULT
    var bold: Typeface = Typeface.DEFAULT_BOLD
    private var loaded = false

    fun init(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            regular = Typeface.Builder(ctx.assets, "fonts/Outfit.ttf").setFontVariationSettings("'wght' 400").build()
            bold = Typeface.Builder(ctx.assets, "fonts/Outfit.ttf").setFontVariationSettings("'wght' 700").build()
        } catch (e: Exception) {
            regular = Typeface.DEFAULT
            bold = Typeface.DEFAULT_BOLD
        }
    }
}

/** Draws the Medicinely shapes: a smooth squircle for buttons and cards, the four-lobed blob for Taken. */
class ShapeBg(
    private val kind: Int,
    private val fill: Int,
    private val stroke: Int = 0,
    private val strokeW: Float = 0f,
    private val maxCorner: Float = Float.MAX_VALUE
) : Drawable() {
    companion object {
        const val SQUIRCLE = 0
        const val BLOB = 1
        private val BLOB_PTS = floatArrayOf(
            118f, 18f, 128f, 2f, 152f, 2f,
            180f, 2f, 198f, 20f, 198f, 48f,
            198f, 72f, 182f, 82f, 182f, 100f,
            182f, 118f, 198f, 128f, 198f, 152f,
            198f, 180f, 180f, 198f, 152f, 198f,
            128f, 198f, 118f, 182f, 100f, 182f,
            82f, 182f, 72f, 198f, 48f, 198f,
            20f, 198f, 2f, 180f, 2f, 152f,
            2f, 128f, 18f, 118f, 18f, 100f,
            18f, 82f, 2f, 72f, 2f, 48f,
            2f, 20f, 20f, 2f, 48f, 2f,
            72f, 2f, 82f, 18f, 100f, 18f
        )
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onBoundsChange(b: Rect) {
        path.reset()
        val inset = strokeW / 2f
        val x0 = b.left + inset
        val y0 = b.top + inset
        val x1 = b.right - inset
        val y1 = b.bottom - inset
        if (kind == BLOB) {
            val sx = (x1 - x0) / 200f
            val sy = (y1 - y0) / 200f
            path.moveTo(x0 + 100f * sx, y0 + 18f * sy)
            var i = 0
            while (i < BLOB_PTS.size) {
                path.cubicTo(
                    x0 + BLOB_PTS[i] * sx, y0 + BLOB_PTS[i + 1] * sy,
                    x0 + BLOB_PTS[i + 2] * sx, y0 + BLOB_PTS[i + 3] * sy,
                    x0 + BLOB_PTS[i + 4] * sx, y0 + BLOB_PTS[i + 5] * sy
                )
                i += 6
            }
            path.close()
        } else {
            val k = minOf(minOf(x1 - x0, y1 - y0) * 0.47f, maxCorner)
            val a = 0.267f * k
            path.moveTo(x0 + k, y0)
            path.lineTo(x1 - k, y0)
            path.cubicTo(x1 - a, y0, x1, y0 + a, x1, y0 + k)
            path.lineTo(x1, y1 - k)
            path.cubicTo(x1, y1 - a, x1 - a, y1, x1 - k, y1)
            path.lineTo(x0 + k, y1)
            path.cubicTo(x0 + a, y1, x0, y1 - a, x0, y1 - k)
            path.lineTo(x0, y0 + k)
            path.cubicTo(x0, y0 + a, x0 + a, y0, x0 + k, y0)
            path.close()
        }
    }

    override fun draw(canvas: Canvas) {
        if (Color.alpha(fill) > 0) {
            paint.style = Paint.Style.FILL
            paint.color = fill
            canvas.drawPath(path, paint)
        }
        if (stroke != 0 && strokeW > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = strokeW
            paint.color = stroke
            canvas.drawPath(path, paint)
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Int): Float = v * resources.displayMetrics.density

internal fun Context.ripple(kind: Int, dark: Boolean, maxCorner: Float): Drawable =
    RippleDrawable(
        ColorStateList.valueOf(if (dark) 0x33FFFFFF else 0x22000000),
        null,
        ShapeBg(kind, Color.BLACK, maxCorner = maxCorner)
    )

fun Context.label(s: String, sp: Float, color: Int, bold: Boolean = false): TextView =
    TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        typeface = if (bold) Fonts.bold else Fonts.regular
        setLineSpacing(0f, 1.12f)
    }

/** A squircle button. [stroke] draws an outline instead of a fill when fill is transparent. */
fun Context.btn(
    s: String, fill: Int, fg: Int, sp: Float = 19f, bold: Boolean = false,
    stroke: Int = 0, dark: Boolean = T.c.dark, onClick: () -> Unit
): Button =
    Button(this).apply {
        text = s
        isAllCaps = false
        textSize = sp
        setTextColor(fg)
        typeface = if (bold) Fonts.bold else Fonts.regular
        val corner = dpf(26)
        background = ShapeBg(ShapeBg.SQUIRCLE, fill, stroke, if (stroke != 0) dpf(2) else 0f, corner)
        foreground = ripple(ShapeBg.SQUIRCLE, dark, corner)
        stateListAnimator = null
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        includeFontPadding = false
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(14), 0, dp(14), 0)
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

/** A squircle button with an icon before its label, both centred together. */
fun Context.iconTile(
    res: Int, s: String, fill: Int, fg: Int, sp: Float = 18f, bold: Boolean = true,
    dark: Boolean = T.c.dark, onClick: () -> Unit
): LinearLayout = row().apply {
    gravity = Gravity.CENTER
    val corner = dpf(26)
    background = ShapeBg(ShapeBg.SQUIRCLE, fill, maxCorner = corner)
    foreground = ripple(ShapeBg.SQUIRCLE, dark, corner)
    isClickable = true
    isFocusable = true
    setPadding(dp(16), 0, dp(16), 0)
    setOnClickListener { onClick() }
    addView(android.widget.ImageView(context).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(fg)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams(dp(22), dp(22)))
    addView(label(s, sp, fg, bold).apply {
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        includeFontPadding = false
    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(10) })
}

/** The four-lobed Taken button. */
fun Context.blobButton(s: String, fill: Int, fg: Int, dark: Boolean, onClick: () -> Unit): Button =
    Button(this).apply {
        text = s
        isAllCaps = false
        textSize = 32f
        setTextColor(fg)
        typeface = Fonts.bold
        background = ShapeBg(ShapeBg.BLOB, fill)
        foreground = ripple(ShapeBg.BLOB, dark, Float.MAX_VALUE)
        stateListAnimator = null
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

fun Context.iconBtn(res: Int, desc: String, fill: Int, tint: Int, dark: Boolean, onClick: () -> Unit): ImageButton =
    ImageButton(this).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(tint)
        contentDescription = desc
        val corner = dpf(20)
        background = ShapeBg(ShapeBg.SQUIRCLE, fill, maxCorner = corner)
        foreground = ripple(ShapeBg.SQUIRCLE, dark, corner)
        setOnClickListener { onClick() }
    }

/** Adds a child: in a column it fills the width with [gapDp] above; in a row it shares the width (weight) with [gapDp] before. */
fun LinearLayout.add(v: View, gapDp: Int = 0, heightDp: Int = 0, weight: Float = 1f): View {
    val h = if (heightDp > 0) context.dp(heightDp) else LinearLayout.LayoutParams.WRAP_CONTENT
    val lp: LinearLayout.LayoutParams
    if (orientation == LinearLayout.VERTICAL) {
        lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, h)
        lp.topMargin = context.dp(gapDp)
    } else {
        lp = if (weight > 0f) LinearLayout.LayoutParams(0, h, weight)
             else LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, h)
        lp.marginStart = context.dp(gapDp)
    }
    addView(v, lp)
    return v
}

fun Context.column(padDp: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
}

fun Context.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.card(fill: Int, padDp: Int = 20, stroke: Int = 0): LinearLayout =
    column(padDp).apply {
        background = ShapeBg(ShapeBg.SQUIRCLE, fill, stroke, if (stroke != 0) dpf(2) else 0f, dpf(30))
    }

/** A grid of buttons, [cols] per row. */
fun Context.grid(items: List<View>, cols: Int, heightDp: Int, gapDp: Int = 10): LinearLayout {
    val g = column(0)
    var r: LinearLayout? = null
    items.forEachIndexed { i, v ->
        if (i % cols == 0) {
            r = row()
            g.add(r!!, if (i == 0) 0 else gapDp)
        }
        r!!.add(v, if (i % cols == 0) 0 else gapDp, heightDp)
    }
    val rem = items.size % cols
    if (rem != 0) for (k in rem until cols) r!!.add(View(this), gapDp, heightDp)
    return g
}

/** A themed bottom-sheet style dialog around [content]. */
fun Activity.sheet(content: View, pal: Pal = T.c): AlertDialog {
    val d = AlertDialog.Builder(this).setView(content).create()
    d.window?.setBackgroundDrawable(
        InsetDrawable(ShapeBg(ShapeBg.SQUIRCLE, pal.bg, maxCorner = dpf(32)), dp(16))
    )
    return d
}
