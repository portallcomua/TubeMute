package com.custom.reklamoid

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Lightweight ContentProvider that safely exposes the single downloaded APK
 * file inside cacheDir/updates to the Android package installer without adding
 * an AndroidX FileProvider dependency.
 */
class ApkFileProvider : ContentProvider() {
    companion object {
        const val UPDATE_DIR_NAME = "updates"
        const val UPDATE_FILE_NAME = "TubeMute-update.apk"

        fun authority(packageName: String): String = "$packageName.apkprovider"

        fun buildApkUri(packageName: String): Uri =
            Uri.parse("content://${authority(packageName)}/$UPDATE_FILE_NAME")
    }

    override fun onCreate(): Boolean = true

    private fun resolveValidatedApk(uri: Uri): File? {
        val ctx = context ?: return null
        val segment = uri.lastPathSegment ?: return null
        if (segment != UPDATE_FILE_NAME) return null
        val updatesDir = File(ctx.cacheDir, UPDATE_DIR_NAME)
        val target = File(updatesDir, UPDATE_FILE_NAME)
        return try {
            val dirCanon = updatesDir.canonicalPath + File.separator
            val fileCanon = target.canonicalPath
            if (fileCanon.startsWith(dirCanon) && target.exists() && target.isFile) {
                target
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") {
            throw SecurityException("Only read access is permitted")
        }
        val file = resolveValidatedApk(uri)
            ?: throw FileNotFoundException("Update APK not found")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String? {
        return if (resolveValidatedApk(uri) != null) {
            "application/vnd.android.package-archive"
        } else {
            null
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val file = resolveValidatedApk(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols, 1)
        val row = Array<Any?>(cols.size) { i ->
            when (cols[i]) {
                OpenableColumns.DISPLAY_NAME -> UPDATE_FILE_NAME
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
