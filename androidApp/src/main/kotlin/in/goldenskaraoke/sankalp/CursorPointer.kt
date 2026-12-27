package `in`.goldenskaraoke.sankalp

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import `in`.goldenskaraoke.sankalp.brain.*

/** A visual-only surface. The same physical tip is used to draw, position and validate a target. */
internal class CursorPointer(
    context: Context, private val selection: CursorSelection, private val style: CursorAppearance,
    private val caption: String, private val start: Pair<Int, Int>?
) : View(context) {
    private val scale = resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    private val lettering = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val arrow = Path().apply {
        moveTo(0f, 0f); lineTo(15f, 7f); lineTo(9f, 9f); lineTo(7f, 15f); close()
    }
    private val target = selection.target
    private val area = selection.screen.viewport
    private val offset = IntArray(2)
    private val motion = !style.reducedMotion && ValueAnimator.areAnimatorsEnabled()
    private var progress = if (start == null || !motion) 1f else 0f
    private var pulse = 1f
    private var animator: ValueAnimator? = null
    private var detach: (() -> Unit)? = null
    private val captionText = TextUtils.ellipsize(caption, lettering, (area.width - 32 * scale).coerceAtLeast(1f),
        TextUtils.TruncateAt.END).toString()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
        isClickable = false
    }

    fun tip(): Pair<Int, Int> {
        fun lerp(a: Int?, b: Int) = if (a == null || progress == 1f) b else (a + (b - a) * progress).toInt()
        return lerp(start?.first, target.x) to lerp(start?.second, target.y)
    }

    private fun animateArrival() {
        if (!motion) {
            if (style.vibrate) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            return
        }
        val travel = if (start == null) 0L else if (selection.continuous) 1400L else style.speed.durationMs
        val delay = if (style.style == CursorStyle.Ring) 0L else 180L
        if (travel + delay == 0L) return
        val easing = DecelerateInterpolator()
        var arrived = false
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = travel + delay
            interpolator = null
            addUpdateListener {
                val elapsed = it.animatedFraction * duration
                progress = if (travel == 0L) 1f else easing.getInterpolation((elapsed / travel).coerceIn(0f, 1f))
                pulse = if (delay == 0L) 1f else ((elapsed - travel) / delay).coerceIn(0f, 1f)
                if (progress == 1f && !arrived) {
                    arrived = true
                    if (style.vibrate) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                invalidate()
            }
            start()
        }
    }

    private inline fun outline(draw: (Paint) -> Unit) {
        ink.style = Paint.Style.STROKE
        ink.color = Color.BLACK
        ink.strokeWidth = if (style.contrast) 4f else 3f
        draw(ink)
        ink.color = Color.WHITE
        ink.strokeWidth = if (style.contrast) 2f else 1.5f
        draw(ink)
    }

    private fun badge(canvas: Canvas, x: Float, y: Float, text: String, clip: CursorBox = area) {
        val halfWidth = (lettering.measureText(text) / 2 + 8 * scale).coerceAtMost(clip.width / 2f)
        val halfHeight = (lettering.textSize * 0.85f).coerceAtMost(clip.height / 2f)
        val cx = x.coerceIn(clip.left + halfWidth, clip.right - halfWidth)
        val cy = y.coerceIn(clip.top + halfHeight, clip.bottom - halfHeight)
        val white = style.whiteCaption || selection.mark == CursorMark.White
        ink.style = Paint.Style.FILL
        ink.color = if (white) Color.WHITE else Color.BLACK
        lettering.color = if (white) Color.BLACK else Color.WHITE
        canvas.drawRoundRect(cx - halfWidth, cy - halfHeight, cx + halfWidth, cy + halfHeight, halfHeight, halfHeight, ink)
        canvas.drawText(text, cx, cy - (lettering.ascent() + lettering.descent()) / 2, lettering)
    }

    override fun onDraw(canvas: Canvas) {
        if (context !is Activity) getLocationOnScreen(offset)
        canvas.translate(-offset[0].toFloat(), -offset[1].toFloat())
        canvas.clipRect(area.left, area.top, area.right, area.bottom)
        val (x, y) = tip()
        val active = progress >= 1f
        val grid = selection.grid
        if (grid != null) {
            for (i in 1..9) {
                val cell = grid.cell(i) ?: break
                val rect = RectF(cell.left.toFloat(), cell.top.toFloat(), cell.right.toFloat(), cell.bottom.toFloat())
                outline { canvas.drawRect(rect, it) }
                badge(canvas, rect.centerX(), rect.centerY(), i.toString(), cell)
            }
        }
        selection.choices.forEachIndexed { index, option ->
            badge(canvas, option.left + 14 * scale, option.y.toFloat(), (index + 1).toString())
        }
        if (active && target.label != CursorLabel.Pointer) {
            val rect = RectF(target.left.toFloat(), target.top.toFloat(), target.right.toFloat(), target.bottom.toFloat())
            outline {
                if (selection.mark == CursorMark.Circle) canvas.drawOval(rect, it)
                else canvas.drawRoundRect(rect, 8 * scale, 8 * scale, it)
            }
        }
        if (!active && start != null) outline {
            canvas.drawLine(start.first.toFloat(), start.second.toFloat(), x.toFloat(), y.toFloat(), it)
        }
        if (selection.mark == CursorMark.Swipe || selection.mark == CursorMark.Arrow) {
            val line = if (selection.mark == CursorMark.Swipe) 102 else 48
            outline {
                canvas.drawLine(x.toFloat(), y + line * scale, x.toFloat(), y.toFloat(), it)
                canvas.drawLine(x.toFloat(), y.toFloat(), x - 9 * scale, y + 12 * scale, it)
                canvas.drawLine(x.toFloat(), y.toFloat(), x + 9 * scale, y + 12 * scale, it)
            }
        }
        if (captionText.isNotBlank() && (style.feedback != CursorFeedbackMode.Spoken || selection.mark == CursorMark.Note)) {
            val distance = 24 * scale + lettering.textSize
            val cy = if (target.top - distance - lettering.textSize > area.top) target.top - distance else target.bottom + distance
            badge(canvas, x.toFloat(), cy, captionText)
        }
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        val ratio = if (style.style == CursorStyle.Large) scale * 1.65f else scale
        canvas.scale(if (area.right - x < 18 * ratio) -ratio else ratio, if (area.bottom - y < 18 * ratio) -ratio else ratio)
        if (active && pulse in 0.01f..0.99f) outline { canvas.drawCircle(0f, 0f, 7f + pulse * 10, it) }
        when (style.style) {
            CursorStyle.Ring -> outline { canvas.drawCircle(0f, 0f, 8f, it) }
            CursorStyle.Dot -> {
                outline { canvas.drawCircle(0f, 0f, 3f, it) }
                ink.style = Paint.Style.FILL
                ink.color = Color.BLACK
                canvas.drawCircle(0f, 0f, 2.5f, ink)
            }
            else -> {
                outline { canvas.drawPath(arrow, it) }
                ink.style = Paint.Style.FILL
                ink.color = Color.BLACK
                canvas.drawPath(arrow, ink)
            }
        }
        canvas.restore()
    }

    fun showInside(parent: ViewGroup) {
        layout(0, 0, parent.width, parent.height)
        parent.overlay.add(this)
        detach = { parent.overlay.remove(this) }
        animateArrival()
    }

    fun showOutside() {
        val manager = context.getSystemService(WindowManager::class.java) ?: error("No window")
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.getAbsoluteGravity(Gravity.START, LAYOUT_DIRECTION_LTR)
        }
        manager.addView(this, params)
        detach = { manager.removeViewImmediate(this) }
        animateArrival()
    }

    val overlayWindowId: Int?
        get() {
            if (!isAttachedToWindow || context is Activity) return null
            val info = createAccessibilityNodeInfo() ?: return null
            return try { info.windowId.takeIf { it >= 0 } }
            finally { if (Build.VERSION.SDK_INT < 33) info.recycle() }
        }

    fun aligned(expected: CursorTarget, arriving: Boolean = false): Boolean {
        if (detach == null || visibility != VISIBLE || width <= 0 || height <= 0 || expected != target) return false
        if (!arriving && progress < 1f) return false
        val host = context as? MainActivity
        if (host != null) return host.hasWindowFocus() && host.window.decorView.isShown &&
            host.window.decorView.width == width && host.window.decorView.height == height
        if (!isAttachedToWindow || !isShown) return false
        val xy = IntArray(2)
        getLocationOnScreen(xy)
        return xy.contentEquals(offset) && target.x - xy[0] in 0 until width && target.y - xy[1] in 0 until height
    }

    fun hide() {
        animator?.cancel()
        animator = null
        val release = detach
        detach = null
        visibility = INVISIBLE
        runCatching { release?.invoke() }
    }
}
