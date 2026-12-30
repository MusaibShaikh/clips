package com.musaib.clips

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/** "Copy with Clips" in the share sheet, for pictures in apps that offer no Copy of their own. */
class CopyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        val uri = intent.clipData?.getItemAt(0)?.uri ?: intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        // Another app chooses this URI, so it must not be able to name a file of ours.
        val shared = uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT && it.host != ImageProvider.uri(this, "").host }
        val service = ClipService.instance
        when {
            shared == null -> finishWith(R.string.copy_failed)
            service == null -> finishWith(R.string.turn_on_first)
            // Staying open until the picture is read keeps the permission to read it.
            else -> service.copyShared(shared) { copied -> finishWith(if (copied) R.string.copied else R.string.copy_failed) }
        }
    }

    private fun finishWith(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        finish()
    }
}
