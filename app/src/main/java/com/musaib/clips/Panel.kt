package com.musaib.clips

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.util.concurrent.Executor

/** The bottom sheet listing the history. */
@SuppressLint("ViewConstructor")
class Panel(
    context: Context,
    private val store: Store,
    private val io: Executor,
    private val onPick: (Clip) -> Unit,
    private val onShare: (String) -> Unit,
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
    private val backCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) OnBackInvokedCallback { onClose() } else null

    private var query = ""
    private var readClipboard = false

    private val undoText = label("", 14f, textColor)
    private var beforeRemoval = emptyList<Clip>()
    private val undoBar = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        addView(undoText, LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(
            button(R.string.undo) {
                store.update { History.restore(beforeRemoval, it) }
                visibility = View.GONE
                render()
            },
        )
    }

    private val sheet: LinearLayout

    init {
        setBackgroundColor(0x66000000)
        setOnClickListener { onClose() }

        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(
                label(context.getString(R.string.panel_title), 18f, textColor).apply { isAccessibilityHeading = true },
                LinearLayout.LayoutParams(0, WRAP, 1f),
            )
            addView(button(R.string.clear_all) { remove(R.string.cleared, History::clear) })
        }
        val search = EditText(context).apply {
            setHint(R.string.search)
            textSize = 15f
            setTextColor(textColor)
            setHintTextColor(textColor and 0x00FFFFFF or 0x99000000.toInt())
            background = rounded(cardColor, 12)
            setPadding(dp(12), 0, dp(12), 0)
            gravity = Gravity.CENTER_VERTICAL
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            addTextChangedListener(
                object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit

                    override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                        query = s.toString()
                        render()
                    }

                    override fun afterTextChanged(s: Editable) = Unit
                },
            )
        }
        sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            background = rounded(sheetColor, 20)
            isClickable = true
            // Takes the initial focus, so the keyboard only opens when the search box is tapped.
            isFocusableInTouchMode = true
            addView(header)
            addView(search, LinearLayout.LayoutParams(MATCH, dp(48)))
            addView(ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
            addView(undoBar)
        }
        addView(sheet, LayoutParams(MATCH, 0, Gravity.BOTTOM))
        sheet.requestFocus()
        render()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Shrinks to fit above the keyboard while searching.
        val wanted = (resources.displayMetrics.heightPixels * 0.55f).toInt()
        sheet.layoutParams.height = minOf(wanted, MeasureSpec.getSize(heightMeasureSpec) - paddingBottom)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        // Overlay windows are not resized for the keyboard on their own.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setPadding(0, 0, 0, insets.getInsets(WindowInsets.Type.ime()).bottom)
        }
        return super.onApplyWindowInsets(insets)
    }

    private fun remove(message: Int, change: (List<Clip>) -> List<Clip>) {
        val before = store.clips
        store.update(change)
        if (store.clips == before) return
        beforeRemoval = before
        undoText.setText(message)
        undoBar.visibility = View.VISIBLE
        render()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && !readClipboard) {
            readClipboard = true
            onFocused()
            render()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP) onClose()
        return true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback!!)
        }
    }

    override fun onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(backCallback!!)
        }
        super.onDetachedFromWindow()
    }

    private fun decode(name: String): Bitmap? {
        val bytes = store.readImage(name) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > THUMBNAIL_PIXELS) inSampleSize *= 2
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /** Decrypting and decoding happen in the background so opening the panel never stutters. */
    private fun picture(name: String) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_START
        adjustViewBounds = true
        minimumHeight = dp(96)
        maxHeight = dp(120)
        setPadding(dp(12), dp(12), dp(12), 0)
        contentDescription = context.getString(R.string.copied_image)
        if (name in thumbnails) {
            setImageBitmap(thumbnails[name])
        } else {
            io.execute {
                val bitmap = decode(name)
                post {
                    thumbnails[name] = bitmap
                    setImageBitmap(bitmap)
                }
            }
        }
    }

    fun render() {
        list.removeAllViews()
        val shown = History.search(store.clips, query)
        if (shown.isEmpty()) {
            val message = if (store.clips.isEmpty()) R.string.empty else R.string.no_matches
            list.addView(label(context.getString(message), 14f, textColor))
            return
        }
        shown.forEach { list.addView(card(it), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }) }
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
                button(if (clip.pinned) R.string.unpin else R.string.pin) {
                    store.update { History.togglePin(it, clip.id) }
                    render()
                },
            )
            if (image != null) addView(button(R.string.share) { onShare(image) })
            addView(button(R.string.delete) { remove(R.string.deleted) { History.delete(it, clip.id) } })
        }
        addView(actions)
    }

    private fun label(value: String, size: Float, color: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        setPadding(dp(12), dp(10), dp(12), dp(4))
    }

    private fun button(textId: Int, action: () -> Unit) = label(context.getString(textId), 13f, accent).apply {
        // Screen readers announce it as a button.
        accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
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
        private const val THUMBNAIL_PIXELS = 600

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
            ).apply {
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitInsetsTypes = WindowInsets.Type.systemBars()
                }
            }
        }
    }
}
