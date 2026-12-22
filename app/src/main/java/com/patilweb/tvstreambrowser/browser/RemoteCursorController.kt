package com.patilweb.tvstreambrowser.browser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.min

/**
 * Pointer-mode fallback for pages that cannot be driven by D-pad focus. Arrow keys move an on-screen
 * pointer (accelerating while held); Center/Enter taps, holding Center long-presses, and pushing past an
 * edge scrolls the content under the pointer using a slow synthetic drag (no fling).
 */
class RemoteCursorController(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val overlay = CursorOverlayView(context)
    private val handler = Handler(Looper.getMainLooper())
    private val choreographer = Choreographer.getInstance()
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private class Attachment(val parent: ViewGroup, val target: () -> View?)

    private val attachments = ArrayDeque<Attachment>()

    var enabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) {
                pressed.clear()
                finishDrag()
            }
            refreshOverlay()
        }

    /** 1 (slow) .. 5 (fast). */
    var speedLevel: Int = 3

    private var x = -1f
    private var y = -1f
    private val pressed = LinkedHashSet<Int>()
    private var holdStart = 0L
    private var lastFrameNanos = 0L
    private var looping = false
    private var centerDownTime = 0L
    private var centerLongFired = false
    private var lastHover = 0L

    private var dragActive = false
    private var dragDownTime = 0L
    private var fingerX = 0f
    private var fingerY = 0f
    private val endDragRunnable = Runnable { finishDrag() }

    /** Makes [parent] host the pointer overlay, interacting with the view returned by [target]. */
    fun attachTo(parent: ViewGroup, target: () -> View?) {
        attachments.removeAll { it.parent === parent }
        attachments.addLast(Attachment(parent, target))
        placeOverlay()
    }

    fun detachFrom(parent: ViewGroup) {
        attachments.removeAll { it.parent === parent }
        placeOverlay()
    }

    /** Keeps the overlay above content views added to the current host. */
    fun bringToFront() = overlay.bringToFront()

    private fun target(): View? = attachments.lastOrNull()?.target?.invoke()

    private fun placeOverlay() {
        finishDrag()
        val parent = attachments.lastOrNull()?.parent
        if (overlay.parent !== parent) {
            (overlay.parent as? ViewGroup)?.removeView(overlay)
            parent?.addView(
                overlay,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
            )
        } else {
            overlay.bringToFront()
        }
        refreshOverlay()
    }

    private fun refreshOverlay() {
        overlay.visibility = if (enabled) View.VISIBLE else View.GONE
        if (enabled) {
            clampPosition()
            overlay.setPosition(x, y)
        }
    }

    private fun clampPosition() {
        val t = target() ?: overlay
        val w = t.width
        val h = t.height
        if (w <= 0 || h <= 0) {
            overlay.post { if (enabled) refreshOverlay() }
            return
        }
        if (x < 0f || y < 0f) {
            x = w / 2f
            y = h / 2f
        }
        x = x.coerceIn(0f, w - 1f)
        y = y.coerceIn(0f, h - 1f)
    }

    /** Returns true if the key was consumed by pointer mode. */
    fun handleKey(event: KeyEvent): Boolean {
        if (!enabled) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.repeatCount == 0 && pressed.add(event.keyCode)) {
                        if (pressed.size == 1) holdStart = SystemClock.uptimeMillis()
                        val step = STEP_DP * density
                        val (dx, dy) = direction()
                        move(dx * step, dy * step)
                        startLoop()
                    }
                } else if (event.action == KeyEvent.ACTION_UP) {
                    pressed.remove(event.keyCode)
                }
                return true
            }

            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A,
            -> {
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                        centerDownTime = event.eventTime
                        centerLongFired = false
                    } else if (!centerLongFired && event.eventTime - centerDownTime >= longPressTimeout) {
                        centerLongFired = true
                        longClick()
                    }

                    KeyEvent.ACTION_UP -> if (!centerLongFired) click()
                }
                return true
            }
        }
        return false
    }

    private fun direction(): Pair<Float, Float> {
        var dx = 0f
        var dy = 0f
        for (code in pressed) {
            when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT -> dx -= 1f
                KeyEvent.KEYCODE_DPAD_RIGHT -> dx += 1f
                KeyEvent.KEYCODE_DPAD_UP -> dy -= 1f
                KeyEvent.KEYCODE_DPAD_DOWN -> dy += 1f
            }
        }
        return dx to dy
    }

    private fun startLoop() {
        if (looping) return
        looping = true
        lastFrameNanos = 0L
        choreographer.postFrameCallback(frameCallback)
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (pressed.isEmpty() || !enabled) {
                looping = false
                return
            }
            val dt = if (lastFrameNanos == 0L) 0f else min((frameTimeNanos - lastFrameNanos) / 1e9f, 0.05f)
            lastFrameNanos = frameTimeNanos
            val heldSeconds = (SystemClock.uptimeMillis() - holdStart) / 1000f
            // Short taps give fine control; holding accelerates up to ~3.5x after one second.
            val accel = if (heldSeconds < 0.25f) 0.6f else 1f + min(heldSeconds, 1f) * 2.5f
            val speed = density * (100f + 70f * speedLevel) * accel
            val (dx, dy) = direction()
            move(dx * speed * dt, dy * speed * dt)
            choreographer.postFrameCallback(this)
        }
    }

    private fun move(dx: Float, dy: Float) {
        val t = target() ?: return
        clampPosition()
        val w = t.width.toFloat()
        val h = t.height.toFloat()
        if (w <= 0f || h <= 0f) return
        var nx = x + dx
        var ny = y + dy
        var overflowX = 0f
        var overflowY = 0f
        if (nx < 0f) { overflowX = nx; nx = 0f } else if (nx > w - 1f) { overflowX = nx - (w - 1f); nx = w - 1f }
        if (ny < 0f) { overflowY = ny; ny = 0f } else if (ny > h - 1f) { overflowY = ny - (h - 1f); ny = h - 1f }
        x = nx
        y = ny
        overlay.setPosition(x, y)
        if (overflowX != 0f || overflowY != 0f) {
            dragScroll(t, overflowX * SCROLL_GAIN, overflowY * SCROLL_GAIN)
        } else {
            if (dragActive) finishDrag()
            hover(t)
        }
    }

    private fun hover(t: View) {
        val now = SystemClock.uptimeMillis()
        if (now - lastHover < 40) return
        lastHover = now
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { x = this@RemoteCursorController.x; y = this@RemoteCursorController.y })
        val ev = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        t.dispatchGenericMotionEvent(ev)
        ev.recycle()
    }

    private fun dragScroll(t: View, scrollX: Float, scrollY: Float) {
        handler.removeCallbacks(endDragRunnable)
        if (!dragActive) {
            dragActive = true
            dragDownTime = SystemClock.uptimeMillis()
            fingerX = x.coerceIn(1f, t.width - 2f)
            fingerY = y.coerceIn(1f, t.height - 2f)
            touch(t, MotionEvent.ACTION_DOWN, fingerX, fingerY, dragDownTime, dragDownTime)
        }
        fingerX -= scrollX
        fingerY -= scrollY
        if (fingerX < 0f || fingerY < 0f || fingerX > t.width || fingerY > t.height) {
            fingerX = fingerX.coerceIn(0f, t.width.toFloat())
            fingerY = fingerY.coerceIn(0f, t.height.toFloat())
            finishDrag()
            return
        }
        touch(t, MotionEvent.ACTION_MOVE, fingerX, fingerY, dragDownTime, SystemClock.uptimeMillis())
        // Lifting only after the finger has been still makes the gesture velocity ~0, so pages don't fling.
        handler.postDelayed(endDragRunnable, 150)
    }

    private fun finishDrag() {
        handler.removeCallbacks(endDragRunnable)
        if (!dragActive) return
        dragActive = false
        val t = target() ?: return
        val now = SystemClock.uptimeMillis()
        touch(t, MotionEvent.ACTION_MOVE, fingerX, fingerY, dragDownTime, now)
        touch(t, MotionEvent.ACTION_UP, fingerX, fingerY, dragDownTime, now)
    }

    private fun click() {
        val t = target() ?: return
        finishDrag()
        clampPosition()
        val down = SystemClock.uptimeMillis()
        val px = x
        val py = y
        touch(t, MotionEvent.ACTION_DOWN, px, py, down, down)
        handler.postDelayed({ touch(t, MotionEvent.ACTION_UP, px, py, down, SystemClock.uptimeMillis()) }, 40)
        overlay.pulse()
    }

    private fun longClick() {
        val t = target() ?: return
        finishDrag()
        clampPosition()
        val down = SystemClock.uptimeMillis()
        val px = x
        val py = y
        touch(t, MotionEvent.ACTION_DOWN, px, py, down, down)
        handler.postDelayed({ touch(t, MotionEvent.ACTION_UP, px, py, down, SystemClock.uptimeMillis()) }, longPressTimeout + 150)
        overlay.pulse()
    }

    private fun touch(t: View, action: Int, px: Float, py: Float, downTime: Long, eventTime: Long) {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { x = px; y = py; pressure = 1f; size = 1f })
        val ev = MotionEvent.obtain(downTime, eventTime, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        t.dispatchTouchEvent(ev)
        ev.recycle()
    }

    private companion object {
        const val STEP_DP = 6f
        const val SCROLL_GAIN = 1.6f
    }
}

/** Draws the pointer; never focusable or touchable so it can't steal input from the page. */
private class CursorOverlayView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private var px = 0f
    private var py = 0f
    private var pulseUntil = 0L

    private val arrow = Path().apply {
        moveTo(0f, 0f)
        lineTo(0f, 22f * d)
        lineTo(5.5f * d, 17f * d)
        lineTo(9.5f * d, 25.5f * d)
        lineTo(13f * d, 24f * d)
        lineTo(9f * d, 15.5f * d)
        lineTo(16f * d, 15.5f * d)
        close()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x66000000
        style = Paint.Style.FILL
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * d
        strokeJoin = Paint.Join.ROUND
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x884DA3FF.toInt()
        style = Paint.Style.FILL
    }

    init {
        isFocusable = false
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setPosition(x: Float, y: Float) {
        px = x
        py = y
        invalidate()
    }

    fun pulse() {
        pulseUntil = SystemClock.uptimeMillis() + 180
        invalidate()
        postDelayed({ invalidate() }, 200)
    }

    override fun onDraw(canvas: Canvas) {
        if (SystemClock.uptimeMillis() < pulseUntil) canvas.drawCircle(px, py, 18f * d, ring)
        canvas.save()
        canvas.translate(px + 1.5f * d, py + 2f * d)
        canvas.drawPath(arrow, shadow)
        canvas.translate(-1.5f * d, -2f * d)
        canvas.drawPath(arrow, fill)
        canvas.drawPath(arrow, stroke)
        canvas.restore()
    }
}
