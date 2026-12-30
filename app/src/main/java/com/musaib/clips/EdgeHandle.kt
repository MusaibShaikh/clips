package com.musaib.clips

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs

/** A thin tab on the right edge: swipe it inwards to open the history, drag it up or down to move it. */
@SuppressLint("ViewConstructor")
class EdgeHandle(
    context: Context,
    private val prefs: SharedPreferences,
    private val onOpen: () -> Unit,
) : View(context) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val exclusion = Rect()
    private val exclusions = listOf(exclusion)

    private var downX = 0f
    private var downY = 0f
    private var startY = 0
    private var moving = false

    val params = WindowManager.LayoutParams(
        dp(20),
        dp(72),
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        y = prefs.getInt(PREF_Y, -dp(120))
    }

    init {
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val pill = GradientDrawable().apply {
            setColor(contrastColor(dark))
            // The outline covers backgrounds that happen to match the fill.
            setStroke(dp(1), if (dark) Color.BLACK else Color.WHITE)
            cornerRadius = dp(3).toFloat()
        }
        // The window is wider than the visible pill so it stays easy to swipe.
        background = InsetDrawable(pill, dp(10), 0, dp(1), 0)
        contentDescription = context.getString(R.string.open_history)
        // Touches are handled in onTouchEvent; this is for screen readers.
        setOnClickListener { onOpen() }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        // Without this the system "back" gesture swallows the swipe.
        exclusion.set(0, 0, width, height)
        systemGestureExclusionRects = exclusions
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                startY = params.y
                moving = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!moving && abs(dy) > dp(16) && abs(dy) > abs(dx)) moving = true
                if (moving) {
                    params.y = startY + dy.toInt()
                    windowManager.updateViewLayout(this, params)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (moving) {
                    prefs.edit().putInt(PREF_Y, params.y).apply()
                } else if (downX - event.rawX > dp(24)) {
                    onOpen()
                }
            }
        }
        return true
    }

    /** The opposite hue of the theme accent: a blue theme gives an orange tab. */
    private fun contrastColor(dark: Boolean): Int {
        val accent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getColor(android.R.color.system_accent1_500)
        } else {
            FALLBACK_ACCENT
        }
        val hsv = FloatArray(3)
        Color.colorToHSV(accent, hsv)
        hsv[0] = (hsv[0] + 180f) % 360f
        hsv[1] = 0.9f
        hsv[2] = if (dark) 1f else 0.85f
        return Color.HSVToColor(hsv)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val PREF_Y = "handleY"
        const val FALLBACK_ACCENT = 0xFF2563EB.toInt()
    }
}
