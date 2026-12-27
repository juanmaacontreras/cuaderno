package com.juanma.kit

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser

/**
 * The look, in one place: the colours of the desktop and the other apps, which
 * `estilo` writes here. Screens are built in code from these pieces; use them
 * instead of styling a view by hand.
 */
object Ui {
    const val BG = 0xFF19191B.toInt()
    const val SURFACE = 0xFF27272A.toInt()
    const val RAISED = 0xFF2F3133.toInt()
    const val MUTED = 0xFF3E3E40.toInt()
    const val TEXT = 0xFFC4C5C7.toInt()
    const val BRIGHT = 0xFFCDCED0.toInt()
    const val RED = 0xFFBF616A.toInt()
    const val GREEN = 0xFFA3BE8C.toInt()
    const val YELLOW = 0xFFEBCB8B.toInt()
    // What can be tapped or is chosen, and small text. The deep one reads on light paper.
    const val ACTION = 0xFFBDBEC0.toInt()
    const val ACTION_DEEP = 0xFF4C4D4F.toInt()
    const val QUIET = 0xFF9D9EA0.toInt()

    // Inks, highlighters and subjects, with RED, GREEN and YELLOW above: notes have them saved,
    // so they stay the same whatever colours the look has.
    const val ACCENT = 0xFF88C0D0.toInt()
    const val ACCENT_DEEP = 0xFF5E81AC.toInt()  // estilo:keep
    const val GREEN_DEEP = 0xFF7FA05F.toInt()
    const val ORANGE = 0xFFD08770.toInt()

    // The floating look (2026-12-03): the desk behind the sheet (the background, dotted),
    // the translucent panels that float over it and their faint edge.
    const val DESK = BG
    /** The desk's dots, one every [DOT_STEP] dp. */
    const val DOT = MUTED
    const val DOT_STEP = 22f
    const val GLASS = 0xD927272A.toInt()
    const val HAIRLINE = 0x12F0F1F3

    private var regular: Typeface? = null
    private var semibold: Typeface? = null

    /** Inter (SIL OFL, `kit/INTER-OFL.txt`): regular, or semibold for [bold]. */
    fun font(context: Context, bold: Boolean = false): Typeface {
        val cached = if (bold) semibold else regular
        if (cached != null) return cached
        val loaded = ResourcesCompat.getFont(context, if (bold) R.font.inter_semibold else R.font.inter_regular)
            ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        if (bold) semibold = loaded else regular = loaded
        return loaded
    }

    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(color: Int, radiusDp: Float, context: Context): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    fun text(context: Context, value: String, sizeSp: Float, color: Int, bold: Boolean = false) =
        TextView(context).apply {
            text = value
            textSize = sizeSp
            setTextColor(color)
            typeface = font(context, bold)
            setLineSpacing(0f, 1.15f)
        }

    fun column(context: Context) = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun row(context: Context) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    /** A module's card: icon and title on top, whatever the module adds below. */
    fun card(context: Context, icon: String, title: String, about: String? = null): LinearLayout {
        val card = column(context)
        card.background = rounded(SURFACE, 22f, context)
        val pad = dp(context, 18f)
        card.setPadding(pad, pad, pad, pad)
        val head = row(context)
        head.addView(View(context).apply { background = Icons.drawable(icon, ACTION) },
            LinearLayout.LayoutParams(dp(context, 22f), dp(context, 22f)))
        head.addView(text(context, title, 17f, BRIGHT, bold = true),
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(context, 10f) })
        card.addView(head)
        if (about != null) {
            card.addView(text(context, about, 14f, QUIET),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(context, 8f) })
        }
        return card
    }

    /** A wide pill. [filled] is the "this is on / do this" look; otherwise quiet. */
    fun button(context: Context, label: String, filled: Boolean, onClick: () -> Unit): TextView =
        text(context, label, 15f, if (filled) BG else BRIGHT, bold = true).apply {
            gravity = Gravity.CENTER
            val v = dp(context, 13f)
            setPadding(dp(context, 18f), v, dp(context, 18f), v)
            style(this, filled)
            setOnClickListener { onClick() }
        }

    fun style(button: TextView, filled: Boolean) {
        val context = button.context
        button.setTextColor(if (filled) BG else BRIGHT)
        button.background = RippleDrawable(
            ColorStateList.valueOf(0x33FFFFFF),
            rounded(if (filled) ACTION else RAISED, 23f, context), null,
        )
    }

    /**
     * A round swatch to pick a colour or a pen width: a [sizeDp] dot of [color]
     * centred in a 40dp touch target, with a ring around it when [selected].
     */
    fun swatch(context: Context, color: Int, sizeDp: Float, selected: Boolean, onClick: () -> Unit): View =
        View(context).apply {
            val box = dp(context, 40f)
            val inset = (box - dp(context, sizeDp)) / 2
            val dot = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
            val ring = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (selected) RAISED else 0)
                if (selected) setStroke(dp(context, 2f), ACTION)
            }
            background = android.graphics.drawable.LayerDrawable(arrayOf(ring, dot)).apply {
                val edge = dp(context, 2f)
                setLayerInset(0, edge, edge, edge, edge)
                setLayerInset(1, inset, inset, inset, inset)
            }
            layoutParams = LinearLayout.LayoutParams(box, box)
            setOnClickListener { onClick() }
        }

    /**
     * A square tool button with an icon from [Icons]: filled when it is the
     * tool in use ([on]), faint when it cannot be used now ([dim]).
     */
    fun tool(context: Context, icon: String, on: Boolean = false, dim: Boolean = false, onClick: () -> Unit): View =
        View(context).apply {
            val glyph = Icons.drawable(icon, if (on) BG else if (dim) MUTED else TEXT)
            val inset = dp(context, 11f)
            background = android.graphics.drawable.LayerDrawable(arrayOf(rounded(if (on) ACTION else 0, 14f, context), glyph)).apply {
                setLayerInset(1, inset, inset, inset, inset)
            }
            if (on) {
                // A soft glow of the accent under the tool in use.
                elevation = dp(context, 6f).toFloat()
                outlineSpotShadowColor = ACTION
                outlineAmbientShadowColor = ACTION
            }
            layoutParams = LinearLayout.LayoutParams(dp(context, 44f), dp(context, 44f))
            press(this, 14f)
            setOnClickListener { onClick() }
        }

    /**
     * Makes [view] a floating panel: translucent [GLASS] with a faint edge,
     * [radiusDp] round, casting a shadow on what is under it. No blur: it would
     * be redrawn under every stroke. [solid] for panels with content of their own
     * (lists, forms): see-through, what is under them would show among their lines.
     */
    fun float(view: View, radiusDp: Float, solid: Boolean = false) {
        val context = view.context
        view.background = GradientDrawable().apply {
            setColor(if (solid) SURFACE else GLASS)
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1f).coerceAtLeast(1), HAIRLINE)
        }
        view.elevation = dp(context, 10f).toFloat()
        view.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
    }

    /** A floating column, like the tools down the left edge. */
    fun floatingColumn(context: Context, radiusDp: Float = 24f) = column(context).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        float(this, radiusDp)
        val pad = dp(context, 8f)
        setPadding(pad, pad, pad, pad)
    }

    /** A floating pill 44dp high, for what sits along the top over the page. */
    fun chip(context: Context) = row(context).apply {
        float(this, 22f)
        press(this, 22f)
        minimumHeight = dp(context, 44f)
        val pad = dp(context, 4f)
        setPadding(pad, pad, pad, pad)
    }

    /**
     * A round pill for a screen's main actions: [filled] in the accent with a soft glow (the
     * one thing to do here), otherwise floating glass like the chips.
     */
    fun pill(context: Context, label: String, filled: Boolean, onClick: () -> Unit): TextView =
        button(context, label, filled, onClick).apply {
            val v = dp(context, 12f)
            setPadding(dp(context, 22f), v, dp(context, 22f), v)
            if (filled) {
                background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), rounded(ACTION, 22f, context), null)
                elevation = dp(context, 8f).toFloat()
                outlineSpotShadowColor = ACTION
                outlineAmbientShadowColor = ACTION
            } else {
                float(this, 22f)
                elevation = dp(context, 4f).toFloat()
            }
        }

    /**
     * Makes [view] a sheet lying on the desk: its content clipped to [radiusDp] corners, a faint
     * edge drawn over it, and a shadow under it.
     */
    fun sheet(view: View, radiusDp: Float) {
        val context = view.context
        val r = dp(context, radiusDp).toFloat()
        view.background = GradientDrawable().apply { cornerRadius = r; setColor(DESK) }  // opaque, so it casts a shadow
        view.foreground = GradientDrawable().apply { cornerRadius = r; setStroke(dp(context, 1f).coerceAtLeast(1), HAIRLINE) }
        view.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        view.clipToOutline = true
        view.elevation = dp(context, 6f).toFloat()
    }

    /** One square of the desk's dotted pattern, to repeat: a dot in the middle of [DESK]. */
    fun deskTile(context: Context): android.graphics.Bitmap {
        val step = dp(context, DOT_STEP).coerceAtLeast(2)
        val tile = android.graphics.Bitmap.createBitmap(step, step, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(tile)
        canvas.drawColor(DESK)
        val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = DOT }
        canvas.drawCircle(step / 2f, step / 2f, dp(context, 1.1f).toFloat().coerceAtLeast(1f), dot)
        return tile
    }

    /** The dotted desk, as a background that repeats under whatever size it is given. */
    fun desk(context: Context): android.graphics.drawable.Drawable =
        android.graphics.drawable.BitmapDrawable(context.resources, deskTile(context)).apply {
            setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
        }

    /**
     * Whether the screen moves: not under Robolectric (a test's still frame would catch a panel
     * half-way in) and not when animations are turned off in Android's settings.
     */
    val motion: Boolean
        get() = android.os.Build.FINGERPRINT != "robolectric" && android.animation.ValueAnimator.areAnimatorsEnabled()

    /**
     * Shows [view] with a short fade, rising [riseDp] into place: panels and menus appear, they
     * do not jump. Only on opening (closing stays instant), and never for views placed by
     * translation. Nothing runs while the pen writes.
     */
    fun reveal(view: View, riseDp: Float = 8f) {
        view.visibility = View.VISIBLE
        view.animate().cancel()
        if (!motion) { view.alpha = 1f; view.translationY = 0f; return }
        view.alpha = 0f
        view.translationY = dp(view.context, riseDp).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(170)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    /** A soft light under the finger on [view] while pressed, [radiusDp] round. */
    fun press(view: View, radiusDp: Float) {
        view.foreground = RippleDrawable(ColorStateList.valueOf(0x26F0F1F3), null,
            rounded(0xFFFFFFFF.toInt(), radiusDp, view.context))
    }

    /** A floating menu: a solid card of [menuItem]s. */
    fun menu(context: Context) = column(context).apply {
        float(this, 16f, solid = true)
        val pad = dp(context, 6f)
        setPadding(pad, pad, pad, pad)
        isClickable = true
    }

    /** One line of a [menu]: an icon from [Icons] (none when null), its words, in [tint]. */
    fun menuItem(context: Context, glyph: String?, label: String, tint: Int = TEXT, bold: Boolean = false,
                 onClick: () -> Unit): View = row(context).apply {
        setPadding(dp(context, 14f), dp(context, 12f), dp(context, 22f), dp(context, 12f))
        press(this, 12f)
        setOnClickListener { onClick() }
        if (glyph != null) {
            addView(View(context).apply { if (glyph.isNotEmpty()) background = Icons.drawable(glyph, tint) },
                LinearLayout.LayoutParams(dp(context, 20f), dp(context, 20f)).apply { marginEnd = dp(context, 14f) })
        }
        addView(text(context, label, 15f, tint, bold = bold))
    }

    /**
     * A short message in a floating pill at the bottom of [activity]'s screen, gone after a few
     * seconds: the app's own, in its look, instead of Android's grey toast.
     */
    fun say(activity: android.app.Activity, message: String) {
        val root = activity.findViewById<android.widget.FrameLayout>(android.R.id.content) ?: return
        val pill = text(activity, message, 15f, BRIGHT).apply {
            float(this, 22f, solid = true)
            gravity = Gravity.CENTER
            setPadding(dp(activity, 20f), dp(activity, 12f), dp(activity, 20f), dp(activity, 12f))
        }
        root.addView(pill, android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(activity, 32f)
            marginStart = dp(activity, 24f); marginEnd = dp(activity, 24f)
        })
        reveal(pill)
        pill.postDelayed({ root.removeView(pill) }, 3500)
    }

    /** A faint line between groups in a floating column. */
    fun divider(context: Context) = View(context).apply {
        setBackgroundColor(0x1AF0F1F3)
        layoutParams = LinearLayout.LayoutParams(dp(context, 28f), dp(context, 1f).coerceAtLeast(1)).apply {
            topMargin = dp(context, 6f); bottomMargin = dp(context, 6f)
        }
    }

    fun gap(context: Context, heightDp: Float) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(context, heightDp))
    }
}

/**
 * The icons: Lucide's line drawings (ISC), a 24x24 grid and round lines 2 units thick, the same in all
 * of Juanma's apps. The drawings are in [GLYPHS], which `estilo` generates.
 */
object Icons {
    fun drawable(name: String, color: Int): Drawable = GlyphDrawable(GLYPHS[name] ?: GLYPHS.getValue("dot"), color)

    private class GlyphDrawable(glyph: Glyph, color: Int) : Drawable() {
        private val line = PathParser.createPathFromPathData(glyph.line)
        private val solid = PathParser.createPathFromPathData(glyph.solid)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val scaled = Path()
        private val matrix = Matrix()

        override fun draw(canvas: Canvas) {
            val box = bounds
            matrix.setScale(box.width() / GRID, box.height() / GRID)
            matrix.postTranslate(box.left.toFloat(), box.top.toFloat())
            paint.strokeWidth = LINE * box.width() / GRID
            draw(canvas, line, Paint.Style.STROKE)
            draw(canvas, solid, Paint.Style.FILL_AND_STROKE)
        }

        private fun draw(canvas: Canvas, path: Path, style: Paint.Style) {
            path.transform(matrix, scaled)
            paint.style = style
            canvas.drawPath(scaled, paint)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private const val GRID = 24f
    private const val LINE = 2f
}
