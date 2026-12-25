package com.cuaderno.app.page

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.widget.TextView
import android.animation.ValueAnimator
import android.view.Choreographer
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import android.view.View
import android.widget.FrameLayout
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.SurfaceView
import androidx.graphics.surface.SurfaceControlCompat
import java.util.concurrent.atomic.AtomicBoolean
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import com.cuaderno.app.Strings
import com.juanma.kit.Icons
import com.juanma.kit.Ui
import cuaderno.core.Clip
import cuaderno.core.Document
import cuaderno.core.Lasso
import cuaderno.core.Page
import cuaderno.core.Picture
import cuaderno.core.Selection
import cuaderno.core.Shapes
import cuaderno.core.Stroke
import cuaderno.core.StrokeBuilder
import cuaderno.core.Tool
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The page being written on. The pen writes (or rubs out: its button, its
 * eraser end, or [erasing]; or, with [lassoing], draws a loop that takes
 * strokes); fingers only move and zoom the notebook, so a resting palm never
 * leaves ink.
 *
 * Strokes live in the [Document] in page points. The view only keeps where
 * the notebook sits on screen: [scale] pixels per point and the offset of
 * its top-left corner.
 *
 * With [lowLatency] the stroke in progress goes straight to the front buffer
 * (the image the screen is already showing) instead of waiting for the next
 * frame; without it everything is drawn in onDraw, which is what the tests
 * and the renders use.
 *
 * Battery: nothing here runs on a timer. The view draws when the pen or a
 * finger moves, and is otherwise idle.
 */
class PageView(context: Context, lowLatency: Boolean) : FrameLayout(context) {
    /** A piece of the stroke in progress, in pixels, complete in itself so another thread can draw it. */
    private class Piece(val color: Int, val width: Float, val x0: Float, val y0: Float,
                        val cx: Float, val cy: Float, val x1: Float, val y1: Float, val line: Boolean,
                        val alpha: Float = 1f)

    private interface Display {
        val view: View
        fun add(piece: Piece)
        /** The notebook or its place on screen changed: draw it all again. */
        fun redraw()
    }

    var document: Document? = null
        set(value) {
            field = value
            // Undo, redo or another notebook: what was taken may not be there any more.
            deselect()
            redraw()
        }
    var color = Render.INK_ON_LIGHT

    /** Dark sheet with light ink, or light like paper. Only how it is shown: the file does not change. */
    @Volatile var darkPaper = false
        set(value) {
            field = value
            redraw()
        }
    /** Line width in page points. */
    var widthPt = 1.1f
    /** Pen or highlighter: what the stylus writes with. */
    var tool = Tool.PEN
    var erasing = false

    /**
     * The pen draws a loop; what it takes can be moved (pen or finger), made bigger or smaller
     * by a corner, recoloured ([recolor]), copied, cut, deleted, and pasted elsewhere.
     */
    var lassoing = false
        set(value) {
            field = value
            tappedFrom = false
            if (!value) deselect()
            marks.update()
        }

    /** Called on the main thread when what the lasso took changes (the bar rings its colour). */
    var onSelect: (() -> Unit)? = null

    /**
     * The selection is a rectangle (the default, 2026-12-01) or a loop. Dragged to the right
     * the rectangle takes what is mostly inside, like the loop; to the left it takes anything
     * it touches, shown filled in green.
     */
    var rectangle = true
        set(value) {
            field = value
            deselect()
        }

    /**
     * A picture taken by a finger's tap, with the pen or highlighter in hand: the pen touching
     * the page away from it lets go and writes, and the tool is the pen's again.
     */
    private var tappedFrom = false

    /** A single finger's tap, to take the picture under it: where and when it landed, and which. */
    private var tapId = -1
    private var tapX = 0f
    private var tapY = 0f
    private var tapAt = 0L

    /** Strokes the lasso took: their page and their indices in it; [touch] if a leftward rectangle took them. */
    private class Picked(val page: Int, val which: Selection, val touch: Boolean = false)
    @Volatile private var picked: Picked? = null
        set(value) {
            field = value
            offered = false
            // The taken strokes carry a halo, drawn with the notebook.
            display.redraw()
        }
    /** The indices the lasso took on [selectedPage], for the tests. */
    val selection: List<Int> get() = picked?.which?.strokes ?: emptyList()
    /** The indices of the pictures the lasso took on [selectedPage], for the tests. */
    val selectedPictures: List<Int> get() = picked?.which?.pictures ?: emptyList()
    val selectedPage: Int get() = picked?.page ?: -1

    /**
     * Copiar, Cortar and Borrar show only once the pen or a finger is held still on what was
     * taken for [PRESS_MS], not as soon as something is taken (2026-12-05). Moving it puts them away.
     */
    private var offered = false
    private var offerX = 0f
    private var offerY = 0f
    private val offer = Runnable { offerActions() }

    /** Held still on the selection: it stays where it is and its actions show over it. */
    internal fun offerActions() {
        timer.removeCallbacks(offer)
        if (picked == null) return
        cancelDrag()
        offered = true
        marks.update()
    }

    /** The loop being drawn: page points of [strokePage], and the same on screen. */
    private var loop = FloatArray(256)
    private var loopSize = 0
    private val loopPath = Path()
    private var looping = false
    /** Where the pen started and is now while a rectangle is drawn, on screen. */
    private var rectX0 = 0f
    private var rectY0 = 0f
    private var rectX1 = 0f
    private var rectY1 = 0f
    /** The rectangle being drawn goes left: it takes what it touches. */
    private val touching get() = rectX1 < rectX0

    /**
     * The taken strokes while they are being dragged: drawn on their own, following the
     * pen or finger, over the notebook without them ([pages], the same list every frame,
     * so the kept pictures are drawn again once and not on every move).
     */
    private class Lift(val page: Int, val top: Float, val strokes: List<Stroke>, val pictures: List<Picture>, val pages: List<Page>,
                       val minX: Float, val maxX: Float, val minY: Float, val maxY: Float,
                       /** Resizing: the content's corner held, the one pulled (page points), the limits. */
                       val corner: Int, val ax: Float, val ay: Float, val cx: Float, val cy: Float,
                       val minK: Float, val maxK: Float,
                       /** Where each page starts down the notebook and its size, to see where a drop lands. */
                       val tops: List<Float>, val sizes: List<Pair<Float, Float>>,
                       /** The content's bounds when lifted, page points. */
                       val content: FloatArray)
    @Volatile private var lift: Lift? = null
    @Volatile private var liftX = 0f
    @Volatile private var liftY = 0f
    /** How many times as big, around the lift's held corner. */
    @Volatile private var liftK = 1f
    private var dragFromX = 0f
    private var dragFromY = 0f
    /** The finger moving the selection, or -1 (the pen moves it through [penId]). */
    private var dragFinger = -1

    /**
     * Dragging what the lasso took near an edge of the screen moves the page that way, so it can
     * go where is not in view. Only after it has stayed there [EDGE_WAIT_MS]: passing by an edge
     * does nothing. The deeper into the edge, the faster, up to [EDGE_SPEED].
     */
    private var dragAtX = 0f
    private var dragAtY = 0f
    /** When the drag got near an edge (uptime ms), 0 while it is not. */
    private var edgeSince = 0L
    private val edging = object : Runnable {
        override fun run() {
            if (lift == null || edgeSince == 0L) return
            if (SystemClock.uptimeMillis() - edgeSince >= EDGE_WAIT_MS) edgeStep()
            timer.postDelayed(this, FRAME_MS)
        }
    }

    /** How hard the point at [x], [y] pushes against the edges: -1 to 1 each way, 0 away from them. */
    private fun push(x: Float, y: Float): Pair<Float, Float> {
        val zone = EDGE * resources.displayMetrics.density
        fun along(v: Float, size: Float) = when {
            v < zone -> -((zone - v) / zone).coerceIn(0f, 1f)
            v > size - zone -> ((v - (size - zone)) / zone).coerceIn(0f, 1f)
            else -> 0f
        }
        return Pair(along(x, width.toFloat()), along(y, height.toFloat()))
    }

    private fun watchEdge(x: Float, y: Float) {
        dragAtX = x; dragAtY = y
        val (px, py) = push(x, y)
        val near = px != 0f || py != 0f
        if (near && edgeSince == 0L) {
            edgeSince = SystemClock.uptimeMillis()
            timer.postDelayed(edging, FRAME_MS)
        } else if (!near) {
            stopEdge()
        }
    }

    private fun stopEdge() {
        edgeSince = 0L
        timer.removeCallbacks(edging)
    }

    /** One frame of moving the page under the held selection, which keeps following the pen or finger. */
    private fun edgeStep() {
        val l = lift ?: return
        val (px, py) = push(dragAtX, dragAtY)
        val step = EDGE_SPEED * resources.displayMetrics.density * FRAME_MS / 1000f
        // Not past where the selection can go: the page would slide away from under it.
        val canX = l.corner >= 0 || (px < 0 && liftX > l.minX) || (px > 0 && liftX < l.maxX)
        val canY = l.corner >= 0 || (py < 0 && liftY > l.minY) || (py > 0 && liftY < l.maxY)
        val beforeX = offsetX; val beforeY = offsetY
        if (canX) offsetX -= px * step
        if (canY) offsetY -= py * step
        clamp()
        val movedX = offsetX - beforeX; val movedY = offsetY - beforeY
        if (movedX == 0f && movedY == 0f) return
        // The page moved under the pen: measure the drag from where its start is now.
        dragFromX += movedX; dragFromY += movedY
        dragTo(dragAtX, dragAtY)
    }

    /** Called on the main thread after the notebook changes. */
    var onChange: (() -> Unit)? = null

    /**
     * When set, told about once a second while the page is being redrawn: frames shown
     * in that second, the slowest one in milliseconds, and the screen's refresh rate.
     * Only the front-buffer display measures. On the main thread.
     */
    var onFluency: ((frames: Int, worstMs: Int, screenHz: Int) -> Unit)? = null

    /** Called when the pen touches the page, to put away whatever was open over it. */
    var onPenDown: (() -> Unit)? = null

    /**
     * Pulling past the last page with a finger far enough, holding it there for [PULL_HOLD_MS]
     * and letting go asks for a new page, so a scroll that overshoots never adds one. Whoever
     * listens adds it to the notebook and sets [document] again.
     */
    var onAddPage: (() -> Unit)? = null
    /** How far past the last page the finger has pulled the notebook, pixels; 0 when it has not. */
    @Volatile private var pull = 0f
    private val enough get() = PULL * resources.displayMetrics.density
    /** When the pull first got far enough (uptime ms), 0 while it is not. */
    private var pullSince = 0L
    /** How much of the hold is done, 0 to 1. */
    private fun held(now: Long = SystemClock.uptimeMillis()): Float =
        if (pullSince == 0L) 0f else ((now - pullSince).toFloat() / PULL_HOLD_MS).coerceIn(0f, 1f)

    /** While the finger holds a pull: the ring drawn again as it fills; nothing once it is full. */
    private val filling = object : Runnable {
        override fun run() {
            if (pullSince == 0L) return
            val done = held() >= 1f
            redraw()
            if (done) performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            else timer.postDelayed(this, FRAME_MS)
        }
    }

    private fun holdPull(far: Boolean) {
        if (far && pullSince == 0L) {
            pullSince = SystemClock.uptimeMillis()
            timer.postDelayed(filling, FRAME_MS)
        } else if (!far && pullSince != 0L) {
            pullSince = 0L
            timer.removeCallbacks(filling)
        }
    }

    /** Told the page in the middle of the screen whenever that changes. On the main thread. */
    var onPageShown: ((Int) -> Unit)? = null
    private var shownPage = -1

    /** The page in the middle of the screen. */
    val currentPage: Int
        get() {
            val pages = document?.pages ?: return 0
            if (scale == 0f) return 0
            return Render.pageAt(pages, (height / 2f - offsetY) / scale)
        }

    /** Brings [index]'s top to the top of the screen, at the zoom it has. */
    fun showPage(index: Int) {
        val pages = document?.pages ?: return
        if (index !in pages.indices || scale == 0f) return
        stopMotion()
        offsetY = MARGIN * resources.displayMetrics.density + chromeTop - Render.top(pages, index) * scale
        clamp()
        redraw()
    }

    /** Every change to what is shown comes through here: the display, and who wants to know the page. */
    private fun redraw() {
        display.redraw()
        marks.update()
        val now = currentPage
        if (now != shownPage) {
            shownPage = now
            onPageShown?.invoke(now)
        }
    }

    @Volatile var scale = 0f
        private set
    @Volatile var offsetX = 0f
        private set
    @Volatile var offsetY = 0f
        private set
    private var fit = 1f
    /**
     * The smallest the sheet stays: a whole page on the screen, and never less than [SMALLEST]
     * of the screen's width (upright, a page already fits at the full width). Pinched smaller,
     * it springs back to this.
     */
    private var smallest = 1f

    // The pen
    private var penId = -1
    private var builder: StrokeBuilder? = null

    /** A stroke tidied into a shape while the pen is still down: drawn with the notebook, added on lifting. */
    private class Held(val stroke: Stroke, val top: Float)
    @Volatile private var held: Held? = null
    private var holdX = 0f
    private var holdY = 0f
    private val timer = Handler(Looper.getMainLooper())
    private val hold = Runnable { tidy() }
    private var strokePage = 0
    private var strokeTop = 0f
    private var strokeStart = 0L
    private var rubbing = false
    private var rubbed = false
    private var lastX = 0f
    private var lastY = 0f
    private var beforeX = 0f
    private var beforeY = 0f
    private var count = 0

    // Fingers
    private val ignored = HashSet<Int>()
    private var gesture = false
    private var startScale = 0f
    private var startX = 0f
    private var startY = 0f
    private var startCx = 0f
    private var startCy = 0f
    private var startSpan = 0f
    private var tracker: VelocityTracker? = null
    private val scroller = OverScroller(context)
    private var settling: ValueAnimator? = null
    private val ring = Ring()

    /** Whether the eraser's circle is on screen (for the tests). */
    val ringShown: Boolean get() = ring.shown

    private val display: Display = if (lowLatency) FrontBuffer() else Buffered()
    private val marks = Marks()
    /** What can be done with what the lasso took, floating over it. */
    val actions: View = Ui.row(context).apply {
        Ui.float(this, 22f)
        val d = resources.displayMetrics.density
        setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt())
        for ((label, color, action) in listOf(
            Triple(Strings.COPY, Ui.TEXT) { copySelection() },
            Triple(Strings.CUT, Ui.TEXT) { copySelection(); deleteSelection() },
            Triple(Strings.DELETE, Ui.RED) { deleteSelection() })) {
            addView(Ui.text(context, label, 15f, color, bold = true).apply {
                setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), (12 * d).toInt())
                setOnClickListener { action() }
            })
        }
        visibility = GONE
    }

    /** "Pegar", over the page while there is something copied and the lasso is in hand. */
    val pasteChip: View = Ui.row(context).apply {
        val d = resources.displayMetrics.density
        background = Ui.rounded(Ui.ACTION, 22f, context)
        setPadding((18 * d).toInt(), (10 * d).toInt(), (22 * d).toInt(), (10 * d).toInt())
        elevation = 8 * d
        gravity = Gravity.CENTER_VERTICAL
        addView(View(context).apply { background = Icons.drawable("paste", Ui.BG) },
            android.widget.LinearLayout.LayoutParams((20 * d).toInt(), (20 * d).toInt()))
        addView(Ui.text(context, Strings.PASTE, 16f, Ui.BG, bold = true).apply { setPadding((10 * d).toInt(), 0, 0, 0) })
        setOnClickListener { paste() }
        visibility = GONE
    }

    /**
     * Holding a finger still on the page for [PRESS_MS] offers "Pegar" right there, when
     * [canPaste] says there is something to paste; tapping it hands [onPasteAt] that point, in
     * pixels. Anything else that touches the page puts it away.
     */
    var canPaste: (() -> Boolean)? = null
    var onPasteAt: ((x: Float, y: Float) -> Unit)? = null
    private var pressX = 0f
    private var pressY = 0f
    private var pressing = false
    private val press = Runnable { offerPaste() }

    val pasteHere: View = Ui.row(context).apply {
        val d = resources.displayMetrics.density
        background = Ui.rounded(Ui.ACTION, 22f, context)
        setPadding((18 * d).toInt(), (10 * d).toInt(), (22 * d).toInt(), (10 * d).toInt())
        elevation = 8 * d
        gravity = Gravity.CENTER_VERTICAL
        addView(View(context).apply { background = Icons.drawable("paste", Ui.BG) },
            android.widget.LinearLayout.LayoutParams((20 * d).toInt(), (20 * d).toInt()))
        addView(Ui.text(context, Strings.PASTE, 16f, Ui.BG, bold = true).apply { setPadding((10 * d).toInt(), 0, 0, 0) })
        setOnClickListener {
            visibility = GONE
            onPasteAt?.invoke(pressX, pressY)
        }
        visibility = GONE
    }

    private fun startPress(x: Float, y: Float) {
        pressX = x; pressY = y
        pressing = true
        timer.postDelayed(press, PRESS_MS)
    }

    private fun cancelPress() {
        if (!pressing) return
        pressing = false
        timer.removeCallbacks(press)
    }

    /** The finger stayed: the page goes back to where it was under it and "Pegar" shows above it. */
    private fun offerPaste() {
        pressing = false
        if (canPaste?.invoke() != true) return
        if (gesture) {
            scale = startScale; offsetX = startX; offsetY = startY
            gesture = false
            redraw()
        }
        val d = resources.displayMetrics.density
        val chip = pasteHere
        chip.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val w = chip.measuredWidth.toFloat(); val h = chip.measuredHeight.toFloat()
        // Above the finger so the hand does not cover it; below it when there is no room.
        val above = pressY - h - 28f * d
        chip.translationX = (pressX - w / 2).coerceIn(8f * d, maxOf(8f * d, width - w - 8f * d))
        chip.translationY = if (above >= 8f * d) above else pressY + 28f * d
        chip.visibility = VISIBLE
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    init {
        background = Ui.desk(context)
        addView(display.view, LayoutParams(-1, -1))
        addView(ring, LayoutParams(-1, -1))
        addView(marks, LayoutParams(-1, -1))
        addView(actions, LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        addView(pasteChip, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = (20 * resources.displayMetrics.density).toInt()
        })
        addView(pasteHere, LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
    }

    /**
     * Pixels on the left and top taken by the tools floating over the page (2026-12-03): at
     * the whole-sheet zoom the sheet sits beside and below them; zoomed in, it goes under.
     */
    var chromeLeft = 0f
        private set
    var chromeTop = 0f
        private set

    fun chrome(left: Float, top: Float) {
        if (left == chromeLeft && top == chromeTop) return
        chromeLeft = left; chromeTop = top
        if (width > 0 && height > 0) onSizeChanged(width, height, width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val margin = MARGIN * resources.displayMetrics.density
        val pageWidth = document?.pages?.firstOrNull()?.width ?: cuaderno.core.Page.A4_WIDTH
        val wasFit = scale == 0f || scale == fit
        fit = (w - 2 * margin - chromeLeft) / pageWidth
        val pageHeight = document?.pages?.firstOrNull()?.height ?: cuaderno.core.Page.A4_HEIGHT
        smallest = minOf(fit * SMALLEST, (h - 2 * margin) / pageHeight).coerceIn(fit * 0.3f, fit)
        if (wasFit) {
            // The sheet as wide as the screen, like paper on a desk.
            scale = fit
            if (oldw <= 0 || offsetY == margin) offsetY = margin + chromeTop
        }
        clamp()
        redraw()
    }

    // --- input ------------------------------------------------------------------

    /** A touch that began on the selection's actions or "Pegar": theirs until it lifts, so the tap lands. */
    private var onActions = false

    private fun over(view: View, event: MotionEvent) = view.visibility == VISIBLE &&
        event.x >= view.x && event.x <= view.x + view.width && event.y >= view.y && event.y <= view.y + view.height

    /** Everything is the page's, except a touch that lands on the selection's actions or "Pegar". */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            onActions = penId == -1 && (over(actions, event) || over(pasteChip, event) || over(pasteHere, event))
        }
        return !onActions
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        // Touching the page stops it where it is, and puts away a "Pegar" offered there.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            stopMotion()
            pasteHere.visibility = GONE
        }
        if (event.actionMasked != MotionEvent.ACTION_DOWN && event.actionMasked != MotionEvent.ACTION_MOVE) cancelPress()
        if (penId == -1 && !isPen(event, index)) {
            if (tracker == null) tracker = VelocityTracker.obtain()
            tracker?.addMovement(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (isPen(event, index)) {
                    if (penId != -1) return true
                    // A finger was moving the selection: the palm again. Put it back.
                    if (dragFinger != -1) {
                        dragFinger = -1
                        cancelDrag()
                    }
                    // A finger was moving the page: that was the palm landing first. Put the page back.
                    if (gesture) {
                        scale = startScale; offsetX = startX; offsetY = startY
                        pull = 0f
                        holdPull(false)
                        gesture = false
                        redraw()
                    }
                    for (i in 0 until event.pointerCount) if (i != index) ignored.add(event.getPointerId(i))
                    penId = event.getPointerId(index)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    // Deliver every sample as it happens instead of once per frame.
                    requestUnbufferedDispatch(event)
                    val rub = erasing || event.getToolType(index) == MotionEvent.TOOL_TYPE_ERASER ||
                        (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
                    penDown(event.getX(index), event.getY(index), rub, event.eventTime,
                        event.getPressure(index), event.getAxisValue(MotionEvent.AXIS_TILT, index), event.getOrientation(index))
                } else {
                    // A finger that lands while the pen writes is the hand: ignored until it lifts.
                    if (penId != -1) ignored.add(event.getPointerId(index))
                    if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) tapId = -1
                    tapId = if (event.actionMasked == MotionEvent.ACTION_DOWN && penId == -1) event.getPointerId(index) else -1
                    tapX = event.x; tapY = event.y; tapAt = event.eventTime
                    if (event.actionMasked == MotionEvent.ACTION_DOWN && penId == -1 &&
                        (handleAt(event.x, event.y) >= 0 || onSelection(event.x, event.y))) {
                        // One finger on what the lasso took moves it, or by a corner resizes it.
                        dragFinger = event.getPointerId(index)
                        startDrag(event.x, event.y, handleAt(event.x, event.y))
                        return true
                    }
                    if (dragFinger != -1) {
                        // A second finger: zooming, not moving the selection. It stays where it got to.
                        dragFinger = -1
                        drop()
                    }
                    rebase(event, -1)
                    // One finger down and nothing else: held still, it offers "Pegar".
                    if (event.actionMasked == MotionEvent.ACTION_DOWN && penId == -1) startPress(event.x, event.y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (penId != -1) {
                    val i = event.findPointerIndex(penId)
                    if (i < 0) return true
                    for (h in 0 until event.historySize) {
                        penMove(event.getHistoricalX(i, h), event.getHistoricalY(i, h), event.getHistoricalEventTime(h),
                            event.getHistoricalPressure(i, h), event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h),
                            event.getHistoricalOrientation(i, h))
                    }
                    penMove(event.getX(i), event.getY(i), event.eventTime, event.getPressure(i),
                        event.getAxisValue(MotionEvent.AXIS_TILT, i), event.getOrientation(i))
                } else if (dragFinger != -1) {
                    val i = event.findPointerIndex(dragFinger)
                    if (i >= 0) dragTo(event.getX(i), event.getY(i))
                } else {
                    if (tapId != -1 && hypot(event.x - tapX, event.y - tapY) > ViewConfiguration.get(context).scaledTouchSlop) tapId = -1
                    if (pressing && hypot(event.x - pressX, event.y - pressY) > ViewConfiguration.get(context).scaledTouchSlop) cancelPress()
                    fingers(event)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = event.getPointerId(index)
                if (id == penId) {
                    penUp()
                    penId = -1
                }
                if (id == dragFinger) {
                    dragFinger = -1
                    drop()
                } else if (id == tapId && event.actionMasked == MotionEvent.ACTION_UP && event.eventTime - tapAt <= TAP_MS &&
                    hypot(event.x - tapX, event.y - tapY) <= ViewConfiguration.get(context).scaledTouchSlop) {
                    // Put the page back exactly: a tap is not a scroll.
                    tapPicture(event.x, event.y)
                }
                if (id == tapId) tapId = -1
                ignored.remove(id)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    ignored.clear()
                    if (gesture) release()
                    gesture = false
                    tracker?.recycle()
                    tracker = null
                } else {
                    rebase(event, index)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                tapId = -1
                if (penId != -1) penCancel()
                if (dragFinger != -1) { dragFinger = -1; cancelDrag() }
                if (pull > 0f) { pull = 0f; holdPull(false); clamp(); redraw() }
                penId = -1
                ignored.clear()
                if (gesture) release()
                gesture = false
                tracker?.recycle()
                tracker = null
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        timer.removeCallbacks(hold)
        timer.removeCallbacks(offer)
        holdPull(false)
        stopEdge()
        cancelPress()
        stopMotion()
    }

    override fun onInterceptHoverEvent(event: MotionEvent) = true

    /** The pen near the page with the eraser on shows where it would rub out. */
    override fun onHoverEvent(event: MotionEvent): Boolean {
        val rub = isPen(event, 0) && (erasing || event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER ||
            (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0)
        if (rub && event.actionMasked != MotionEvent.ACTION_HOVER_EXIT) ring.show(event.x, event.y) else ring.hide()
        return true
    }

    private fun isPen(event: MotionEvent, index: Int): Boolean {
        val tool = event.getToolType(index)
        return tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER
    }

    // --- the pen (also the entry points the tests use; x and y in pixels) ----------------

    fun penDown(x: Float, y: Float, rub: Boolean = erasing, timeMs: Long = 0, pressure: Float = 0.5f,
                tilt: Float = 0f, orientation: Float = 0f) {
        val doc = document ?: return
        onPenDown?.invoke()
        val pages = doc.pages
        strokePage = Render.pageAt(pages, (y - offsetY) / scale)
        strokeTop = Render.top(pages, strokePage)
        rubbing = rub
        rubbed = false
        if (rub) {
            rubAt(x, y)
            return
        }
        if (lassoing && tappedFrom && handleAt(x, y) < 0 && !onSelection(x, y)) {
            // A picture a finger took, the pen elsewhere: back to writing, and this stroke counts.
            lassoing = false
            onSelect?.invoke()
        }
        if (lassoing) {
            val corner = handleAt(x, y)
            if (corner >= 0 || onSelection(x, y)) {
                startDrag(x, y, corner)
            } else {
                deselect()
                looping = true
                loopSize = 0
                loopPath.rewind()
                loopPath.moveTo(x, y)
                addLoop(x, y)
                rectX0 = x; rectY0 = y; rectX1 = x; rectY1 = y
                marks.update()
            }
            return
        }
        strokeStart = timeMs
        builder = StrokeBuilder(tool, color, widthPt).also {
            it.add(pageX(x), pageY(y), pressure, 0f, tilt, orientation)
        }
        count = 1
        lastX = x; lastY = y
        held = null
        holdX = x; holdY = y
        timer.removeCallbacks(hold)
        timer.postDelayed(hold, HOLD_MS)
        display.add(Piece(liveColor(), widthPt * scale, x, y, x, y, x, y, line = true, alpha = liveAlpha()))
    }

    // The stroke in progress is drawn opaque, piece by piece; a highlighter's whole layer is
    // then shown see-through. See-through pieces would darken where each one overlaps the last.
    private fun liveColor() = if (tool == Tool.HIGHLIGHTER) color else Render.shown(color, darkPaper)
    private fun liveAlpha() = if (tool == Tool.HIGHLIGHTER) Render.highlightAlpha(darkPaper) else 1f

    fun penMove(x: Float, y: Float, timeMs: Long = 0, pressure: Float = 0.5f, tilt: Float = 0f, orientation: Float = 0f) {
        if (rubbing) {
            rubAt(x, y)
            return
        }
        if (lift != null) {
            dragTo(x, y)
            return
        }
        if (looping) {
            if (rectangle) {
                rectX1 = x; rectY1 = y
            } else {
                loopPath.lineTo(x, y)
                addLoop(x, y)
            }
            marks.update()
            return
        }
        val stroke = builder ?: return
        if (x == lastX && y == lastY) return
        held?.let {
            // A line already straightened follows the pen by its end; a circle stays.
            if (it.stroke.size == 2) {
                held = Held(Shapes.segment(it.stroke, it.stroke.x(0), it.stroke.y(0), pageX(x), pageY(y)), it.top)
                lastX = x; lastY = y
                redraw()
            }
            return
        }
        // Still means within a few pixels of where it stopped: a held pen trembles.
        if (hypot(x - holdX, y - holdY) > HOLD_SLOP * resources.displayMetrics.density) {
            holdX = x; holdY = y
            timer.removeCallbacks(hold)
            timer.postDelayed(hold, HOLD_MS)
        }
        stroke.add(pageX(x), pageY(y), pressure, (timeMs - strokeStart).toFloat(), tilt, orientation)
        // The curve between the midpoints around the previous sample: the same shape Render draws later.
        val fromX = if (count == 1) lastX else (beforeX + lastX) / 2
        val fromY = if (count == 1) lastY else (beforeY + lastY) / 2
        display.add(Piece(liveColor(), widthPt * scale, fromX, fromY, lastX, lastY, (lastX + x) / 2, (lastY + y) / 2, line = false, alpha = liveAlpha()))
        beforeX = lastX; beforeY = lastY
        lastX = x; lastY = y
        count++
    }

    fun penUp() {
        val stroke = builder
        builder = null
        ring.hide()
        timer.removeCallbacks(hold)
        val shape = held?.stroke
        held = null
        if (lift != null) {
            drop()
            return
        }
        if (looping) {
            looping = false
            take()
            return
        }
        if (rubbing || stroke == null) {
            rubbing = false
            return
        }
        document?.add(strokePage, shape ?: stroke.build())
        redraw()
        onChange?.invoke()
    }

    private fun penCancel() {
        rubbing = false
        if (looping) { looping = false; marks.update() }
        if (lift != null) cancelDrag()
        ring.hide()
        timer.removeCallbacks(hold)
        held = null
        if (builder != null) {
            builder = null
            redraw()
        }
    }

    /** The pen has been still, down, for [HOLD_MS]: if the stroke is a line or a circle, show it clean. */
    private fun tidy() {
        val stroke = builder ?: return
        if (rubbing || held != null) return
        val shape = Shapes.tidy(stroke.build()) ?: return
        held = Held(shape, strokeTop)
        redraw()   // hides the hand-drawn stroke in the front layer and draws the shape
    }

    private fun rubAt(x: Float, y: Float) {
        ring.show(x, y)
        val doc = document ?: return
        val reach = RUB * resources.displayMetrics.density / scale
        if (!doc.erase(strokePage, pageX(x), pageY(y), reach, merge = rubbed)) return
        rubbed = true
        redraw()
        onChange?.invoke()
    }

    // --- the lasso -------------------------------------------------------------------

    private fun addLoop(x: Float, y: Float) {
        if (loopSize + 2 > loop.size) loop = loop.copyOf(loop.size * 2)
        loop[loopSize++] = pageX(x)
        loop[loopSize++] = pageY(y)
    }

    /** The loop is closed: take what is mostly inside it on its page. */
    private fun take() {
        val page = document?.pages?.getOrNull(strokePage)
        val touch = rectangle && touching
        val which = when {
            page == null -> Selection(emptyList())
            rectangle -> {
                val l = pageX(minOf(rectX0, rectX1)); val r = pageX(maxOf(rectX0, rectX1))
                val t = pageY(minOf(rectY0, rectY1)); val b = pageY(maxOf(rectY0, rectY1))
                if (touch) Selection(Lasso.touching(page.strokes, l, t, r, b), Lasso.touchingPictures(page.pictures, l, t, r, b))
                else Lasso.rectangle(l, t, r, b).let { Selection(Lasso.select(page.strokes, it), Lasso.selectPictures(page.pictures, it)) }
            }
            else -> loop.copyOf(loopSize).let { Selection(Lasso.select(page.strokes, it), Lasso.selectPictures(page.pictures, it)) }
        }
        picked = if (which.isEmpty) null else Picked(strokePage, which, touch)
        marks.update()
        onSelect?.invoke()
    }

    /** Lets go of what the lasso took. True if something was taken. */
    fun deselect(): Boolean {
        val had = picked != null || looping
        picked = null
        looping = false
        if (lift != null) cancelDrag()
        if (had) {
            marks.update()
            onSelect?.invoke()
        }
        return had
    }

    /** What was taken, ink and highlighter as they are on the page. */
    private fun taken(): List<Stroke> {
        val p = picked ?: return emptyList()
        val strokes = document?.pages?.getOrNull(p.page)?.strokes ?: return emptyList()
        return p.which.strokes.mapNotNull { strokes.getOrNull(it) }
    }

    /** The pictures taken, as they are on the page. */
    private fun takenPictures(): List<Picture> {
        val p = picked ?: return emptyList()
        val pictures = document?.pages?.getOrNull(p.page)?.pictures ?: return emptyList()
        return p.which.pictures.mapNotNull { pictures.getOrNull(it) }
    }

    /** The colour of what was taken, if its ink is all one colour (the highlighter when there is no ink). */
    val selectionColor: Int?
        get() {
            val strokes = taken()
            val ink = strokes.filter { it.tool == Tool.PEN }.ifEmpty { strokes }
            return ink.map { it.color }.distinct().singleOrNull()
        }

    /**
     * Gives what was taken [color]: its ink, or its highlighter when there is no ink (the
     * pen's colours on a highlighter would read as ink). One undo. False if nothing is taken.
     */
    fun recolor(color: Int): Boolean {
        val p = picked ?: return false
        val strokes = document?.pages?.getOrNull(p.page)?.strokes ?: return false
        val inkOnly = p.which.strokes.filter { strokes.getOrNull(it)?.tool == Tool.PEN }
        document?.recolor(p.page, inkOnly.ifEmpty { p.which.strokes }, color)
        redraw()
        onChange?.invoke()
        onSelect?.invoke()
        return true
    }

    /** The content's bounds (strokes and their width, pictures), page points, before any drag. */
    private fun content(): FloatArray? {
        val strokes = taken()
        val pictures = takenPictures()
        return if (strokes.isEmpty() && pictures.isEmpty()) null else Lasso.bounds(strokes, pictures)
    }

    /** The box on screen, following a drag or a resize. */
    private fun screenBox(out: RectF): Boolean {
        val p = picked ?: return false
        val b = content() ?: return false
        val pages = document?.pages ?: return false
        val top = Render.top(pages, p.page)
        val l = lift
        var x0 = b[0]; var y0 = b[1]; var x1 = b[2]; var y1 = b[3]
        if (l != null) {
            val k = liftK
            x0 = l.ax + (x0 - l.ax) * k + liftX; x1 = l.ax + (x1 - l.ax) * k + liftX
            y0 = l.ay + (y0 - l.ay) * k + liftY; y1 = l.ay + (y1 - l.ay) * k + liftY
        }
        val pad = BOX_PAD
        out.set(offsetX + (x0 - pad) * scale, offsetY + (top + y0 - pad) * scale,
            offsetX + (x1 + pad) * scale, offsetY + (top + y1 + pad) * scale)
        return true
    }

    /** The corner handle under a point on screen: 0 top-left, 1 top-right, 2 bottom-left, 3 bottom-right; -1 none. */
    private fun handleAt(x: Float, y: Float): Int {
        if (!screenBox(hit)) return -1
        val reach = HANDLE_HIT * resources.displayMetrics.density
        val corners = listOf(hit.left to hit.top, hit.right to hit.top, hit.left to hit.bottom, hit.right to hit.bottom)
        var best = -1
        var nearest = reach
        for ((n, c) in corners.withIndex()) {
            val d = hypot(x - c.first, y - c.second)
            if (d <= nearest) { nearest = d; best = n }
        }
        return best
    }

    private val hit = RectF()

    /** Whether a point on screen is on what was taken (its box, a little wider for a finger). */
    private fun onSelection(x: Float, y: Float): Boolean {
        if (!screenBox(hit)) return false
        val slop = HIT * resources.displayMetrics.density
        hit.inset(-slop, -slop)
        return hit.contains(x, y)
    }

    /** Lifts what was taken to drag it from [x], [y], or to resize it by [corner] (see [handleAt]; -1 moves). */
    private fun startDrag(x: Float, y: Float, corner: Int = -1) {
        val p = picked ?: return
        val pages = document?.pages ?: return
        val page = pages.getOrNull(p.page) ?: return
        val c = content() ?: return
        val set = p.which.strokes.toHashSet()
        val pics = p.which.pictures.toHashSet()
        val without = pages.mapIndexed { i, pg ->
            if (i == p.page) pg.with(pg.strokes.filterIndexed { k, _ -> k !in set }, pg.pictures.filterIndexed { k, _ -> k !in pics }) else pg
        }
        dragFromX = x; dragFromY = y
        liftX = 0f; liftY = 0f; liftK = 1f
        // The pulled corner and the opposite one, held.
        val right = corner == 1 || corner == 3
        val bottom = corner == 2 || corner == 3
        val cx = if (right) c[2] else c[0]; val cy = if (bottom) c[3] else c[1]
        val ax = if (right) c[0] else c[2]; val ay = if (bottom) c[1] else c[3]
        val w = c[2] - c[0]; val h = c[3] - c[1]
        // Not smaller than a few points, and not out of the sheet.
        val minK = (MIN_SIZE / maxOf(w, h, 0.01f)).coerceAtMost(1f)
        val maxK = minOf(
            if (w > 0f) (if (right) page.width - ax else ax) / w else Float.MAX_VALUE,
            if (h > 0f) (if (bottom) page.height - ay else ay) / h else Float.MAX_VALUE).coerceAtLeast(1f)
        // The ink may go right up to the sheet's edge (the box past it) and down or up to
        // other pages; where it is dropped decides the page (Lasso.land, 2026-12-03).
        val top = Render.top(pages, p.page)
        val tops = pages.indices.map { Render.top(pages, it) }
        lift = Lift(p.page, top, taken(), takenPictures(), without,
            minOf(0f, -c[0]), maxOf(0f, page.width - c[2]), minOf(0f, -top - c[1]), maxOf(0f, Render.height(pages) - top - c[3]),
            corner, ax, ay, cx, cy, minK, maxK, tops, pages.map { it.width to it.height }, c)
        offered = false
        offerX = x; offerY = y
        timer.removeCallbacks(offer)
        timer.postDelayed(offer, PRESS_MS)
        actions.visibility = GONE
        redraw()
    }

    private fun dragTo(x: Float, y: Float) {
        val l = lift ?: return
        if (hypot(x - offerX, y - offerY) > ViewConfiguration.get(context).scaledTouchSlop) timer.removeCallbacks(offer)
        watchEdge(x, y)
        val dx = (x - dragFromX) / scale
        val dy = (y - dragFromY) / scale
        if (l.corner < 0) {
            liftX = dx.coerceIn(l.minX, l.maxX)
            liftY = dy.coerceIn(l.minY, l.maxY)
        } else {
            // Same proportions: how far along its diagonal the pulled corner went.
            val vx = l.cx - l.ax; val vy = l.cy - l.ay
            val length = vx * vx + vy * vy
            liftK = if (length == 0f) 1f else (((vx + dx) * vx + (vy + dy) * vy) / length).coerceIn(l.minK, l.maxK)
        }
        redraw()
    }

    private val landingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** While dragging toward another page, that sheet outlined: dropping there carries it over. */
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Ui.MUTED }

    /**
     * Dark paper is the desk's colour: a faint line where each sheet on screen ends. Drawn here,
     * once over the tiles, not into them (pieced together it would come out a pixel apart).
     */
    private fun edges(canvas: Canvas, pages: List<Page>, x: Float, y: Float, s: Float, height: Int) {
        edgePaint.strokeWidth = resources.displayMetrics.density
        var top = 0f
        for (page in pages) {
            val t = y + top * s
            val b = t + page.height * s
            if (b >= 0f && t <= height) canvas.drawRect(x, t, x + page.width * s, b, edgePaint)
            top += page.height + Render.GAP
        }
    }

    private fun landingSheet(canvas: Canvas, l: Lift, color: Int) {
        if (l.corner >= 0) return
        val to = Lasso.land(l.tops, l.sizes, l.page, l.content, liftX, liftY).page
        if (to == l.page) return
        landingPaint.color = color
        landingPaint.strokeWidth = 3f * resources.displayMetrics.density
        val (w, h) = l.sizes[to]
        val top = offsetY + l.tops[to] * scale
        canvas.drawRect(offsetX, top, offsetX + w * scale, top + h * scale, landingPaint)
    }

    /** Leaves the dragged strokes where they are now: one undo step. */
    private fun drop() {
        stopEdge()
        timer.removeCallbacks(offer)
        val l = lift ?: return
        val p = picked
        val dx = liftX; val dy = liftY; val k = liftK
        lift = null
        val c = l.content
        if (p != null && l.corner < 0 && (dx != 0f || dy != 0f)) {
            val land = Lasso.land(l.tops, l.sizes, l.page, c, dx, dy)
            if (land.page == l.page) document?.move(l.page, p.which, land.dx, land.dy)
            else document?.carry(l.page, p.which, land.page, land.dx, land.dy)?.let { picked = Picked(land.page, it, p.touch) }
            onChange?.invoke()
        }
        if (p != null && l.corner >= 0 && k != 1f) {
            document?.scale(l.page, p.which, l.ax, l.ay, k)
            onChange?.invoke()
        }
        redraw()
    }

    /**
     * A finger's short tap: takes the picture under it (the top one), to move and size with
     * the finger or the pen. A tap away from what is taken lets go of it. A finger
     * resting longer, like a palm, takes nothing (2026-12-01).
     */
    private fun tapPicture(x: Float, y: Float) {
        // Something taken and the tap away from it: let go, as the pen does (2026-12-05).
        if (picked != null && handleAt(x, y) < 0 && !onSelection(x, y)) {
            deselect()
            if (tappedFrom) { lassoing = false; onSelect?.invoke() }
            return
        }
        val pages = document?.pages ?: return
        if (scale == 0f) return
        val n = Render.pageAt(pages, (y - offsetY) / scale)
        val page = pages.getOrNull(n) ?: return
        val px = (x - offsetX) / scale
        val py = (y - offsetY) / scale - Render.top(pages, n)
        val index = page.pictures.indexOfLast { px >= it.x && px <= it.x + it.width && py >= it.y && py <= it.y + it.height }
        if (index < 0) {
            if (tappedFrom) { lassoing = false; onSelect?.invoke() }
            return
        }
        val current = picked
        if (current != null && current.page == n && index in current.which.pictures) return
        val from = tappedFrom || !lassoing
        lassoing = true
        tappedFrom = from
        picked = Picked(n, Selection(emptyList(), listOf(index)))
        marks.update()
        onSelect?.invoke()
    }

    /**
     * Puts a picture of [w] x [h] pixels in the middle of what is in view, no wider than most of
     * the sheet, taken (with the lasso in hand) so it can be moved and sized like ink. One undo.
     */
    fun insertPicture(name: String, bytes: ByteArray, w: Int, h: Int, atX: Float = width / 2f, atY: Float = height / 2f) {
        val doc = document ?: return
        if (scale == 0f || w <= 0 || h <= 0) return
        val pages = doc.pages
        val n = Render.pageAt(pages, (atY - offsetY) / scale)
        val page = pages[n]
        val top = Render.top(pages, n)
        val pad = BOX_PAD
        // Most of the sheet's width, and no taller than the part of it in view.
        val k = minOf((page.width - 2 * pad) * 0.7f / w, (height / scale) * 0.6f / h, (page.height - 2 * pad) / h)
        val pw = w * k
        val ph = h * k
        val cx = (atX - offsetX) / scale
        val cy = (atY - offsetY) / scale - top
        val x = (cx - pw / 2).coerceIn(pad, maxOf(pad, page.width - pad - pw))
        val y = (cy - ph / 2).coerceIn(pad, maxOf(pad, page.height - pad - ph))
        val index = doc.insert(n, Picture(name, bytes, x, y, pw, ph))
        lassoing = true
        picked = Picked(n, Selection(emptyList(), listOf(index)))
        redraw()
        onChange?.invoke()
        onSelect?.invoke()
    }

    private fun copySelection() {
        Clipboard.clip = Clip.of(taken(), takenPictures())
        Clipboard.systemStamp = com.cuaderno.app.Pasted.stamp(context)
        // Done: the actions go away; the selection stays (2026-12-05).
        offered = false
        marks.update()
    }

    /**
     * What was copied, in the middle of what is in view on the page there, taken so it can be
     * dragged into place. Then "Pegar" goes away (until something else is copied).
     */
    fun paste(atX: Float = width / 2f, atY: Float = height / 2f) {
        val clip = Clipboard.clip ?: return
        val doc = document ?: return
        val pages = doc.pages
        if (scale == 0f) return
        val n = Render.pageAt(pages, (atY - offsetY) / scale)
        val page = pages[n]
        val top = Render.top(pages, n)
        val cx = (atX - offsetX) / scale
        val cy = (atY - offsetY) / scale - top
        val pad = BOX_PAD
        val x = (cx - clip.width / 2).coerceIn(pad, maxOf(pad, page.width - pad - clip.width))
        val y = (cy - clip.height / 2).coerceIn(pad, maxOf(pad, page.height - pad - clip.height))
        val which = doc.paste(n, clip.at(x, y), clip.picturesAt(x, y))
        Clipboard.clip = null
        picked = Picked(n, which)
        redraw()
        onChange?.invoke()
        onSelect?.invoke()
    }

    /** The drag was the palm: everything back where it was. */
    private fun cancelDrag() {
        stopEdge()
        timer.removeCallbacks(offer)
        if (lift == null) return
        lift = null
        redraw()
    }

    private fun deleteSelection() {
        val p = picked ?: return
        deselect()
        document?.remove(p.page, p.which)
        redraw()
        onChange?.invoke()
    }

    private fun pageX(x: Float) = (x - offsetX) / scale
    private fun pageY(y: Float) = (y - offsetY) / scale - strokeTop

    // --- fingers: move and zoom ------------------------------------------------------

    /** Where the fingers are, leaving out the pen, ignored ones and the one lifting ([leaving]). */
    private fun measure(event: MotionEvent, leaving: Int): Int {
        var n = 0
        var sx = 0f
        var sy = 0f
        var ax = 0f; var ay = 0f; var bx = 0f; var by = 0f
        for (i in 0 until event.pointerCount) {
            if (i == leaving || isPen(event, i) || event.getPointerId(i) in ignored) continue
            if (n == 0) { ax = event.getX(i); ay = event.getY(i) }
            if (n == 1) { bx = event.getX(i); by = event.getY(i) }
            if (n < 2) { sx += event.getX(i); sy += event.getY(i) }
            n++
        }
        if (n == 0) return 0
        val used = minOf(n, 2)
        cx = sx / used; cy = sy / used
        span = if (used == 2) hypot(bx - ax, by - ay) else 0f
        return used
    }
    private var cx = 0f
    private var cy = 0f
    private var span = 0f

    /** The set of fingers changed: measure from here on. */
    private fun rebase(event: MotionEvent, leaving: Int) {
        if (penId != -1 || measure(event, leaving) == 0) {
            gesture = false
            return
        }
        gesture = true
        startScale = scale; startX = offsetX; startY = offsetY
        startCx = cx; startCy = cy; startSpan = span
    }

    private fun fingers(event: MotionEvent) {
        if (!gesture) return
        val used = measure(event, -1)
        if (used == 0) return
        val next = if (span > 0f && startSpan > 0f) (startScale * span / startSpan).coerceIn(smallest * ELASTIC_ZOOM, fit * MAX_ZOOM)
            else startScale
        // The point of the notebook under the fingers stays under them.
        offsetX = cx - (startCx - startX) * next / startScale
        offsetY = cy - (startCy - startY) * next / startScale
        scale = next
        val bottom = rangeY(next).first
        if (used == 1 && next >= smallest && offsetY < bottom) {
            // Past the last page: the notebook follows at half the finger, and not much further than enough.
            pull = ((bottom - offsetY) * 0.5f).coerceAtMost(enough * 1.3f)
            clamp()
            offsetY = bottom - pull
            // Held a little short of enough still counts: a hand is never perfectly still.
            holdPull(pull >= enough * (if (pullSince == 0L) 1f else 0.85f))
        } else {
            pull = 0f
            holdPull(false)
            clamp()
        }
        redraw()
    }

    /** The finger let go of a pull past the last page: a new page if it went far enough, back otherwise. */
    private fun letGo() {
        val from = pull
        val fromY = offsetY
        val add = held() >= 1f && onAddPage != null
        holdPull(false)
        if (add) onAddPage?.invoke()
        pull = 0f
        val pages = document?.pages ?: return
        // To the new page's top, or back to the end of the notebook.
        val toY = if (add) (MARGIN * resources.displayMetrics.density + chromeTop - Render.top(pages, pages.size - 1) * scale)
            .coerceIn(rangeY(scale).first, rangeY(scale).second) else rangeY(scale).first
        settling = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (add) 320 else 200
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                if (!add) pull = from * (1 - t)
                offsetY = fromY + (toY - fromY) * t
                redraw()
            }
            start()
        }
    }

    /** Moves the notebook by pixels; what a one-finger drag does. */
    fun scrollBy(dx: Float, dy: Float) {
        offsetX += dx; offsetY += dy
        clamp()
        redraw()
    }

    /** The fingers let go: a sheet pinched smaller than the screen springs back; otherwise the page coasts. */
    private fun release() {
        if (pull > 0f) {
            letGo()
            return
        }
        if (scale < smallest) {
            settle()
            return
        }
        val t = tracker ?: return
        t.computeCurrentVelocity(1000, ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat())
        val vx = t.xVelocity
        val vy = t.yVelocity
        if (hypot(vx, vy) < ViewConfiguration.get(context).scaledMinimumFlingVelocity) return
        val x = rangeX(scale)
        val y = rangeY(scale)
        scroller.fling(offsetX.toInt(), offsetY.toInt(), vx.toInt(), vy.toInt(),
            x.first.toInt(), x.second.toInt(), y.first.toInt(), y.second.toInt())
        Choreographer.getInstance().postFrameCallback(coast)
    }

    /** One step per screen frame while the page coasts; nothing runs once it has stopped. */
    private val coast = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!scroller.computeScrollOffset()) return
            offsetX = scroller.currX.toFloat()
            offsetY = scroller.currY.toFloat()
            redraw()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** Back to the smallest the sheet stays, keeping what is in the middle of the screen there. */
    private fun settle() {
        val fromScale = scale
        val fromX = offsetX
        val fromY = offsetY
        val to = smallest
        val toY = (height / 2f - (height / 2f - fromY) * to / fromScale)
            .coerceIn(rangeY(to).first, rangeY(to).second)
        val toX = rangeX(to).second
        settling = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                scale = fromScale + (to - fromScale) * t
                offsetX = fromX + (toX - fromX) * t
                offsetY = fromY + (toY - fromY) * t
                redraw()
            }
            start()
        }
    }

    private fun stopMotion() {
        scroller.forceFinished(true)
        Choreographer.getInstance().removeFrameCallback(coast)
        settling?.let {
            it.cancel()
            settling = null
            // Caught half way back: finish it at once rather than leave the sheet small or pulled.
            if (scale < smallest || pull > 0f) { scale = maxOf(scale, smallest); pull = 0f; clamp(); redraw() }
        }
    }

    /** Where the notebook's left edge may be at [s] pixels per point: lowest and highest offset. */
    private fun rangeX(s: Float): Pair<Float, Float> {
        val margin = MARGIN * resources.displayMetrics.density
        val contentW = (document?.pages?.firstOrNull()?.width ?: 0f) * s
        val room = width - chromeLeft
        if (contentW <= room - 2 * margin) return Pair(chromeLeft + (room - contentW) / 2, chromeLeft + (room - contentW) / 2)
        return Pair(width - contentW - margin, margin + chromeLeft)
    }

    private fun rangeY(s: Float): Pair<Float, Float> {
        val margin = MARGIN * resources.displayMetrics.density
        val contentH = Render.height(document?.pages ?: emptyList()) * s
        if (contentH <= height - 2 * margin - chromeTop) return Pair(margin + chromeTop, margin + chromeTop)
        return Pair(height - contentH - margin, margin + chromeTop)
    }

    private fun clamp() {
        if (document == null || width == 0 || scale == 0f) return
        val x = rangeX(scale)
        val y = rangeY(scale)
        offsetX = offsetX.coerceIn(x.first, x.second)
        offsetY = offsetY.coerceIn(y.first, y.second)
    }

    // --- drawing ----------------------------------------------------------------------

    private class Brush {
        val render = Render()
        val tiles = Tiles(render)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()
        val pullRing = Paint(Paint.ANTI_ALIAS_FLAG)
        val pullText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

        fun piece(canvas: Canvas, piece: Piece) {
            paint.color = piece.color
            paint.strokeWidth = piece.width
            if (piece.line) {
                if (piece.x0 == piece.x1 && piece.y0 == piece.y1) canvas.drawPoint(piece.x0, piece.y0, paint)
                else canvas.drawLine(piece.x0, piece.y0, piece.x1, piece.y1, paint)
                return
            }
            path.rewind()
            path.moveTo(piece.x0, piece.y0)
            path.quadTo(piece.cx, piece.cy, piece.x1, piece.y1)
            canvas.drawPath(path, paint)
        }
    }

    /**
     * The notebook where it sits on screen. Called from whichever thread draws.
     * True if it is not final yet (pictures still to draw) and wants another frame.
     */
    /** The dotted desk, fixed to the screen while the sheets move over it. */
    private val desk = android.graphics.Paint().apply {
        shader = android.graphics.BitmapShader(Ui.deskTile(context), android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
    }

    private fun scene(canvas: Canvas, brush: Brush, width: Int, height: Int, patient: Boolean = false): Boolean {
        canvas.drawPaint(desk)
        val pages = document?.pages ?: return false
        val s = scale
        if (s == 0f) return false
        val x = offsetX
        val y = offsetY
        val dark = darkPaper
        brush.render.dark = dark
        val lifted = lift
        val more = brush.tiles.draw(canvas, lifted?.pages ?: pages, dark, x, y, s, width, height, patient)
        if (dark) edges(canvas, pages, x, y, s, height)
        val taken = picked
        val halo = if (taken?.touch == true) (if (dark) Ui.GREEN else Ui.GREEN_DEEP) else if (dark) Ui.ACTION else Ui.ACCENT_DEEP
        val haloPt = HALO * resources.displayMetrics.density / s
        if (lifted == null && taken != null) pages.getOrNull(taken.page)?.let { page ->
            // What was taken, ringed: its halo over the tiles and the strokes again on top.
            val strokes = taken.which.strokes.mapNotNull { page.strokes.getOrNull(it) }
            if (strokes.isNotEmpty()) {
                canvas.save()
                canvas.translate(x, y)
                canvas.scale(s, s)
                canvas.translate(0f, Render.top(pages, taken.page))
                canvas.clipRect(0f, 0f, page.width, page.height)
                for (stroke in strokes) brush.render.halo(canvas, stroke, halo, haloPt)
                for (stroke in strokes) if (stroke.tool == Tool.HIGHLIGHTER) brush.render.stroke(canvas, stroke)
                for (stroke in strokes) if (stroke.tool != Tool.HIGHLIGHTER) brush.render.stroke(canvas, stroke)
                canvas.restore()
            }
        }
        lifted?.let {
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(s, s)
            canvas.translate(0f, it.top)
            // Not clipped to its page: it can be carried to another (see [drop]).
            canvas.translate(liftX, liftY)
            val k = liftK
            if (k != 1f) {
                canvas.translate(it.ax, it.ay)
                canvas.scale(k, k)
                canvas.translate(-it.ax, -it.ay)
            }
            // Pictures under the highlighter, the highlighter under the ink, as on the page.
            for (picture in it.pictures) brush.render.picture(canvas, picture)
            for (stroke in it.strokes) brush.render.halo(canvas, stroke, halo, haloPt / k)
            for (stroke in it.strokes) if (stroke.tool == Tool.HIGHLIGHTER) brush.render.stroke(canvas, stroke)
            for (stroke in it.strokes) if (stroke.tool != Tool.HIGHLIGHTER) brush.render.stroke(canvas, stroke)
            canvas.restore()
        }
        if (lifted != null) {
            landingSheet(canvas, lifted, if (dark) Ui.ACTION else Ui.ACCENT_DEEP)
            box(canvas, if (dark) Ui.ACTION else Ui.ACCENT_DEEP, resources.displayMetrics.density, sceneBox)
        }
        held?.let {
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(s, s)
            canvas.translate(0f, it.top)
            brush.render.stroke(canvas, it.stroke)
            canvas.restore()
        }
        val p = pull
        if (p > 0f) pulled(canvas, brush, y + Render.height(pages) * s, height.toFloat(), p)
        return more
    }

    /**
     * Below the last page while it is pulled: a "+" in a ring and what to do. Far enough, the
     * ring fills round while the finger holds; full, it turns solid and letting go adds the page.
     * Drawn in the space between the sheet's end and the screen's.
     */
    private fun pulled(canvas: Canvas, brush: Brush, top: Float, bottom: Float, p: Float) {
        if (bottom - top < 1f) return
        val d = resources.displayMetrics.density
        val far = pullSince != 0L
        val done = held()
        val ready = far && done >= 1f
        val fade = (p / enough).coerceIn(0f, 1f)
        val alpha = (255 * fade).toInt()
        val cx = width / 2f
        val r = 22f * d
        val cy = (top + bottom) / 2f - 14f * d
        val ring = brush.pullRing
        ring.strokeCap = Paint.Cap.ROUND
        if (ready) {
            ring.style = Paint.Style.FILL
            ring.color = Ui.ACTION
            ring.alpha = alpha
            canvas.drawCircle(cx, cy, r, ring)
        } else {
            ring.style = Paint.Style.STROKE
            ring.strokeWidth = 2f * d
            ring.color = Ui.QUIET
            ring.alpha = alpha
            canvas.drawCircle(cx, cy, r, ring)
            if (far && done > 0f) {
                // The hold so far, clockwise from the top.
                ring.strokeWidth = 4f * d
                ring.color = Ui.ACTION
                ring.alpha = alpha
                canvas.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * done, false, ring)
            }
        }
        ring.style = Paint.Style.STROKE
        ring.strokeWidth = 2.5f * d
        ring.color = if (ready) Ui.BG else Ui.TEXT
        ring.alpha = alpha
        canvas.drawLine(cx - 9f * d, cy, cx + 9f * d, cy, ring)
        canvas.drawLine(cx, cy - 9f * d, cx, cy + 9f * d, ring)
        val text = brush.pullText
        text.textSize = 15f * d
        text.color = if (ready) Ui.TEXT else Ui.QUIET
        text.alpha = alpha
        val say = when {
            ready -> Strings.PULL_LET_GO
            far -> Strings.PULL_HOLD
            else -> Strings.PULL_MORE
        }
        canvas.drawText(say, cx, cy + r + 26f * d, text)
    }

    /** The view as an image, for tests and renders. */
    fun snapshot(): android.graphics.Bitmap {
        val image = android.graphics.Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1),
            android.graphics.Bitmap.Config.ARGB_8888)
        scene(Canvas(image), Brush(), width, height, patient = true)
        return image
    }

    /**
     * The circle the eraser rubs out within. An ordinary view over the page:
     * a frame behind the pen, which is fine for a guide and keeps it out of
     * the front buffer, where it would leave a trail.
     */
    private inner class Ring : View(context) {
        var shown = false
            private set
        private var cx = 0f
        private var cy = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * resources.displayMetrics.density
            color = 0xFF8792A8.toInt()  // reads on light and dark paper
        }

        fun show(x: Float, y: Float) {
            shown = true
            cx = x; cy = y
            invalidate()
        }

        fun hide() {
            if (!shown) return
            shown = false
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            if (shown) canvas.drawCircle(cx, cy, RUB * resources.displayMetrics.density, paint)
        }
    }

    /**
     * The lasso's loop while it is drawn and the dashed box around what it took. An
     * ordinary view over the page, like [Ring]: a guide, kept out of the front buffer.
     * Also places [actions] over the box.
     */
    private inner class Marks : View(context) {
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * d
            color = Ui.ACTION
            pathEffect = DashPathEffect(floatArrayOf(8f * d, 6f * d), 0f)
        }
        private val r = RectF()
        private val fill = Paint().apply { style = Paint.Style.FILL }
        private var shown = false

        fun update() {
            // Nothing of its own while a selection is dragged (the box goes with the ink, in
            // [scene]): one redraw to clear it, then none. Redrawn every move it halved the
            // drag's frames (25 against the page's 50 on the emulator).
            val now = looping || (picked != null && lift == null)
            if (now || shown) invalidate()
            shown = now
            place()
            val paste = lassoing && Clipboard.clip != null && !looping && lift == null
            val want = if (paste) VISIBLE else GONE
            if (pasteChip.visibility != want) pasteChip.visibility = want
        }

        private fun place() {
            val visible = offered && picked != null && lift == null && !looping && screenBox(r)
            if (!visible) {
                if (actions.visibility != GONE) actions.visibility = GONE
                return
            }
            if (actions.measuredWidth == 0) actions.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
            val w = actions.measuredWidth
            val h = actions.measuredHeight
            val gap = 18f * d
            // Above the box; below it when there is no room; always on screen.
            val above = r.top - h - gap
            val y = if (above >= gap) above else minOf(r.bottom + gap, this@PageView.height - h - gap)
            actions.translationX = (r.centerX() - w / 2f).coerceIn(gap, maxOf(gap, this@PageView.width - w - gap))
            actions.translationY = y.coerceAtLeast(0f)
            if (actions.visibility != VISIBLE) actions.visibility = VISIBLE
        }

        override fun onDraw(canvas: Canvas) {
            // The light blue is lost on light paper: the deep one there.
            paint.color = if (darkPaper) Ui.ACTION else Ui.ACCENT_DEEP
            if (looping && rectangle) {
                val l = minOf(rectX0, rectX1); val t = minOf(rectY0, rectY1)
                val r = maxOf(rectX0, rectX1); val b = maxOf(rectY0, rectY1)
                if (touching) {
                    // Left: takes what it touches. Green, filled see-through, dashed.
                    val green = if (darkPaper) Ui.GREEN else Ui.GREEN_DEEP
                    fill.color = green; fill.alpha = 60
                    canvas.drawRect(l, t, r, b, fill)
                    paint.color = green
                    canvas.drawRect(l, t, r, b, paint)
                } else {
                    // Right: takes what is inside. A plain blue line.
                    val effect = paint.pathEffect
                    paint.pathEffect = null
                    canvas.drawRect(l, t, r, b, paint)
                    paint.pathEffect = effect
                }
            } else if (looping) canvas.drawPath(loopPath, paint)
            // While it is dragged the box is drawn with the ink, in the same frame ([scene]):
            // from here it ran a frame ahead of the ink on the other layer.
            if (lift != null) return
            box(canvas, paint.color, d, r)
        }
    }

    /** The dashed box around what was taken and its corner handles, on screen, in [ring]. */
    private fun box(canvas: Canvas, ring: Int, d: Float, r: RectF) {
        if (!screenBox(r)) return
        boxPaint.strokeWidth = 2f * d
        boxPaint.color = ring
        if (boxPaint.pathEffect == null) boxPaint.pathEffect = DashPathEffect(floatArrayOf(8f * d, 6f * d), 0f)
        canvas.drawRoundRect(r, 6f * d, 6f * d, boxPaint)
        // A handle at each corner to make it bigger or smaller.
        for ((x, y) in listOf(r.left to r.top, r.right to r.top, r.left to r.bottom, r.right to r.bottom)) {
            handlePaint.style = Paint.Style.FILL; handlePaint.color = Ui.BRIGHT
            canvas.drawCircle(x, y, 9f * d, handlePaint)
            handlePaint.style = Paint.Style.STROKE; handlePaint.color = ring; handlePaint.strokeWidth = 3f * d
            canvas.drawCircle(x, y, 9f * d, handlePaint)
        }
    }
    // Used by the main thread (Marks) and the render thread (scene), never at once: Marks draws no box during a lift.
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sceneBox = RectF()

    /** Everything in onDraw, one frame behind the pen. */
    private inner class Buffered : View(context), Display {
        private val brush = Brush()
        private val live = ArrayList<Piece>()
        override val view: View get() = this

        override fun add(piece: Piece) {
            live.add(piece)
            invalidate()
        }

        override fun redraw() {
            live.clear()
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            if (scene(canvas, brush, width, height)) postInvalidateOnAnimation()
            val alpha = live.firstOrNull()?.alpha ?: 1f
            if (alpha < 1f) canvas.saveLayerAlpha(null, (alpha * 255).toInt())
            for (piece in live) brush.piece(canvas, piece)
            if (alpha < 1f) canvas.restore()
        }
    }

    /**
     * Two layers on one surface. The stroke in progress goes to the front
     * buffer, the image the screen is already showing; the notebook is drawn
     * in the normal, double-buffered layer, and drawing it hides the front
     * one. So a stroke moves from one layer to the other when it ends, and
     * undo, the eraser, moving and zooming redraw only the second.
     */
    private inner class FrontBuffer : Display, CanvasFrontBufferedRenderer.Callback<Piece> {
        private val surface = SurfaceView(context)
        // Both callbacks run on the library's render thread, never the main one.
        private val brush = Brush()
        private val renderer = CanvasFrontBufferedRenderer(surface, this)
        override val view: View get() = surface

        override fun add(piece: Piece) = renderer.renderFrontBufferedLayer(piece)

        // Moving the page asks for a redraw with every finger sample. The library takes
        // each request as a whole new frame and stalls when they pile up, so there is at
        // most one per screen frame and one in flight; a request that arrives meanwhile
        // is drawn when that one is done.
        private var scheduled = false
        private val busy = AtomicBoolean(false)
        private val again = AtomicBoolean(false)
        @Volatile private var busySince = 0L

        override fun redraw() {
            if (scheduled) return
            scheduled = true
            surface.postOnAnimation {
                scheduled = false
                val stuck = SystemClock.uptimeMillis() - busySince > 500
                if (busy.compareAndSet(false, true) || stuck) {
                    busySince = SystemClock.uptimeMillis()
                    renderer.renderMultiBufferedLayer(emptyList())
                } else {
                    again.set(true)
                }
            }
        }

        // Fluency, for the readout: counted on the render thread, reported on the main one.
        private var windowStart = 0L
        private var frames = 0
        private var worst = 0L

        private fun measured(now: Long) {
            val took = now - busySince
            if (now - windowStart > 1500) { windowStart = now; frames = 0; worst = 0 }  // a pause: start over
            frames++
            if (took > worst) worst = took
            if (now - windowStart >= 1000) {
                val f = frames
                val w = worst.toInt()
                windowStart = now; frames = 0; worst = 0
                surface.post { onFluency?.invoke(f, w, (surface.display?.refreshRate ?: 0f).roundToInt()) }
            }
        }

        override fun onMultiBufferedLayerRenderComplete(
            frontBufferedLayerSurfaceControl: SurfaceControlCompat,
            multiBufferedLayerSurfaceControl: SurfaceControlCompat,
            transaction: SurfaceControlCompat.Transaction,
        ) {
            if (onFluency != null) measured(SystemClock.uptimeMillis())
            busy.set(false)
            if (again.getAndSet(false)) surface.post { redraw() }
        }

        @Volatile private var alpha = 1f

        override fun onDrawFrontBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, param: Piece) {
            alpha = param.alpha
            brush.piece(canvas, param)
        }

        /** The front layer as a whole is see-through for the highlighter, solid for the pen. */
        override fun onFrontBufferedLayerRenderComplete(
            frontBufferedLayerSurfaceControl: SurfaceControlCompat,
            transaction: SurfaceControlCompat.Transaction,
        ) {
            transaction.setAlpha(frontBufferedLayerSurfaceControl, alpha)
        }

        /** [params] are the pieces drawn since the last time; the notebook already holds that stroke. */
        override fun onDrawMultiBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, params: Collection<Piece>) {
            // The view's size: the buffer may be the panel's way round, the canvas is turned to match the view.
            val w = surface.width.takeIf { it > 0 } ?: bufferWidth
            val h = surface.height.takeIf { it > 0 } ?: bufferHeight
            if (scene(canvas, brush, w, h)) surface.post { redraw() }
        }
    }

    private companion object {
        /** dp around the sheet. */
        const val MARGIN = 8f
        /** How far past the last page to pull for a new one, dp. */
        const val PULL = 96f
        /** How long to hold the pull before letting go adds the page. */
        const val PULL_HOLD_MS = 1500L
        /** How often the filling ring is drawn again while held. */
        const val FRAME_MS = 16L
        /** How near an edge of the screen a dragged selection moves the page, dp. */
        /** How long a finger stays still for "Pegar". */
        const val PRESS_MS = 500L
        const val EDGE = 56f
        /** How long it has to stay there first. */
        const val EDGE_WAIT_MS = 400L
        /** How fast the page moves at the very edge, dp a second. */
        const val EDGE_SPEED = 900f
        /** How long a finger may rest and still be a tap that takes a picture, ms. */
        const val TAP_MS = 300L
        /** dp of halo on each side of a taken stroke. */
        const val HALO = 3f
        /** Points of room between what the lasso took and its box. */
        const val BOX_PAD = 8f
        /** dp around the box that still count as on it, for a finger. */
        const val HIT = 12f
        /** dp from a corner handle that still take it. */
        const val HANDLE_HIT = 24f
        /** Points: what the lasso took is not made smaller than this. */
        const val MIN_SIZE = 4f
        /** dp the eraser reaches around the pen tip. */
        const val RUB = 10f
        /** Holding the pen this long, this still (dp), at the end of a stroke tidies it. */
        const val HOLD_MS = 600L
        const val HOLD_SLOP = 4f
        /** While pinching, the sheet can get this much smaller than the smallest it stays; letting go brings it back. */
        const val ELASTIC_ZOOM = 0.8f
        /** Zoomed out, the sheet never narrower than this part of the screen's width. */
        const val SMALLEST = 0.75f
        const val MAX_ZOOM = 5f
    }
}
