package kittoku.osc.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kittoku.osc.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

internal const val GITHUB_REPO_OWNER = "PatheticNeatness"
internal const val GITHUB_REPO_NAME = "SSTPWhale"
internal const val GITHUB_REPO_URL = "https://github.com/$GITHUB_REPO_OWNER/$GITHUB_REPO_NAME"
private const val LATEST_RELEASE_API =
    "https://api.github.com/repos/$GITHUB_REPO_OWNER/$GITHUB_REPO_NAME/releases/latest"

@Serializable
internal data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
internal data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
)

internal data class AppUpdateInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
)

internal sealed interface UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

internal enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_PERMISSION,
}

internal object AppUpdater {
    private val json = Json { ignoreUnknownKeys = true }

    private fun validateHttpsUrl(rawUrl: String): URL {
        val parsed = URL(rawUrl)
        if (!parsed.protocol.equals("https", ignoreCase = true)) {
            throw SecurityException("Refusing non-HTTPS update URL: ${parsed.protocol}")
        }
        return parsed
    }

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val connection = (validateHttpsUrl(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "SSTPWhale/$currentVersion")
            }

            try {
                val code = connection.responseCode
                if (code == 404) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion)
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Error("GitHub returned HTTP $code")
                }

                val payload = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val release = json.decodeFromString<GitHubReleaseDto>(payload)
                val remoteVersion = normalizeVersion(release.tagName)
                if (remoteVersion.isEmpty()) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion)
                }

                if (!isNewerVersion(remoteVersion, currentVersion)) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion)
                }

                val apkAsset = release.assets.firstOrNull { asset ->
                    asset.name.endsWith(".apk", ignoreCase = true) &&
                        asset.name.contains("release", ignoreCase = true)
                } ?: release.assets.firstOrNull { asset ->
                    asset.name.endsWith(".apk", ignoreCase = true)
                }

                val verifiedDownloadUrl = apkAsset?.browserDownloadUrl
                    ?.trim()
                    ?.takeIf { it.startsWith("https://", ignoreCase = true) }

                val verifiedReleaseUrl = release.htmlUrl
                    .trim()
                    .takeIf { it.startsWith("https://", ignoreCase = true) }
                    ?: "$GITHUB_REPO_URL/releases"

                UpdateCheckResult.UpdateAvailable(
                    AppUpdateInfo(
                        versionName = remoteVersion,
                        tagName = release.tagName,
                        title = release.name.ifBlank { "SSTPWhale ${release.tagName}" },
                        releaseNotes = release.body.trim(),
                        releaseUrl = verifiedReleaseUrl,
                        apkDownloadUrl = verifiedDownloadUrl,
                        apkFileName = apkAsset?.name?.ifBlank { null },
                        apkSizeBytes = apkAsset?.size ?: 0L,
                    ),
                )
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        fileName: String,
        expectedBytes: Long,
        onProgress: (Float?) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.endsWith(".apk", ignoreCase = true)) {
                old.delete()
            }
        }

        val cleanedName = fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
            .trimStart('.')
            .ifBlank { "SSTPWhale-update.apk" }
        val safeName = if (cleanedName.endsWith(".apk", ignoreCase = true)) {
            cleanedName
        } else {
            "$cleanedName.apk"
        }

        val targetFile = File(updatesDir, safeName)
        val canonicalDir = updatesDir.canonicalPath
        val canonicalTarget = targetFile.canonicalPath
        if (!canonicalTarget.startsWith(canonicalDir + File.separator)) {
            throw SecurityException("Invalid update destination path")
        }

        var currentUrl = validateHttpsUrl(downloadUrl)
        var redirects = 0
        var connection: HttpURLConnection

        while (true) {
            connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "SSTPWhale/${BuildConfig.VERSION_NAME}")
            }
            val code = connection.responseCode
            if (code in 300..399 && redirects < 5) {
                val next = connection.getHeaderField("Location")
                connection.disconnect()
                if (next.isNullOrBlank()) {
                    throw IllegalStateException("Redirect without Location header")
                }
                val resolved = URL(currentUrl, next)
                currentUrl = validateHttpsUrl(resolved.toString())
                redirects += 1
            } else {
                break
            }
        }

        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Download failed with HTTP ${connection.responseCode}")
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: expectedBytes
            var downloaded = 0L
            val buffer = ByteArray(16 * 1024)

            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(targetFile).use { output ->
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (totalBytes > 0L) {
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        } else {
                            onProgress(null)
                        }
                    }
                    output.flush()
                }
            }

            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    targetFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(targetFile.absolutePath, 0)
            }
            if (archiveInfo == null) {
                targetFile.delete()
                throw IllegalStateException("Downloaded file is not a valid Android APK")
            }

            // Allow updating release -> release or installing release from debug (same base package)
            val expectedBasePkg = context.packageName.removeSuffix(".debug")
            if (archiveInfo.packageName != context.packageName && archiveInfo.packageName != expectedBasePkg) {
                targetFile.delete()
                throw SecurityException("APK package mismatch: ${archiveInfo.packageName}")
            }

            onProgress(1f)
            targetFile
        } catch (e: Throwable) {
            targetFile.delete()
            throw e
        } finally {
            connection.disconnect()
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri(),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): InstallLaunchResult {
        if (!canInstallPackages(context)) {
            return InstallLaunchResult.NEEDS_PERMISSION
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return InstallLaunchResult.LAUNCHED
    }

    internal fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V")
    }

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val remoteParts = parseVersionParts(remote)
        val currentParts = parseVersionParts(current)
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun parseVersionParts(version: String): List<Int> {
        return normalizeVersion(version)
            .substringBefore('-')
            .substringBefore('+')
            .split('.')
            .map { it.toIntOrNull() ?: 0 }
    }
}
