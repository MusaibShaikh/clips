package com.musaib.clips

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.webkit.MimeTypeMap
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Android only lets the focused app (or the keyboard) read the clipboard. This service therefore
 * takes window focus for a moment with its own overlay, both after a copy and when the panel opens.
 */
class ClipService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    private lateinit var store: Store

    private var handle: View? = null
    private var grabber: View? = null
    private var panel: Panel? = null

    private val buttonCallback = object : AccessibilityButtonController.AccessibilityButtonCallback() {
        override fun onClicked(controller: AccessibilityButtonController) = togglePanel()
    }

    private val closer = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = closePanel()
    }

    private val capture = Runnable { grabClipboard() }
    private val io = Executors.newSingleThreadExecutor()

    @SuppressLint("InlinedApi")
    override fun onServiceConnected() {
        store = Store(this)
        instance = this
        accessibilityButtonController.registerAccessibilityButtonCallback(buttonCallback)
        @Suppress("DEPRECATION")
        val filter = IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        // The flag matters from Android 13; older versions ignore it.
        registerReceiver(closer, filter, Context.RECEIVER_EXPORTED)
        refreshHandle()
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            accessibilityButtonController.unregisterAccessibilityButtonCallback(buttonCallback)
            unregisterReceiver(closer)
            main.removeCallbacksAndMessages(null)
            closePanel()
            removeGrabber()
            handle?.let { windowManager.removeView(it) }
            handle = null
        }
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    // Only used to guess that something was just copied; event contents are never stored.
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) return showHandleWithKeyboard()
        if (panel != null) return
        if (looksLikeCopy(event)) {
            main.removeCallbacks(capture)
            main.postDelayed(capture, CAPTURE_DELAY_MS)
        }
    }

    private fun looksLikeCopy(event: AccessibilityEvent): Boolean {
        val labels = (event.text + event.contentDescription).filterNotNull().map { it.toString().trim() }
        return when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED ->
                CopyDetector.isCopyClick(labels, getString(android.R.string.copy), getString(android.R.string.cut))
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED,
            AccessibilityEvent.TYPE_ANNOUNCEMENT,
            -> CopyDetector.isCopiedMessage(labels)
            // Android 13+ shows its own "copied" preview window after a copy.
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                event.packageName == "com.android.systemui" &&
                    (event.className?.contains("clipboard", ignoreCase = true) == true ||
                        labels.any { it.contains("copied", ignoreCase = true) || it.contains("clipboard", ignoreCase = true) })
            else -> false
        }
    }

    private fun showHandleWithKeyboard() {
        val typing = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        handle?.visibility = if (typing) View.VISIBLE else View.GONE
    }

    private fun isLocked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun grabClipboard() {
        if (panel != null || grabber != null || isLocked()) return
        val view = object : View(this) {
            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                if (!hasWindowFocus) return
                saveCurrentClip()
                post { removeGrabber() }
            }
        }
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Focusable on purpose. ALT_FOCUSABLE_IM leaves an open keyboard where it is.
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT,
        )
        grabber = view
        windowManager.addView(view, params)
        main.postDelayed({ if (grabber === view) removeGrabber() }, GRAB_TIMEOUT_MS)
    }

    private fun removeGrabber() {
        grabber?.let { windowManager.removeView(it) }
        grabber = null
    }

    private fun saveCurrentClip() {
        val clip = clipboard.primaryClip ?: return
        // Password managers and keyboards mark secrets with this flag.
        if (clip.description.extras?.getBoolean(EXTRA_SENSITIVE) == true) return
        // Each copy is taken in once, so a deleted item does not return while it is still on the clipboard.
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val copiedAt = clip.description.timestamp
        if (copiedAt != 0L && copiedAt == prefs.getLong(PREF_SEEN, 0L)) return
        prefs.edit().putLong(PREF_SEEN, copiedAt).apply()
        val item = clip.getItemAt(0) ?: return
        val uri = item.uri
        if (uri != null && clip.description.hasMimeType("image/*")) {
            // Our own URI means this is something we just pasted.
            if (uri.authority != ImageProvider.uri(this, "").authority) saveImage(uri)
            return
        }
        val text = item.text?.toString() ?: return
        store.update { History.add(it, text) }
        if (panel == null) store.purge()
    }

    /** Reading the clip granted us the URI, so the bytes can be copied off the main thread. */
    private fun saveImage(uri: Uri) {
        io.execute {
            try {
                val type = contentResolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: return@execute
                val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: return@execute
                val bytes = contentResolver.openInputStream(uri)?.use { readLimited(it) } ?: return@execute
                val name = store.writeImage(bytes, extension) ?: return@execute
                main.post {
                    store.update { History.addImage(it, name) }
                    if (panel == null) store.purge()
                    panel?.render()
                }
            } catch (e: Exception) {
                Log.w("Clips", "Image not copied: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun readLimited(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return out.toByteArray()
            out.write(buffer, 0, count)
            if (out.size() > MAX_IMAGE_BYTES) return null
        }
    }

    fun togglePanel() {
        if (panel != null) closePanel() else openPanel()
    }

    private fun openPanel() {
        if (isLocked()) return
        removeGrabber()
        val view = Panel(this, store, io, onPick = ::paste, onShare = ::share, onClose = ::closePanel, onFocused = ::saveCurrentClip)
        panel = view
        windowManager.addView(view, Panel.layoutParams(this))
    }

    private fun closePanel() {
        val open = panel ?: return
        windowManager.removeView(open)
        panel = null
        store.purge()
    }

    private fun share(image: String) {
        val uri = ImageProvider.uri(this, image)
        val send = Intent(Intent.ACTION_SEND)
            .setType(contentResolver.getType(uri))
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newUri(contentResolver, "Clips", uri)
        // Started while the panel is still visible, which is what allows a service to open it.
        startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        closePanel()
    }

    private fun paste(clip: Clip) {
        val image = clip.image
        clipboard.setPrimaryClip(
            if (image == null) {
                ClipData.newPlainText("Clips", clip.text)
            } else {
                ClipData.newUri(contentResolver, "Clips", ImageProvider.uri(this, image))
            },
        )
        closePanel()
        // Focus needs a moment to return to the app underneath.
        main.postDelayed({
            val field = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            val pasted = field != null && field.isEditable && field.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            if (!pasted) Toast.makeText(this, R.string.paste_manually, Toast.LENGTH_SHORT).show()
        }, PASTE_DELAY_MS)
    }

    private fun isDark() =
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** The opposite hue of the theme accent: a blue theme gives an orange tab. */
    private fun contrastColor(): Int {
        val accent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getColor(android.R.color.system_accent1_500)
        } else {
            0xFF2563EB.toInt()
        }
        val hsv = FloatArray(3)
        Color.colorToHSV(accent, hsv)
        hsv[0] = (hsv[0] + 180f) % 360f
        hsv[1] = 0.9f
        hsv[2] = if (isDark()) 1f else 0.85f
        return Color.HSVToColor(hsv)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (instance === this) refreshHandle()
    }

    /** A thin tab on the right edge, shown while the keyboard is up: swipe it inwards to open, drag it up or down to move it. */
    @SuppressLint("ClickableViewAccessibility")
    fun refreshHandle() {
        handle?.let { windowManager.removeView(it) }
        handle = null
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(PREF_HANDLE, false)) return

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val area = Rect()
        val areas = listOf(area)
        val view = object : View(this) {
            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                // Without this the system "back" gesture swallows the swipe.
                area.set(0, 0, width, height)
                systemGestureExclusionRects = areas
            }
        }
        // Contrasts with the theme; the outline covers backgrounds that happen to match.
        val pill = GradientDrawable().apply {
            setColor(contrastColor())
            setStroke(dp(1), if (isDark()) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
            cornerRadius = dp(3).toFloat()
        }
        // The window is wider than the visible pill so it stays easy to swipe.
        view.background = InsetDrawable(pill, dp(10), 0, dp(1), 0)
        view.contentDescription = getString(R.string.open_history)
        // Touches are handled below; this is for screen readers.
        view.setOnClickListener { togglePanel() }

        val params = WindowManager.LayoutParams(
            dp(20), dp(72),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            y = prefs.getInt(PREF_HANDLE_Y, -dp(120))
        }

        var downX = 0f
        var downY = 0f
        var startY = 0
        var moving = false
        view.setOnTouchListener { _, event ->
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
                        windowManager.updateViewLayout(view, params)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moving) {
                        prefs.edit().putInt(PREF_HANDLE_Y, params.y).apply()
                    } else if (downX - event.rawX > dp(24)) {
                        togglePanel()
                    }
                }
            }
            true
        }
        handle = view
        windowManager.addView(view, params)
        showHandleWithKeyboard()
    }

    companion object {
        const val PREFS = "settings"
        const val PREF_HANDLE = "handle"
        private const val PREF_HANDLE_Y = "handleY"
        private const val PREF_SEEN = "seenCopy"
        private const val EXTRA_SENSITIVE = "android.content.extra.IS_SENSITIVE"
        private const val CAPTURE_DELAY_MS = 350L
        private const val GRAB_TIMEOUT_MS = 1500L
        private const val PASTE_DELAY_MS = 300L
        private const val MAX_IMAGE_BYTES = 20 * 1024 * 1024

        // Cleared in onDestroy.
        @SuppressLint("StaticFieldLeak")
        var instance: ClipService? = null
            private set
    }
}
