package com.simats.smartengrave

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore

object GcodeStorage {

    fun saveToDownloads(context: Context, gcodeText: String): Uri? {
        return try {
            val fileName = "SmartEngrave_${System.currentTimeMillis()}.nc"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }

            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(gcodeText.toByteArray())
                    out.flush()
                }
            }
            uri
        } catch (_: Exception) {
            null
        }
    }
}