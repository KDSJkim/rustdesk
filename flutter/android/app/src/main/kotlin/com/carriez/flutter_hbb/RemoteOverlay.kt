package com.carriez.flutter_hbb

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager

// Text shown to the person holding the phone while someone controls it.
const val REMOTE_OVERLAY_BANNER_TEXT = "자녀가 원격으로 도와드리는 중이에요"
private const val POINTER_IDLE_HIDE_MS = 4000L
private const val RIPPLE_DURATION_MS = 600L

// Draws the remote pointer, tap ripples and a status banner on the controlled
// phone, so the person holding it can follow what the controller is doing.
// Uses TYPE_ACCESSIBILITY_OVERLAY, which needs no extra permission.
class RemoteOverlay(private val service: AccessibilityService) {
    private val logTag = "RemoteOverlay"
    private val handler = Handler(Looper.getMainLooper())
    private val windowManager =
        service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: OverlayView? = null
    private var sessionActive = false

    private val hidePointer = Runnable {
        view?.pointerVisible = false
        view?.invalidate()
    }

    fun setSessionActive(active: Boolean) {
        handler.post {
            sessionActive = active
            if (active) {
                ensureAttached()
                view?.bannerVisible = true
                view?.invalidate()
            } else {
                detach()
            }
        }
    }

    fun onPointerMove(x: Int, y: Int) {
        handler.post {
            val v = ensureAttached() ?: return@post
            v.pointerX = x.toFloat()
            v.pointerY = y.toFloat()
            v.pointerVisible = true
            v.invalidate()
            handler.removeCallbacks(hidePointer)
            handler.postDelayed(hidePointer, POINTER_IDLE_HIDE_MS)
        }
    }

    fun onTap(x: Int, y: Int) {
        handler.post {
            val v = ensureAttached() ?: return@post
            v.startRipple(x.toFloat(), y.toFloat())
        }
        onPointerMove(x, y)
    }

    fun release() {
        handler.post { detach() }
    }

    private fun ensureAttached(): OverlayView? {
        view?.let { return it }
        val v = OverlayView(service)
        v.bannerVisible = sessionActive
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        return try {
            windowManager.addView(v, params)
            view = v
            v
        } catch (e: Exception) {
            Log.w(logTag, "addView failed: $e")
            null
        }
    }

    private fun detach() {
        handler.removeCallbacks(hidePointer)
        view?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                Log.w(logTag, "removeView failed: $e")
            }
        }
        view = null
    }

    private class OverlayView(context: Context) : View(context) {
        var pointerX = 0f
        var pointerY = 0f
        var pointerVisible = false
        var bannerVisible = false

        private var rippleX = 0f
        private var rippleY = 0f
        private var rippleProgress = -1f
        private var rippleAnimator: ValueAnimator? = null

        private fun dp(v: Float) = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
        )

        private val pointerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 230, 30, 30)
            style = Paint.Style.FILL
        }
        private val pointerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = dp(3f)
        }
        private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(230, 30, 30)
            style = Paint.Style.STROKE
            strokeWidth = dp(5f)
        }
        private val bannerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 25, 100, 210)
        }
        private val bannerText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = dp(20f)
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }

        fun startRipple(x: Float, y: Float) {
            rippleX = x
            rippleY = y
            rippleAnimator?.cancel()
            rippleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = RIPPLE_DURATION_MS
                addUpdateListener {
                    rippleProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (bannerVisible) {
                val top = dp(36f)
                val h = dp(48f)
                val margin = dp(16f)
                val rect = RectF(margin, top, width - margin, top + h)
                canvas.drawRoundRect(rect, dp(24f), dp(24f), bannerBg)
                val baseline = rect.centerY() - (bannerText.descent() + bannerText.ascent()) / 2
                canvas.drawText(REMOTE_OVERLAY_BANNER_TEXT, rect.centerX(), baseline, bannerText)
            }
            if (rippleProgress in 0f..1f) {
                ripplePaint.alpha = ((1f - rippleProgress) * 255).toInt()
                val r = dp(12f) + dp(48f) * rippleProgress
                canvas.drawCircle(rippleX, rippleY, r, ripplePaint)
                if (rippleProgress >= 1f) rippleProgress = -1f
            }
            if (pointerVisible) {
                val r = dp(14f)
                canvas.drawCircle(pointerX, pointerY, r, pointerFill)
                canvas.drawCircle(pointerX, pointerY, r, pointerRing)
            }
        }
    }
}
