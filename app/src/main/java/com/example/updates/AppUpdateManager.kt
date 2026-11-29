package com.example.updates

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class RemoteReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val force: Boolean,
    val notes: String
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: RemoteReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersionName: String, val currentVersionCode: Int) : UpdateCheckResult()
    data class NotConfigured(val reason: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

sealed class InstallLaunchResult {
    data object Launched : InstallLaunchResult()
    data object NeedsUnknownSourcesPermission : InstallLaunchResult()
    data class Failed(val message: String) : InstallLaunchResult()
}

object AppUpdateManager {

    private const val UPDATES_CACHE_DIR = "updates"
    private const val UPDATE_APK_NAME = "cristalina-advance-update.apk"
    private const val MAX_REDIRECTS = 6

    fun currentVersionCode(): Int = BuildConfig.VERSION_CODE

    fun currentVersionName(): String = BuildConfig.VERSION_NAME

    fun defaultManifestUrl(context: Context): String =
        context.getString(R.string.default_update_manifest_url).trim()

    /**
     * Accepts either a full https://.../version.json URL or a GitHub "owner/repo" slug.
     */
    fun normalizeManifestUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("https://", ignoreCase = true)) {
            if (trimmed.contains("github.com/", ignoreCase = true) &&
                !trimmed.endsWith(".json", ignoreCase = true)
            ) {
                val slug = trimmed
                    .substringAfter("github.com/", "")
                    .trim('/')
                    .split("/")
                    .take(2)
                    .joinToString("/")
                if (slug.contains("/")) {
                    return "https://raw.githubusercontent.com/$slug/main/version.json"
                }
            }
            return trimmed
        }
        if (trimmed.startsWith("http://", ignoreCase = true)) {
            return "https://" + trimmed.removePrefix("http://")
        }
        val cleanSlug = trimmed.trim('/')
        if (cleanSlug.count { it == '/' } == 1 && !cleanSlug.contains(" ")) {
            return "https://raw.githubusercontent.com/$cleanSlug/main/version.json"
        }
        return ""
    }

    suspend fun checkForUpdate(rawManifestUrl: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val normalized = normalizeManifestUrl(rawManifestUrl)
        if (normalized.isBlank()) {
            return@withContext UpdateCheckResult.NotConfigured(
                "Set your GitHub repo (e.g. yourname/cristalina-releases) or version.json URL in Settings."
            )
        }
        if (!normalized.startsWith("https://", ignoreCase = true)) {
            return@withContext UpdateCheckResult.Error("Update URL must use HTTPS.")
        }

        val cacheBustedUrl = if (normalized.contains("?")) {
            "$normalized&t=${System.currentTimeMillis()}"
        } else {
            "$normalized?t=${System.currentTimeMillis()}"
        }

        runCatching {
            val conn = openHttpsConnectionWithRedirects(cacheBustedUrl)
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Server returned HTTP $code")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val remoteCode = json.optInt("versionCode", 0)
                val remoteName = json.optString("versionName", "").trim().ifEmpty { remoteCode.toString() }
                val apkUrl = json.optString("apkUrl", "").trim()
                val sha256 = json.optString("sha256", "").trim().lowercase(Locale.US)
                val force = json.optBoolean("force", false)
                val notes = json.optString("notes", "").trim()

                if (remoteCode <= 0 || apkUrl.isBlank()) {
                    error("Invalid version.json format (missing versionCode or apkUrl).")
                }
                if (!apkUrl.startsWith("https://", ignoreCase = true)) {
                    error("APK download URL must use HTTPS.")
                }

                if (remoteCode > BuildConfig.VERSION_CODE) {
                    UpdateCheckResult.UpdateAvailable(
                        RemoteReleaseInfo(
                            versionCode = remoteCode,
                            versionName = remoteName,
                            apkUrl = apkUrl,
                            sha256 = sha256,
                            force = force,
                            notes = notes
                        )
                    )
                } else {
                    UpdateCheckResult.UpToDate(
                        currentVersionName = BuildConfig.VERSION_NAME,
                        currentVersionCode = BuildConfig.VERSION_CODE
                    )
                }
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            UpdateCheckResult.Error(err.message ?: "Unable to check for updates.")
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        release: RemoteReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(release.apkUrl.startsWith("https://", ignoreCase = true)) {
                "APK URL must use HTTPS"
            }
            val dir = File(context.cacheDir, UPDATES_CACHE_DIR).apply { if (!exists()) mkdirs() }
            val tempFile = File(dir, "$UPDATE_APK_NAME.part")
            val finalFile = File(dir, UPDATE_APK_NAME)
            if (tempFile.exists()) tempFile.delete()

            val conn = openHttpsConnectionWithRedirects(release.apkUrl)
            try {
                val status = conn.responseCode
                if (status !in 200..299) {
                    error("APK download failed with HTTP $status")
                }
                val totalBytes = conn.contentLengthLong
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)
                var lastReportMs = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 120L) {
                                lastReportMs = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(downloaded, totalBytes)

                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                val expectedSha = release.sha256.trim().lowercase(Locale.US)
                if (expectedSha.isNotEmpty() && actualSha != expectedSha) {
                    tempFile.delete()
                    error("Security check failed: APK SHA-256 mismatch.")
                }

                if (finalFile.exists()) finalFile.delete()
                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    tempFile.delete()
                }
                finalFile
            } finally {
                conn.disconnect()
            }
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return InstallLaunchResult.Failed("Downloaded APK file is missing.")
        }
        if (!canRequestPackageInstalls(context)) {
            return InstallLaunchResult.NeedsUnknownSourcesPermission
        }
        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            InstallLaunchResult.Launched
        }.getOrElse { err ->
            InstallLaunchResult.Failed(err.message ?: "Unable to open Android package installer.")
        }
    }

    private fun openHttpsConnectionWithRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            val url = URL(currentUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 25_000
                setRequestProperty("Accept", "application/json, application/octet-stream")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", "CristalinaAdvance-Updater/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    error("Redirect without Location header (HTTP $code)")
                }
                val resolved = URL(url, location).toString()
                require(resolved.startsWith("https://", ignoreCase = true)) {
                    "Blocked insecure redirect to non-HTTPS URL"
                }
                currentUrl = resolved
            } else {
                return conn
            }
        }
        error("Too many redirects while contacting GitHub release server.")
    }
}
