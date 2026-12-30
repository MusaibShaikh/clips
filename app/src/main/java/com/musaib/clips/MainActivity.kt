package com.musaib.clips

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** Setup screen, plus a text box to try copy and paste in. */
class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val prefs = getSharedPreferences(ClipService.PREFS, MODE_PRIVATE)

        status = TextView(this).apply { textSize = 18f }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(status)
            addView(text(getString(R.string.help)))
            addView(
                Button(context).apply {
                    setText(R.string.open_settings)
                    setOnClickListener { openAccessibilitySettings() }
                },
            )
            addView(
                Switch(context).apply {
                    setText(R.string.show_handle)
                    isChecked = prefs.getBoolean(ClipService.PREF_HANDLE, false)
                    setOnCheckedChangeListener { _, on ->
                        prefs.edit().putBoolean(ClipService.PREF_HANDLE, on).apply()
                        ClipService.instance?.refreshHandle()
                    }
                },
            )
            addView(EditText(context).apply { setHint(R.string.try_here) })
            addView(
                Button(context).apply {
                    setText(R.string.privacy_policy)
                    setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) }
                },
            )
        }
        val scroll = ScrollView(this).apply {
            fitsSystemWindows = true
            addView(content)
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')?.any { it.startsWith("$packageName/") } == true
        status.setText(if (enabled) R.string.status_on else R.string.status_off)
    }

    /** Says what accessibility access is used for, and gets agreement, before sending anyone to turn it on. */
    private fun openAccessibilitySettings() {
        val prefs = getSharedPreferences(ClipService.PREFS, MODE_PRIVATE)
        val open = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        if (prefs.getBoolean(PREF_AGREED, false)) return open()
        AlertDialog.Builder(this)
            .setTitle(R.string.disclosure_title)
            .setMessage(R.string.disclosure)
            .setPositiveButton(R.string.agree) { _, _ ->
                prefs.edit().putBoolean(PREF_AGREED, true).apply()
                open()
            }
            .setNegativeButton(R.string.not_now, null)
            .show()
    }

    private fun text(value: String) = TextView(this).apply {
        text = value
        textSize = 15f
        val gap = (8 * resources.displayMetrics.density).toInt()
        setPadding(0, gap, 0, gap)
    }

    private companion object {
        const val PREF_AGREED = "agreedToAccessibility"
        const val PRIVACY_URL = "https://github.com/MusaibShaikh/clips/blob/main/PRIVACY.md"
    }
}
