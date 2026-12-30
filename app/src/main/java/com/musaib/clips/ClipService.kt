package com.musaib.clips

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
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

/**
 * Android only lets the focused app (or the keyboard) read the clipboard. This service therefore
 * takes window focus for a moment with its own overlay, both after a copy and when the panel opens.
 */
class ClipService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    private lateinit var store: Store

    private var handle: EdgeHandle? = null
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
            removeHandle()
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

    /** A picture sent from the share sheet: saved, and put on the clipboard ready to paste. */
    fun copyShared(uri: Uri, done: (Boolean) -> Unit) = saveImage(uri) { name ->
        if (name != null) clipboard.setPrimaryClip(ClipData.newUri(contentResolver, LABEL, ImageProvider.uri(this, name)))
        done(name != null)
    }

    /** The caller holds permission to read the URI, so the bytes can be copied off the main thread. */
    private fun saveImage(uri: Uri, done: (String?) -> Unit = {}) {
        io.execute {
            val name = try {
                writeImage(uri)
            } catch (e: Exception) {
                Log.w(TAG, "Image not copied: ${e.javaClass.simpleName}")
                null
            }
            main.post {
                if (name != null) {
                    store.update { History.addImage(it, name) }
                    if (panel == null) store.purge()
                    panel?.render()
                }
                done(name)
            }
        }
    }

    private fun writeImage(uri: Uri): String? {
        val type = contentResolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: return null
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: return null
        val bytes = contentResolver.openInputStream(uri)?.use { readLimited(it) } ?: return null
        return store.writeImage(bytes, extension)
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
        send.clipData = ClipData.newUri(contentResolver, LABEL, uri)
        // Started while the panel is still visible, which is what allows a service to open it.
        val chooser = Intent.createChooser(send, null)
            // Sharing out of the history should not offer to copy back into it.
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, CopyActivity::class.java)))
        startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        closePanel()
    }

    private fun paste(clip: Clip) {
        val image = clip.image
        clipboard.setPrimaryClip(
            if (image == null) {
                ClipData.newPlainText(LABEL, clip.text)
            } else {
                ClipData.newUri(contentResolver, LABEL, ImageProvider.uri(this, image))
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

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (instance === this) refreshHandle()
    }

    /** Adds or removes the edge tab to match the setting. It shows only while the keyboard is up. */
    fun refreshHandle() {
        removeHandle()
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(PREF_HANDLE, false)) return
        handle = EdgeHandle(this, prefs, ::togglePanel).also { windowManager.addView(it, it.params) }
        showHandleWithKeyboard()
    }

    private fun removeHandle() {
        handle?.let { windowManager.removeView(it) }
        handle = null
    }

    companion object {
        private const val TAG = "Clips"
        private const val LABEL = "Clips"
        const val PREFS = "settings"
        const val PREF_HANDLE = "handle"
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
