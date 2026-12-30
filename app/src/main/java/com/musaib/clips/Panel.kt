package com.musaib.clips

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The bottom sheet listing the history. */
@SuppressLint("ViewConstructor")
class Panel(
    context: Context,
    private val store: Store,
    private val onPick: (Clip) -> Unit,
    private val onClose: () -> Unit,
    private val onFocused: () -> Unit,
) : FrameLayout(context) {

    private val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val sheetColor = if (dark) 0xFF1F1F23.toInt() else 0xFFF3F4F6.toInt()
    private val cardColor = if (dark) 0xFF2C2C31.toInt() else 0xFFFFFFFF.toInt()
    private val textColor = if (dark) 0xFFF4F4F5.toInt() else 0xFF18181B.toInt()
    private val accent = if (dark) 0xFF93C5FD.toInt() else 0xFF2563EB.toInt()

    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val thumbnails = mutableMapOf<String, Bitmap?>()

    init {
        setBackgroundColor(0x66000000)
        setOnClickListener { onClose() }

        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label("Clipboard", 18f, textColor), LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(
                button("Clear all") {
                    store.update(History::clear)
                    render()
                },
            )
        }
        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            background = rounded(sheetColor, 20)
            isClickable = true
            addView(header)
            addView(ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }
        val height = (resources.displayMetrics.heightPixels * 0.55f).toInt()
        addView(sheet, LayoutParams(MATCH, height, Gravity.BOTTOM))
        render()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) {
            onFocused()
            render()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP) onClose()
        return true
    }

    private fun thumbnail(name: String) = thumbnails.getOrPut(name) {
        val bytes = store.readImage(name) ?: return@getOrPut null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 600) inSampleSize *= 2
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun picture(name: String): View {
        val bitmap = thumbnail(name) ?: return label("Image (no preview)", 15f, textColor)
        return ImageView(context).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_START
            adjustViewBounds = true
            maxHeight = dp(120)
            setPadding(dp(12), dp(12), dp(12), 0)
            contentDescription = "Copied image"
        }
    }

    fun render() {
        list.removeAllViews()
        if (store.clips.isEmpty()) {
            list.addView(label("Nothing here yet. Copy some text.", 14f, textColor))
            return
        }
        store.clips.forEach { list.addView(card(it), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }) }
    }

    private fun card(clip: Clip): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cardColor, 12)
        setOnClickListener { onPick(clip) }
        val image = clip.image
        if (image != null) {
            addView(picture(image), LinearLayout.LayoutParams(WRAP, WRAP))
        } else {
            val preview = label(clip.text.take(300), 15f, textColor).apply {
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
            }
            addView(preview)
        }
        val actions = LinearLayout(context).apply {
            gravity = Gravity.END
            addView(
                button(if (clip.pinned) "Unpin" else "Pin") {
                    store.update { History.togglePin(it, clip.id) }
                    render()
                },
            )
            addView(
                button("Delete") {
                    store.update { History.delete(it, clip.id) }
                    render()
                },
            )
        }
        addView(actions)
    }

    private fun label(value: String, size: Float, color: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        setPadding(dp(12), dp(10), dp(12), dp(4))
    }

    private fun button(value: String, action: () -> Unit) = label(value, 13f, accent).apply {
        minHeight = dp(48)
        minWidth = dp(64)
        gravity = Gravity.CENTER
        setOnClickListener { action() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val MATCH = LayoutParams.MATCH_PARENT
        private const val WRAP = LayoutParams.WRAP_CONTENT

        fun layoutParams(context: Context): WindowManager.LayoutParams {
            var flags = 0
            // Release builds block screenshots and screen recording of the history.
            if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) {
                flags = WindowManager.LayoutParams.FLAG_SECURE
            }
            return WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT,
            )
        }
    }
}
