package com.example.downloads

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.core.content.FileProvider
import com.example.data.DownloadedFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object DownloadStorageHelper {

    suspend fun saveBitmapScreenshot(
        context: Context,
        bitmap: Bitmap
    ): Result<DownloadedFileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "Cristalina_NOC_$stamp.png"
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            persistBytes(context, out.toByteArray(), fileName, "image/png")
        }
    }

    suspend fun saveBytesFile(
        context: Context,
        bytes: ByteArray,
        requestedName: String,
        mimeType: String
    ): Result<DownloadedFileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = sanitizeFileName(requestedName.ifBlank { "FSR_${System.currentTimeMillis()}.pdf" })
            val resolvedMime = resolveMimeType(safeName, mimeType)
            persistBytes(context, bytes, safeName, resolvedMime)
        }
    }

    suspend fun saveBase64File(
        context: Context,
        base64Raw: String,
        requestedName: String,
        mimeType: String
    ): Result<DownloadedFileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase64 = if (base64Raw.contains(",")) {
                base64Raw.substringAfter(",")
            } else {
                base64Raw
            }.trim()

            val bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
            val safeName = sanitizeFileName(requestedName.ifBlank { "cristalina_export_${System.currentTimeMillis()}.csv" })
            val resolvedMime = resolveMimeType(safeName, mimeType)
            persistBytes(context, bytes, safeName, resolvedMime)
        }
    }

    suspend fun downloadHttpUrl(
        context: Context,
        urlString: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ): Result<DownloadedFileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(urlString)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20000
                readTimeout = 30000
                if (!userAgent.isNullOrBlank()) {
                    setRequestProperty("User-Agent", userAgent)
                }
                val cookies = runCatching { CookieManager.getInstance().getCookie(urlString) }.getOrNull()
                if (!cookies.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
            }
            val status = conn.responseCode
            if (status !in 200..299) {
                conn.disconnect()
                error("Download failed with HTTP $status")
            }
            val serverDisposition = conn.getHeaderField("Content-Disposition") ?: contentDisposition
            val serverMime = conn.contentType?.substringBefore(";")?.trim() ?: mimeType
            val guessedName = URLUtil.guessFileName(urlString, serverDisposition, serverMime)
            val safeName = sanitizeFileName(guessedName)
            val resolvedMime = resolveMimeType(safeName, serverMime)
            val bytes = conn.inputStream.use { it.readBytes() }
            conn.disconnect()

            persistBytes(context, bytes, safeName, resolvedMime)
        }
    }

    private fun persistBytes(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        mimeType: String
    ): DownloadedFileItem {
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/CristalinaNOC")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create MediaStore download entry")
            resolver.openOutputStream(itemUri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: error("Unable to open output stream for download")

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            itemUri
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "downloads")
            if (!dir.exists()) dir.mkdirs()
            val uniqueFile = uniqueFileInDir(dir, fileName)
            FileOutputStream(uniqueFile).use { out ->
                out.write(bytes)
                out.flush()
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", uniqueFile)
        }

        return DownloadedFileItem(
            id = UUID.randomUUID().toString(),
            fileName = fileName,
            mimeType = mimeType,
            uriString = uri.toString(),
            sizeBytes = bytes.size.toLong(),
            timestamp = System.currentTimeMillis()
        )
    }

    fun openFile(context: Context, item: DownloadedFileItem): Boolean {
        return try {
            val uri = Uri.parse(item.uriString)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, item.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open ${item.fileName}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun shareFile(context: Context, item: DownloadedFileItem): Boolean {
        return try {
            val uri = Uri.parse(item.uriString)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${item.fileName}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun uniqueFileInDir(dir: File, name: String): File {
        val candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (true) {
            val next = File(dir, "${base}_$index$ext")
            if (!next.exists()) return next
            index++
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_')
        return cleaned.ifBlank { "cristalina_file_${System.currentTimeMillis()}" }
    }

    private fun resolveMimeType(fileName: String, fallback: String?): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val mapped = if (ext.isNotEmpty()) MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) else null
        return when {
            !fallback.isNullOrBlank() && fallback != "application/octet-stream" -> fallback
            !mapped.isNullOrBlank() -> mapped
            ext == "csv" -> "text/csv"
            else -> "application/octet-stream"
        }
    }
}
