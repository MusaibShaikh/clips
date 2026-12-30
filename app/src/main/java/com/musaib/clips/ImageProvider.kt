package com.musaib.clips

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException

/**
 * Hands a pasted picture to the receiving app. Not exported: only an app the clipboard grants the
 * URI to can open it. The picture is decrypted into memory, never to disk.
 */
class ImageProvider : ContentProvider() {
    private val handler by lazy { Handler(HandlerThread("images").apply { start() }.looper) }

    override fun onCreate() = true

    override fun getType(uri: Uri): String? =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.lastPathSegment?.substringAfterLast('.'))

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read only")
        val bytes = read(uri)
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize() = bytes.size.toLong()

            override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                val count = minOf(size.toLong(), bytes.size - offset).toInt().coerceAtLeast(0)
                if (count > 0) bytes.copyInto(data, 0, offset.toInt(), offset.toInt() + count)
                return count
            }

            override fun onRelease() = Unit
        }
        return requireNotNull(context).getSystemService(StorageManager::class.java)
            .openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, handler)
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor {
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val size = read(uri).size
        return MatrixCursor(columns).apply {
            addRow(
                columns.map {
                    when (it) {
                        OpenableColumns.DISPLAY_NAME -> "image." + uri.lastPathSegment?.substringAfterLast('.')
                        OpenableColumns.SIZE -> size
                        else -> null
                    }
                },
            )
        }
    }

    private fun read(uri: Uri): ByteArray {
        val name = uri.lastPathSegment.orEmpty()
        if (!NAME.matches(name)) throw FileNotFoundException()
        return try {
            Vault.read(File(Store.imageDir(requireNotNull(context)), name))
        } catch (e: Exception) {
            throw FileNotFoundException()
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0

    companion object {
        private val NAME = Regex("[0-9a-f]{64}\\.[a-z0-9+]{1,8}")

        fun uri(context: Context, name: String): Uri =
            Uri.Builder().scheme("content").authority("${context.packageName}.images").appendPath(name).build()
    }
}
