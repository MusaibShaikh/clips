package com.musaib.clips

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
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
            addView(text(HELP))
            addView(
                Button(context).apply {
                    text = "Open accessibility settings"
                    setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                },
            )
            addView(
                Switch(context).apply {
                    text = "Show edge handle"
                    isChecked = prefs.getBoolean(ClipService.PREF_HANDLE, false)
                    setOnCheckedChangeListener { _, on ->
                        prefs.edit().putBoolean(ClipService.PREF_HANDLE, on).apply()
                        ClipService.instance?.refreshHandle()
                    }
                },
            )
            addView(
                android.widget.EditText(context).apply { hint = "Try copying and pasting here" },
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
        status.text = if (enabled) "Clips is on" else "Clips is off. Turn it on in accessibility settings."
    }

    private fun text(value: String) = TextView(this).apply {
        text = value
        textSize = 15f
        setPadding(0, 24, 0, 24)
    }

    private companion object {
        const val HELP =
            "Open the history:\n" +
                "• Turn on the accessibility shortcut for Clips in accessibility settings.\n" +
                "• Or switch on the edge handle below: while the keyboard is up, swipe the small tab on the right edge inwards (drag it up or down to move it).\n\n" +
                "Tap an item to paste it. Images paste only into apps that accept them. Pinned items survive Clear all. The last 25 others are kept, encrypted, on this phone only.\n\n" +
                "If Android says the setting is restricted: App info → ⋮ → Allow restricted settings, then try again."
    }
}
