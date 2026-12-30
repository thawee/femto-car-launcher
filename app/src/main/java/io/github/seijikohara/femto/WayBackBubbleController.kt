package io.github.seijikohara.femto

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.appcompat.widget.AppCompatTextView
import kotlin.math.abs

/**
 * Floating translucent "Cabin" pill shown over other apps (Google Maps, Spotify, YouTube)
 * when the user opts into the Way-Back button and grants SYSTEM_ALERT_WINDOW.
 * Drag anywhere along the screen edge; single tap brings Goodmiles Cabin back to front.
 */
internal class WayBackBubbleController(
    private val context: Context,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var bubbleView: View? = null

    fun showIfAllowed() {
        if (bubbleView != null) return
        if (!Settings.canDrawOverlays(context)) return
        val wm = windowManager ?: return

        val density = context.resources.displayMetrics.density
        val sizePx = (52 * density).toInt()
        val params =
            WindowManager
                .LayoutParams(
                    sizePx,
                    sizePx,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = (16 * density).toInt()
                    y = (180 * density).toInt()
                }

        val pill =
            BubblePillView(context).apply {
                configure(density = density, onTap = ::bringCabinToFront)
                attachDrag(wm, params, slopPx = 10 * density)
            }

        if (runCatching { wm.addView(pill, params) }.isSuccess) {
            bubbleView = pill
        }
    }

    fun hide() {
        val view = bubbleView ?: return
        bubbleView = null
        try {
            windowManager?.removeView(view)
        } catch (_: Exception) {
        }
    }

    private fun bringCabinToFront() {
        val intent =
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}

private class BubblePillView(
    context: Context,
) : AppCompatTextView(context) {
    private var onTap: (() -> Unit)? = null
    private var wm: WindowManager? = null
    private var params: WindowManager.LayoutParams? = null
    private var slopPx: Float = 0f
    private var downRawX: Float = 0f
    private var downRawY: Float = 0f
    private var startX: Int = 0
    private var startY: Int = 0
    private var moved: Boolean = false

    fun configure(
        density: Float,
        onTap: () -> Unit,
    ) {
        this.onTap = onTap
        text = "⌂"
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        gravity = Gravity.CENTER
        contentDescription = context.getString(R.string.app_name)
        background =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(210, 19, 42, 79))
                setStroke((2 * density).toInt(), Color.argb(220, 96, 165, 250))
            }
        elevation = 8 * density
    }

    fun attachDrag(
        windowManager: WindowManager,
        layoutParams: WindowManager.LayoutParams,
        slopPx: Float,
    ) {
        wm = windowManager
        params = layoutParams
        this.slopPx = slopPx
    }

    override fun performClick(): Boolean {
        super.performClick()
        onTap?.invoke()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val lp = params ?: return super.onTouchEvent(event)
        return when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startX = lp.x
                startY = lp.y
                moved = false
                true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (abs(dx) > slopPx || abs(dy) > slopPx) moved = true
                if (moved) {
                    lp.x = startX + dx.toInt()
                    lp.y = startY + dy.toInt()
                    try {
                        wm?.updateViewLayout(this, lp)
                    } catch (_: Exception) {
                    }
                }
                true
            }

            MotionEvent.ACTION_UP -> {
                if (!moved) performClick()
                true
            }

            else -> {
                super.onTouchEvent(event)
            }
        }
    }
}
