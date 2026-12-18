package com.stammbaum.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.stammbaum.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class GitHubAssetDto(
    val name: String,
    val url: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String,
    val size: Long = 0L
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String,
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList()
)

data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkApiUrl: String,
    val apkSizeBytes: Long
)

object UpdateVersionComparator {
    fun normalize(version: String): List<Int> {
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
            .substringBefore("-")
            .substringBefore("+")
        return cleaned.split(".")
            .mapNotNull { it.toIntOrNull() }
            .ifEmpty { listOf(0) }
    }

    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remote = normalize(remoteVersion)
        val current = normalize(currentVersion)
        val maxLen = maxOf(remote.size, current.size)
        for (i in 0 until maxLen) {
            val r = remote.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    fun parseRelease(
        jsonString: String,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): AppUpdateInfo? {
        val json = Json { ignoreUnknownKeys = true }
        val release = json.decodeFromString<GitHubReleaseDto>(jsonString)
        if (release.draft || release.prerelease) return null
        val apkAsset = release.assets.firstOrNull {
            it.name.endsWith(".apk", ignoreCase = true)
        } ?: return null

        val latestClean = release.tagName.trim().removePrefix("v").removePrefix("V")
        if (!isNewer(latestClean, currentVersion)) return null

        return AppUpdateInfo(
            currentVersion = currentVersion,
            latestVersion = latestClean,
            releaseTitle = release.name.ifBlank { "Version $latestClean" },
            releaseNotes = release.body.trim(),
            apkDownloadUrl = apkAsset.browserDownloadUrl,
            apkApiUrl = apkAsset.url,
            apkSizeBytes = apkAsset.size
        )
    }
}

class AppUpdateManager(private val context: Context) {

    companion object {
        private const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/EnnoGrensemann/Stammbaum/releases/latest"
    }

    suspend fun checkForUpdate(githubToken: String? = null): Result<AppUpdateInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = githubToken?.trim().orEmpty()
                val conn = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Stammbaum-Android/${BuildConfig.VERSION_NAME}")
                    if (token.isNotEmpty()) {
                        setRequestProperty("Authorization", "Bearer $token")
                    }
                }
                try {
                    val code = conn.responseCode
                    if (code == 404) {
                        if (token.isEmpty()) {
                            throw IllegalStateException(
                                "Kein öffentliches Release gefunden (HTTP 404). Falls das Repository privat ist, hinterlege im Menü unter „GitHub Update-Token“ einen Token oder stelle das Repo auf öffentlich."
                            )
                        } else {
                            return@runCatching null
                        }
                    }
                    if (code == 401 || code == 403) {
                        throw IllegalStateException("GitHub-Zugriff abgelehnt (HTTP $code). Bitte Update-Token prüfen.")
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("GitHub API HTTP $code")
                    }
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    UpdateVersionComparator.parseRelease(body, BuildConfig.VERSION_NAME)
                } finally {
                    conn.disconnect()
                }
            }
        }

    suspend fun downloadApk(
        info: AppUpdateInfo,
        githubToken: String? = null,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(updatesDir, "Stammbaum-update.apk")
            if (outFile.exists()) outFile.delete()

            val token = githubToken?.trim().orEmpty()
            val initialUrl = if (token.isNotEmpty() && info.apkApiUrl.isNotBlank()) {
                info.apkApiUrl
            } else {
                info.apkDownloadUrl
            }

            var currentUrl = initialUrl
            var useAuthHeader = token.isNotEmpty() && info.apkApiUrl.isNotBlank()
            var conn: HttpURLConnection? = null

            try {
                // Follow redirects manually so Authorization header isn't stripped or rejected on S3
                for (redirect in 0..5) {
                    val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "Stammbaum-Android/${BuildConfig.VERSION_NAME}")
                        if (useAuthHeader) {
                            setRequestProperty("Authorization", "Bearer $token")
                            setRequestProperty("Accept", "application/octet-stream")
                        }
                    }
                    val code = c.responseCode
                    if (code in 300..399) {
                        val location = c.getHeaderField("Location")
                        c.disconnect()
                        if (location.isNullOrBlank()) {
                            throw IllegalStateException("Ungültige Weiterleitung beim Download")
                        }
                        currentUrl = location
                        useAuthHeader = false
                        continue
                    }
                    conn = c
                    break
                }

                val activeConn = conn ?: throw IllegalStateException("Zu viele Weiterleitungen")
                val code = activeConn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Download fehlgeschlagen (HTTP $code)")
                }

                val totalBytes = activeConn.contentLengthLong.takeIf { it > 0L } ?: info.apkSizeBytes
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)

                activeConn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                onProgress(1f)
                outFile
            } finally {
                conn?.disconnect()
            }
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(): Intent {
        return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildInstallIntent(apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
