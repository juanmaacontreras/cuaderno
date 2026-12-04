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
 * The look, in one place: Nord, the palette the desktop and the other apps
 * use. Screens are built in code from these pieces; use them instead of
 * styling a view by hand.
 */
object Ui {
    const val BG = 0xFF2E3440.toInt()
    const val SURFACE = 0xFF3B4252.toInt()
    const val RAISED = 0xFF434C5E.toInt()
    const val MUTED = 0xFF4C566A.toInt()
    const val DIM = 0xFF8792A8.toInt()
    const val TEXT = 0xFFD8DEE9.toInt()
    const val BRIGHT = 0xFFECEFF4.toInt()
    const val ACCENT = 0xFF88C0D0.toInt()
    const val RED = 0xFFBF616A.toInt()
    const val GREEN = 0xFFA3BE8C.toInt()
    const val YELLOW = 0xFFEBCB8B.toInt()
    // Nord's deeper tones: they read on a light surface as well as a dark one.
    const val ACCENT_DEEP = 0xFF5E81AC.toInt()
    const val GREEN_DEEP = 0xFF7FA05F.toInt()
    const val ORANGE = 0xFFD08770.toInt()

    // The floating look (2026-12-03): the desk behind the sheet (Nord's own
    // background, dotted), the translucent panels that float over it and their faint edge.
    const val DESK = BG
    /** The desk's dots: Nord's muted grey, one every [DOT_STEP] dp. */
    const val DOT = MUTED
    const val DOT_STEP = 22f
    const val GLASS = 0xD93B4252.toInt()
    const val HAIRLINE = 0x12ECEFF4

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
        card.background = rounded(SURFACE, 20f, context)
        val pad = dp(context, 18f)
        card.setPadding(pad, pad, pad, pad)
        val head = row(context)
        head.addView(View(context).apply { background = Icons.drawable(icon, ACCENT) },
            LinearLayout.LayoutParams(dp(context, 22f), dp(context, 22f)))
        head.addView(text(context, title, 17f, BRIGHT, bold = true),
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(context, 10f) })
        card.addView(head)
        if (about != null) {
            card.addView(text(context, about, 14f, DIM),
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
            rounded(if (filled) ACCENT else RAISED, 14f, context), null,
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
                if (selected) setStroke(dp(context, 2f), ACCENT)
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
            val glyph = Icons.drawable(icon, if (on) BG else if (dim) MUTED else TEXT, filled = on)
            val inset = dp(context, 11f)
            background = android.graphics.drawable.LayerDrawable(arrayOf(rounded(if (on) ACCENT else 0, 14f, context), glyph)).apply {
                setLayerInset(1, inset, inset, inset, inset)
            }
            if (on) {
                // A soft glow of the accent under the tool in use.
                elevation = dp(context, 6f).toFloat()
                outlineSpotShadowColor = ACCENT
                outlineAmbientShadowColor = ACCENT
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
                background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), rounded(ACCENT, 22f, context), null)
                elevation = dp(context, 8f).toFloat()
                outlineSpotShadowColor = ACCENT
                outlineAmbientShadowColor = ACCENT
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
        view.foreground = RippleDrawable(ColorStateList.valueOf(0x26ECEFF4), null,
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
        setBackgroundColor(0x1AECEFF4)
        layoutParams = LinearLayout.LayoutParams(dp(context, 28f), dp(context, 1f).coerceAtLeast(1)).apply {
            topMargin = dp(context, 6f); bottomMargin = dp(context, 6f)
        }
    }

    fun gap(context: Context, heightDp: Float) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(context, heightDp))
    }
}

/**
 * Icons from Material Symbols Rounded (Apache 2.0), drawn from their path data
 * (960 units, y from -960 to 0) so an icon is one line here instead of an app
 * asset. Each has its outlined form and, when it differs, its filled one, used
 * for the tool in use.
 */
object Icons {
    private class Glyph(val outline: String, val filled: String = outline)

    private val glyphs = mapOf(
        "share" to Glyph("M680-80q-50 0-85-35t-35-85q0-6 3-28L282-392q-16 15-37 23.5t-45 8.5q-50 0-85-35t-35-85q0-50 35-85t85-35q24 0 45 8.5t37 23.5l281-164q-2-7-2.5-13.5T560-760q0-50 35-85t85-35q50 0 85 35t35 85q0 50-35 85t-85 35q-24 0-45-8.5T598-672L317-508q2 7 2.5 13.5t.5 14.5q0 8-.5 14.5T317-452l281 164q16-15 37-23.5t45-8.5q50 0 85 35t35 85q0 50-35 85t-85 35Zm0-80q17 0 28.5-11.5T720-200q0-17-11.5-28.5T680-240q-17 0-28.5 11.5T640-200q0 17 11.5 28.5T680-160ZM200-440q17 0 28.5-11.5T240-480q0-17-11.5-28.5T200-520q-17 0-28.5 11.5T160-480q0 17 11.5 28.5T200-440Zm508.5-291.5Q720-743 720-760t-11.5-28.5Q697-800 680-800t-28.5 11.5Q640-777 640-760t11.5 28.5Q663-720 680-720t28.5-11.5ZM680-200ZM200-480Zm480-280Z",
            "M680-80q-50 0-85-35t-35-85q0-6 3-28L282-392q-16 15-37 23.5t-45 8.5q-50 0-85-35t-35-85q0-50 35-85t85-35q24 0 45 8.5t37 23.5l281-164q-2-7-2.5-13.5T560-760q0-50 35-85t85-35q50 0 85 35t35 85q0 50-35 85t-85 35q-24 0-45-8.5T598-672L317-508q2 7 2.5 13.5t.5 14.5q0 8-.5 14.5T317-452l281 164q16-15 37-23.5t45-8.5q50 0 85 35t35 85q0 50-35 85t-85 35Z"),
        "download" to Glyph("M465-339.5q-7-2.5-13-8.5L308-492q-12-12-11.5-28t11.5-28q12-12 28.5-12.5T365-549l75 75v-286q0-17 11.5-28.5T480-800q17 0 28.5 11.5T520-760v286l75-75q12-12 28.5-11.5T652-548q11 12 11.5 28T652-492L508-348q-6 6-13 8.5t-15 2.5q-8 0-15-2.5ZM240-160q-33 0-56.5-23.5T160-240v-80q0-17 11.5-28.5T200-360q17 0 28.5 11.5T240-320v80h480v-80q0-17 11.5-28.5T760-360q17 0 28.5 11.5T800-320v80q0 33-23.5 56.5T720-160H240Z"),
        "pen" to Glyph("M200-200h57l391-391-57-57-391 391v57Zm-40 80q-17 0-28.5-11.5T120-160v-97q0-16 6-30.5t17-25.5l505-504q12-11 26.5-17t30.5-6q16 0 31 6t26 18l55 56q12 11 17.5 26t5.5 30q0 16-5.5 30.5T817-647L313-143q-11 11-25.5 17t-30.5 6h-97Zm600-584-56-56 56 56Zm-141 85-28-29 57 57-29-28Z",
            "M160-120q-17 0-28.5-11.5T120-160v-97q0-16 6-30.5t17-25.5l505-504q12-11 26.5-17t30.5-6q16 0 31 6t26 18l55 56q12 11 17.5 26t5.5 30q0 16-5.5 30.5T817-647L313-143q-11 11-25.5 17t-30.5 6h-97Zm544-528 56-56-56-56-56 56 56 56Z"),
        "undo" to Glyph("M320-200q-17 0-28.5-11.5T280-240q0-17 11.5-28.5T320-280h244q63 0 109.5-40T720-420q0-60-46.5-100T564-560H312l76 76q11 11 11 28t-11 28q-11 11-28 11t-28-11L188-572q-6-6-8.5-13t-2.5-15q0-8 2.5-15t8.5-13l144-144q11-11 28-11t28 11q11 11 11 28t-11 28l-76 76h252q97 0 166.5 63T800-420q0 94-69.5 157T564-200H320Z"),
        "redo" to Glyph("M648-560H396q-63 0-109.5 40T240-420q0 60 46.5 100T396-280h244q17 0 28.5 11.5T680-240q0 17-11.5 28.5T640-200H396q-97 0-166.5-63T160-420q0-94 69.5-157T396-640h252l-76-76q-11-11-11-28t11-28q11-11 28-11t28 11l144 144q6 6 8.5 13t2.5 15q0 8-2.5 15t-8.5 13L628-428q-11 11-28 11t-28-11q-11-11-11-28t11-28l76-76Z"),
        "more" to Glyph("M240-400q-33 0-56.5-23.5T160-480q0-33 23.5-56.5T240-560q33 0 56.5 23.5T320-480q0 33-23.5 56.5T240-400Zm240 0q-33 0-56.5-23.5T400-480q0-33 23.5-56.5T480-560q33 0 56.5 23.5T560-480q0 33-23.5 56.5T480-400Zm240 0q-33 0-56.5-23.5T640-480q0-33 23.5-56.5T720-560q33 0 56.5 23.5T800-480q0 33-23.5 56.5T720-400Z"),
        "back" to Glyph("m432-480 156 156q11 11 11 28t-11 28q-11 11-28 11t-28-11L348-452q-6-6-8.5-13t-2.5-15q0-8 2.5-15t8.5-13l184-184q11-11 28-11t28 11q11 11 11 28t-11 28L432-480Z"),
        "highlighter" to Glyph("M544-400 440-504 240-304l104 104 200-200Zm-47-161 104 104 199-199-104-104-199 199Zm-84-28 216 216-229 229q-24 24-56 24t-56-24l-2-2-3 3q-11 11-25.5 17t-30.5 6H108q-14 0-19-12t5-22l92-92-2-2q-24-24-24-56t24-56l229-229Zm0 0 227-227q24-24 56-24t56 24l104 104q24 24 24 56t-24 56L629-373 413-589Z",
            "m384-560 216 216-200 200q-24 24-56 24t-56-24l-2-2-3 3q-11 11-25.5 17t-30.5 6H108q-14 0-19-12t5-22l92-92-2-2q-24-24-24-56t24-56l200-200Zm57-57 199-199q24-24 56-24t56 24l104 104q24 24 24 56t-24 56L657-401 441-617Z"),
        "copy" to Glyph("M360-240q-33 0-56.5-23.5T280-320v-480q0-33 23.5-56.5T360-880h360q33 0 56.5 23.5T800-800v480q0 33-23.5 56.5T720-240H360Zm0-80h360v-480H360v480ZM200-80q-33 0-56.5-23.5T120-160v-520q0-17 11.5-28.5T160-720q17 0 28.5 11.5T200-680v520h400q17 0 28.5 11.5T640-120q0 17-11.5 28.5T600-80H200Zm160-240v-480 480Z",
            "M360-240q-33 0-56.5-23.5T280-320v-480q0-33 23.5-56.5T360-880h360q33 0 56.5 23.5T800-800v480q0 33-23.5 56.5T720-240H360ZM200-80q-33 0-56.5-23.5T120-160v-520q0-17 11.5-28.5T160-720q17 0 28.5 11.5T200-680v520h400q17 0 28.5 11.5T640-120q0 17-11.5 28.5T600-80H200Z"),
        "add" to Glyph("M440-440H240q-17 0-28.5-11.5T200-480q0-17 11.5-28.5T240-520h200v-200q0-17 11.5-28.5T480-760q17 0 28.5 11.5T520-720v200h200q17 0 28.5 11.5T760-480q0 17-11.5 28.5T720-440H520v200q0 17-11.5 28.5T480-200q-17 0-28.5-11.5T440-240v-200Z"),
        "delete" to Glyph("M280-120q-33 0-56.5-23.5T200-200v-520q-17 0-28.5-11.5T160-760q0-17 11.5-28.5T200-800h160q0-17 11.5-28.5T400-840h160q17 0 28.5 11.5T600-800h160q17 0 28.5 11.5T800-760q0 17-11.5 28.5T760-720v520q0 33-23.5 56.5T680-120H280Zm400-600H280v520h400v-520ZM428.5-291.5Q440-303 440-320v-280q0-17-11.5-28.5T400-640q-17 0-28.5 11.5T360-600v280q0 17 11.5 28.5T400-280q17 0 28.5-11.5Zm160 0Q600-303 600-320v-280q0-17-11.5-28.5T560-640q-17 0-28.5 11.5T520-600v280q0 17 11.5 28.5T560-280q17 0 28.5-11.5ZM280-720v520-520Z",
            "M280-120q-33 0-56.5-23.5T200-200v-520q-17 0-28.5-11.5T160-760q0-17 11.5-28.5T200-800h160q0-17 11.5-28.5T400-840h160q17 0 28.5 11.5T600-800h160q17 0 28.5 11.5T800-760q0 17-11.5 28.5T760-720v520q0 33-23.5 56.5T680-120H280Zm148.5-171.5Q440-303 440-320v-280q0-17-11.5-28.5T400-640q-17 0-28.5 11.5T360-600v280q0 17 11.5 28.5T400-280q17 0 28.5-11.5Zm160 0Q600-303 600-320v-280q0-17-11.5-28.5T560-640q-17 0-28.5 11.5T520-600v280q0 17 11.5 28.5T560-280q17 0 28.5-11.5Z"),
        "pages" to Glyph("M458.5-181q-10.5-3-19.5-8-41-25-86-38t-93-13q-42 0-82.5 11T100-198q-21 11-40.5-1T40-234v-482q0-11 5.5-21T62-752q46-24 96-36t102-12q58 0 113.5 15T480-740v484q51-32 107-48t113-16q36 0 70.5 6t69.5 18v-480q15 5 29.5 10.5T898-752q11 5 16.5 15t5.5 21v482q0 23-19.5 35t-40.5 1q-37-20-77.5-31T700-240q-48 0-93 13t-86 38q-9 5-19.5 8t-21.5 3q-11 0-21.5-3ZM593-390q-10 9-21.5 3.5T560-405v-327q0-4 1.5-7.5t4.5-6.5l160-160q10-10 22-5t12 19v343q0 5-2 8.5t-5 6.5L593-390Zm-193 95v-396q-33-14-68.5-21.5T260-720q-37 0-72 7t-68 21v397q35-13 69.5-19t70.5-6q36 0 70.5 6t69.5 19Zm0 0v-396 396Z",
            "M458.5-181q-10.5-3-19.5-8-41-25-86-38t-93-13q-42 0-82.5 11T100-198q-21 11-40.5-1T40-234v-482q0-11 5.5-21T62-752q46-24 96-36t102-12q58 0 113.5 15T480-740v484q51-32 107-48t113-16q36 0 70.5 6t69.5 18v-480q15 5 29.5 10.5T898-752q11 5 16.5 15t5.5 21v482q0 23-19.5 35t-40.5 1q-37-20-77.5-31T700-240q-48 0-93 13t-86 38q-9 5-19.5 8t-21.5 3q-11 0-21.5-3ZM593-390q-10 9-21.5 3.5T560-405v-327q0-4 1.5-7.5t4.5-6.5l160-160q10-10 22-5t12 19v343q0 5-2 8.5t-5 6.5L593-390Z"),
        "library" to Glyph("M520-640v-160q0-17 11.5-28.5T560-840h240q17 0 28.5 11.5T840-800v160q0 17-11.5 28.5T800-600H560q-17 0-28.5-11.5T520-640ZM120-480v-320q0-17 11.5-28.5T160-840h240q17 0 28.5 11.5T440-800v320q0 17-11.5 28.5T400-440H160q-17 0-28.5-11.5T120-480Zm400 320v-320q0-17 11.5-28.5T560-520h240q17 0 28.5 11.5T840-480v320q0 17-11.5 28.5T800-120H560q-17 0-28.5-11.5T520-160Zm-400 0v-160q0-17 11.5-28.5T160-360h240q17 0 28.5 11.5T440-320v160q0 17-11.5 28.5T400-120H160q-17 0-28.5-11.5T120-160Zm80-360h160v-240H200v240Zm400 320h160v-240H600v240Zm0-480h160v-80H600v80ZM200-200h160v-80H200v80Zm160-320Zm240-160Zm0 240ZM360-280Z",
            "M560-600q-17 0-28.5-11.5T520-640v-160q0-17 11.5-28.5T560-840h240q17 0 28.5 11.5T840-800v160q0 17-11.5 28.5T800-600H560ZM160-440q-17 0-28.5-11.5T120-480v-320q0-17 11.5-28.5T160-840h240q17 0 28.5 11.5T440-800v320q0 17-11.5 28.5T400-440H160Zm400 320q-17 0-28.5-11.5T520-160v-320q0-17 11.5-28.5T560-520h240q17 0 28.5 11.5T840-480v320q0 17-11.5 28.5T800-120H560Zm-400 0q-17 0-28.5-11.5T120-160v-160q0-17 11.5-28.5T160-360h240q17 0 28.5 11.5T440-320v160q0 17-11.5 28.5T400-120H160Z"),
        "eraser" to Glyph("M690-240h150q17 0 28.5 11.5T880-200q0 17-11.5 28.5T840-160H610l80-80Zm-483 80q-8 0-15.5-3t-13.5-9l-73-73q-23-23-23.5-57t22.5-58l440-456q23-24 56.5-24t56.5 23l199 199q23 23 23 57t-23 57L532-172q-6 6-13.5 9t-15.5 3H207Zm279-80 314-322-198-198-442 456 64 64h262Zm-6-240Z",
            "M690-240h150q17 0 28.5 11.5T880-200q0 17-11.5 28.5T840-160H610l80-80Zm-483 80q-8 0-15.5-3t-13.5-9l-73-73q-23-23-23.5-57t22.5-58l440-456q23-24 56.5-24t56.5 23l199 199q23 23 23 57t-23 57L532-172q-6 6-13.5 9t-15.5 3H207Z"),
        "lasso" to Glyph("M479-82q-35 0-69.5-5.5T343-106q-12-4-19.5-14t-7.5-24q0-17 11.5-28.5T356-184l14 2q27 9 53.5 14.5T479-162q17 0 28.5 11.5T519-122q0 17-11.5 28.5T479-82Zm131.5-51.5Q599-145 599-162v-160q0-17 11.5-28.5T639-362h160q17 0 28.5 11.5T839-322q0 17-11.5 28.5T799-282h-64l84 84q11 11 11.5 27.5T819-142q-11 11-28 11t-28-11l-84-84v64q0 17-11.5 28.5T639-122q-17 0-28.5-11.5ZM225-188q-8 0-15.5-3.5T197-200q-33-32-57-70t-39-81q-2-4-2-14 0-17 11.5-28.5T139-405q14 0 24 8t14 20q12 35 31 65t45 56q5 5 8.5 12.5T265-228q0 17-11.5 28.5T225-188Zm585.5-265.5Q799-465 799-482q0-29-5.5-55.5T779-591q-2-4-2-14 0-17 11.5-28.5T817-645q14 0 24 7.5t14 19.5q13 32 18.5 66.5T879-482q0 17-11.5 28.5T839-442q-17 0-28.5-11.5ZM121-480q-17 0-28.5-11.5T81-520v-7q6-45 21-88t39-81q5-8 14-13.5t20-5.5q17 0 28.5 11.5T215-675q0 6-2 12t-5 11q-20 31-31 65.5T161-516q-2 15-13 25.5T121-480Zm612-216q-8 0-15.5-3.5T705-708q-26-26-56-45t-65-31q-12-4-20-14t-8-24q0-17 11.5-28.5T596-862l14 2q43 15 81 39t70 57q5 5 8.5 12.5T773-736q0 17-11.5 28.5T733-696Zm-447-50q-17 0-28.5-11.5T246-786q0-11 5.5-20t13.5-14q38-24 81-39t88-21h7q17 0 28.5 11.5T481-840q0 16-10.5 27T445-800q-36 5-70.5 16T309-753q-5 3-11 5t-12 2Z"),
        "image" to Glyph("M200-120q-33 0-56.5-23.5T120-200v-560q0-33 23.5-56.5T200-840h560q33 0 56.5 23.5T840-760v560q0 33-23.5 56.5T760-120H200Zm0-80h560v-560H200v560Zm0 0v-560 560Zm80-80h400q12 0 18-11t-2-21L586-459q-6-8-16-8t-16 8L450-320l-74-99q-6-8-16-8t-16 8l-80 107q-8 10-2 21t18 11Z",
            "M200-120q-33 0-56.5-23.5T120-200v-560q0-33 23.5-56.5T200-840h560q33 0 56.5 23.5T840-760v560q0 33-23.5 56.5T760-120H200Zm80-160h400q12 0 18-11t-2-21L586-459q-6-8-16-8t-16 8L450-320l-74-99q-6-8-16-8t-16 8l-80 107q-8 10-2 21t18 11Z"),
        "paste" to Glyph("M200-120q-33 0-56.5-23.5T120-200v-560q0-33 23.5-56.5T200-840h167q11-35 43-57.5t70-22.5q40 0 71.5 22.5T594-840h166q33 0 56.5 23.5T840-760v560q0 33-23.5 56.5T760-120H200Zm0-80h560v-560h-80v80q0 17-11.5 28.5T640-640H320q-17 0-28.5-11.5T280-680v-80h-80v560Zm308.5-571.5Q520-783 520-800t-11.5-28.5Q497-840 480-840t-28.5 11.5Q440-817 440-800t11.5 28.5Q463-760 480-760t28.5-11.5Z"),
        "pdf" to Glyph("M400-540h40q17 0 28.5-11.5T480-580v-40q0-17-11.5-28.5T440-660h-60q-8 0-14 6t-6 14v160q0 8 6 14t14 6q8 0 14-6t6-14v-60Zm0-40v-40h40v40h-40Zm200 120q17 0 28.5-11.5T640-500v-120q0-17-11.5-28.5T600-660h-60q-8 0-14 6t-6 14v160q0 8 6 14t14 6h60Zm-40-40v-120h40v120h-40Zm160-40h20q8 0 14-6t6-14q0-8-6-14t-14-6h-20v-40h20q8 0 14-6t6-14q0-8-6-14t-14-6h-40q-8 0-14 6t-6 14v160q0 8 6 14t14 6q8 0 14-6t6-14v-60ZM320-240q-33 0-56.5-23.5T240-320v-480q0-33 23.5-56.5T320-880h480q33 0 56.5 23.5T880-800v480q0 33-23.5 56.5T800-240H320Zm0-80h480v-480H320v480ZM160-80q-33 0-56.5-23.5T80-160v-520q0-17 11.5-28.5T120-720q17 0 28.5 11.5T160-680v520h520q17 0 28.5 11.5T720-120q0 17-11.5 28.5T680-80H160Zm160-720v480-480Z",
            "M400-540h40q17 0 28.5-11.5T480-580v-40q0-17-11.5-28.5T440-660h-60q-8 0-14 6t-6 14v160q0 8 6 14t14 6q8 0 14-6t6-14v-60Zm0-40v-40h40v40h-40Zm200 120q17 0 28.5-11.5T640-500v-120q0-17-11.5-28.5T600-660h-60q-8 0-14 6t-6 14v160q0 8 6 14t14 6h60Zm-40-40v-120h40v120h-40Zm160-40h20q8 0 14-6t6-14q0-8-6-14t-14-6h-20v-40h20q8 0 14-6t6-14q0-8-6-14t-14-6h-40q-8 0-14 6t-6 14v160q0 8 6 14t14 6q8 0 14-6t6-14v-60ZM320-240q-33 0-56.5-23.5T240-320v-480q0-33 23.5-56.5T320-880h480q33 0 56.5 23.5T880-800v480q0 33-23.5 56.5T800-240H320ZM160-80q-33 0-56.5-23.5T80-160v-520q0-17 11.5-28.5T120-720q17 0 28.5 11.5T160-680v520h520q17 0 28.5 11.5T720-120q0 17-11.5 28.5T680-80H160Z"),
        "contrast" to Glyph("M324-111.5Q251-143 197-197t-85.5-127Q80-397 80-480t31.5-156Q143-709 197-763t127-85.5Q397-880 480-880t156 31.5Q709-817 763-763t85.5 127Q880-563 880-480t-31.5 156Q817-251 763-197t-127 85.5Q563-80 480-80t-156-31.5ZM520-163q119-15 199.5-104.5T800-480q0-123-80.5-212.5T520-797v634Z"),
        "toc" to Glyph("M160-280q-17 0-28.5-11.5T120-320q0-17 11.5-28.5T160-360h480q17 0 28.5 11.5T680-320q0 17-11.5 28.5T640-280H160Zm0-160q-17 0-28.5-11.5T120-480q0-17 11.5-28.5T160-520h480q17 0 28.5 11.5T680-480q0 17-11.5 28.5T640-440H160Zm0-160q-17 0-28.5-11.5T120-640q0-17 11.5-28.5T160-680h480q17 0 28.5 11.5T680-640q0 17-11.5 28.5T640-600H160Zm640 320q-17 0-28.5-11.5T760-320q0-17 11.5-28.5T800-360q17 0 28.5 11.5T840-320q0 17-11.5 28.5T800-280Zm0-160q-17 0-28.5-11.5T760-480q0-17 11.5-28.5T800-520q17 0 28.5 11.5T840-480q0 17-11.5 28.5T800-440Zm0-160q-17 0-28.5-11.5T760-640q0-17 11.5-28.5T800-680q17 0 28.5 11.5T840-640q0 17-11.5 28.5T800-600Z"),
        "cloud" to Glyph("M260-160q-91 0-155.5-63T40-377q0-78 47-139t123-78q25-92 100-149t170-57q117 0 198.5 81.5T760-520q69 8 114.5 59.5T920-340q0 75-52.5 127.5T740-160H260Zm0-80h480q42 0 71-29t29-71q0-42-29-71t-71-29h-60v-80q0-83-58.5-141.5T480-720q-83 0-141.5 58.5T280-520h-20q-58 0-99 41t-41 99q0 58 41 99t99 41Zm220-240Z",
            "M260-160q-91 0-155.5-63T40-377q0-78 47-139t123-78q25-92 100-149t170-57q117 0 198.5 81.5T760-520q69 8 114.5 59.5T920-340q0 75-52.5 127.5T740-160H260Z"),
        "cloud-done" to Glyph("m413-395-56-56q-12-12-28-12t-28 12q-12 12-12 28.5t12 28.5l85 86q12 12 28 12t28-12l169-169q12-12 12-29t-12-29q-12-12-29-12t-29 12L413-395ZM260-160q-91 0-155.5-63T40-377q0-78 47-139t123-78q25-92 100-149t170-57q117 0 198.5 81.5T760-520q69 8 114.5 59.5T920-340q0 75-52.5 127.5T740-160H260Zm0-80h480q42 0 71-29t29-71q0-42-29-71t-71-29h-60v-80q0-83-58.5-141.5T480-720q-83 0-141.5 58.5T280-520h-20q-58 0-99 41t-41 99q0 58 41 99t99 41Zm220-240Z",
            "m413-395-56-56q-12-12-28-12t-28 12q-12 12-12 28.5t12 28.5l85 86q12 12 28 12t28-12l169-169q12-12 12-29t-12-29q-12-12-29-12t-29 12L413-395ZM260-160q-91 0-155.5-63T40-377q0-78 47-139t123-78q25-92 100-149t170-57q117 0 198.5 81.5T760-520q69 8 114.5 59.5T920-340q0 75-52.5 127.5T740-160H260Z"),
        "cloud-up" to Glyph("m440-446-36 35q-11 11-27.5 11T348-412q-11-11-11-28t11-28l104-104q12-12 28-12t28 12l104 104q11 11 11.5 27.5T612-412q-11 11-27.5 11.5T556-411l-36-35v206h220q42 0 71-29t29-71q0-42-29-71t-71-29h-60v-80q0-83-58.5-141.5T480-720q-83 0-141.5 58.5T280-520h-20q-58 0-99 41t-41 99q0 58 41 99t99 41h60q17 0 28.5 11.5T360-200q0 17-11.5 28.5T320-160h-60q-91 0-155.5-63T40-377q0-78 47-139t123-78q25-92 100-149t170-57q117 0 198.5 81.5T760-520q69 8 114.5 59.5T920-340q0 75-52.5 127.5T740-160H520q-33 0-56.5-23.5T440-240v-206Zm40 6Z",
            "M260-160q-91 0-155.5-63T40-377q0-78 47-139t123-78q25-92 100-149t170-57q117 0 198.5 81.5T760-520q69 8 114.5 59.5T920-340q0 75-52.5 127.5T740-160H520v-286l36 35q11 11 27.5 11t28.5-12q11-11 11-28t-11-28L508-572q-12-12-28-12t-28 12L348-468q-11 11-11.5 27.5T348-412q11 11 27.5 11.5T404-411l36-35v286H260Z"),
        "cloud-off" to Glyph("M260-160q-92 0-156-64T40-380q0-77 47.5-137T210-594q3-8 6-15.5t6-16.5L84-764q-11-11-11-28t11-28q11-11 28-11t28 11l680 680q11 11 11.5 27.5T820-84q-11 11-27.5 11.5T764-83l-78-77H260Zm0-80h346L284-562q-2 11-3 21t-1 21h-20q-58 0-99 41t-41 99q0 58 41 99t99 41Zm185-161Zm419 191-58-56q17-14 25.5-32.5T840-340q0-42-29-71t-71-29h-60v-80q0-83-58.5-141.5T480-720q-27 0-52 6.5T380-693l-58-58q35-24 74.5-36.5T480-800q117 0 198.5 81.5T760-520q69 8 114.5 59.5T920-340q0 39-15 72.5T864-210ZM593-479Z",
            "M260-160q-92 0-156-64T40-380q0-77 47.5-137T210-594q3-8 6-15.5t6-16.5L84-764q-11-11-11-28t11-28q11-11 28-11t28 11l680 680q11 11 11.5 27.5T820-84q-11 11-27.5 11.5T764-83l-78-77H260Zm604-50L322-751q35-24 74.5-36.5T480-800q117 0 198.5 81.5T760-520q69 8 114.5 59.5T920-340q0 39-15 72.5T864-210Z"),
        "select" to Glyph("M131.5-771.5Q120-783 120-800t11.5-28.5Q143-840 160-840t28.5 11.5Q200-817 200-800t-11.5 28.5Q177-760 160-760t-28.5-11.5Zm160 0Q280-783 280-800t11.5-28.5Q303-840 320-840t28.5 11.5Q360-817 360-800t-11.5 28.5Q337-760 320-760t-28.5-11.5Zm160 0Q440-783 440-800t11.5-28.5Q463-840 480-840t28.5 11.5Q520-817 520-800t-11.5 28.5Q497-760 480-760t-28.5-11.5Zm160 0Q600-783 600-800t11.5-28.5Q623-840 640-840t28.5 11.5Q680-817 680-800t-11.5 28.5Q657-760 640-760t-28.5-11.5Zm160 0Q760-783 760-800t11.5-28.5Q783-840 800-840t28.5 11.5Q840-817 840-800t-11.5 28.5Q817-760 800-760t-28.5-11.5Zm-640 160Q120-623 120-640t11.5-28.5Q143-680 160-680t28.5 11.5Q200-657 200-640t-11.5 28.5Q177-600 160-600t-28.5-11.5Zm640 0Q760-623 760-640t11.5-28.5Q783-680 800-680t28.5 11.5Q840-657 840-640t-11.5 28.5Q817-600 800-600t-28.5-11.5Zm-640 160Q120-463 120-480t11.5-28.5Q143-520 160-520t28.5 11.5Q200-497 200-480t-11.5 28.5Q177-440 160-440t-28.5-11.5Zm640 0Q760-463 760-480t11.5-28.5Q783-520 800-520t28.5 11.5Q840-497 840-480t-11.5 28.5Q817-440 800-440t-28.5-11.5Zm-640 160Q120-303 120-320t11.5-28.5Q143-360 160-360t28.5 11.5Q200-337 200-320t-11.5 28.5Q177-280 160-280t-28.5-11.5Zm640 0Q760-303 760-320t11.5-28.5Q783-360 800-360t28.5 11.5Q840-337 840-320t-11.5 28.5Q817-280 800-280t-28.5-11.5Zm-640 160Q120-143 120-160t11.5-28.5Q143-200 160-200t28.5 11.5Q200-177 200-160t-11.5 28.5Q177-120 160-120t-28.5-11.5Zm160 0Q280-143 280-160t11.5-28.5Q303-200 320-200t28.5 11.5Q360-177 360-160t-11.5 28.5Q337-120 320-120t-28.5-11.5Zm160 0Q440-143 440-160t11.5-28.5Q463-200 480-200t28.5 11.5Q520-177 520-160t-11.5 28.5Q497-120 480-120t-28.5-11.5Zm160 0Q600-143 600-160t11.5-28.5Q623-200 640-200t28.5 11.5Q680-177 680-160t-11.5 28.5Q657-120 640-120t-28.5-11.5Zm160 0Q760-143 760-160t11.5-28.5Q783-200 800-200t28.5 11.5Q840-177 840-160t-11.5 28.5Q817-120 800-120t-28.5-11.5Z"),
        "star" to Glyph("M480-269 314-169q-11 7-23 6t-21-8q-9-7-14-17.5t-2-23.5l44-189-147-127q-10-9-12.5-20.5T140-571q4-11 12-18t22-9l194-17 75-178q5-12 15.5-18t21.5-6q11 0 21.5 6t15.5 18l75 178 194 17q14 2 22 9t12 18q4 11 1.5 22.5T809-528L662-401l44 189q3 13-2 23.5T690-171q-9 7-21 8t-23-6L480-269Z"),
        "star-off" to Glyph("m354-287 126-76 126 77-33-144 111-96-146-13-58-136-58 135-146 13 111 97-33 143Zm126 18L314-169q-11 7-23 6t-21-8q-9-7-14-17.5t-2-23.5l44-189-147-127q-10-9-12.5-20.5T140-571q4-11 12-18t22-9l194-17 75-178q5-12 15.5-18t21.5-6q11 0 21.5 6t15.5 18l75 178 194 17q14 2 22 9t12 18q4 11 1.5 22.5T809-528L662-401l44 189q3 13-2 23.5T690-171q-9 7-21 8t-23-6L480-269Zm0-201Z"),
        "dot" to Glyph("M480-80q-83 0-156-31.5T197-197q-54-54-85.5-127T80-480q0-83 31.5-156T197-763q54-54 127-85.5T480-880q83 0 156 31.5T763-763q54 54 85.5 127T880-480q0 83-31.5 156T763-197q-54 54-127 85.5T480-80Z"),
    )

    fun drawable(name: String, color: Int, filled: Boolean = false): Drawable {
        val glyph = glyphs[name] ?: glyphs.getValue("dot")
        return PathDrawable(PathParser.createPathFromPathData(if (filled) glyph.filled else glyph.outline), color)
    }

    private class PathDrawable(private val source: Path, color: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private val scaled = Path()
        private val matrix = Matrix()

        override fun draw(canvas: Canvas) {
            val box = bounds
            matrix.setTranslate(0f, 960f)
            matrix.postScale(box.width() / 960f, box.height() / 960f)
            matrix.postTranslate(box.left.toFloat(), box.top.toFloat())
            source.transform(matrix, scaled)
            canvas.drawPath(scaled, paint)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
