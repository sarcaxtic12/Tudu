package com.hyder.tudu.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.hyder.tudu.shared.AppUpdateBridge
import com.hyder.tudu.shared.AppUpdateInstallResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Android in-app self-updater that downloads the latest signed release APK from labserver,
 * verifies its SHA-256 checksum, caches the verified APK across cancelled install dialogs,
 * and launches the system package installer via [FileProvider].
 */
class AndroidAppUpdateBridge(
    private val appContext: Context,
) : AppUpdateBridge {

    override val canSelfUpdate: Boolean = true

    private fun cachedApkFile(): File {
        val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        return File(updatesDir, "tudu-update.apk")
    }

    private fun computeSha256(file: File): String? {
        if (!file.isFile || file.length() <= 0L) return null
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xFF) }
        }.getOrNull()
    }

    private fun isFileVerified(apkFile: File, expectedSha256: String?): Boolean {
        if (!apkFile.isFile || apkFile.length() <= 0L) return false
        val expected = expectedSha256?.trim()?.lowercase()
        if (expected.isNullOrBlank()) return true
        return computeSha256(apkFile) == expected
    }

    private fun ensureInstallPermissionOrPrompt(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(settingsIntent)
            return false
        }
        return true
    }

    private fun launchPackageInstaller(apkFile: File): AppUpdateInstallResult {
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(installIntent)
        return AppUpdateInstallResult.InstallerLaunched
    }

    override suspend fun isUpdateDownloaded(expectedSha256: String?): Boolean =
        withContext(Dispatchers.IO) {
            isFileVerified(cachedApkFile(), expectedSha256)
        }

    override suspend fun installDownloadedApk(expectedSha256: String?): AppUpdateInstallResult {
        if (!ensureInstallPermissionOrPrompt()) {
            return AppUpdateInstallResult.PermissionRequired
        }
        return withContext(Dispatchers.IO) {
            val apkFile = cachedApkFile()
            if (!isFileVerified(apkFile, expectedSha256)) {
                if (apkFile.exists()) apkFile.delete()
                return@withContext AppUpdateInstallResult.Failed("Downloaded package is missing or outdated. Please download again.")
            }
            runCatching { launchPackageInstaller(apkFile) }
                .getOrElse { e -> AppUpdateInstallResult.Failed(e.message ?: "Could not open package installer") }
        }
    }

    override suspend fun downloadAndInstall(
        apkUrl: String,
        bearerToken: String,
        expectedSha256: String?,
        onProgress: (Float) -> Unit,
    ): AppUpdateInstallResult {
        if (!ensureInstallPermissionOrPrompt()) {
            return AppUpdateInstallResult.PermissionRequired
        }

        return withContext(Dispatchers.IO) {
            val apkFile = cachedApkFile()
            // Skip re-downloading if the exact verified APK is already cached on disk.
            if (isFileVerified(apkFile, expectedSha256)) {
                onProgress(1f)
                return@withContext runCatching { launchPackageInstaller(apkFile) }
                    .getOrElse { e -> AppUpdateInstallResult.Failed(e.message ?: "Could not open package installer") }
            }

            val tempFile = File(apkFile.parentFile, "tudu-update.apk.tmp")
            var connection: HttpURLConnection? = null
            try {
                if (tempFile.exists()) {
                    tempFile.delete()
                }
                val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    setRequestProperty("Authorization", "Bearer ${bearerToken.trim()}")
                }
                connection = conn

                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    tempFile.delete()
                    return@withContext AppUpdateInstallResult.Failed("Download failed (HTTP $code)")
                }

                val totalBytes = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(16 * 1024)
                var bytesRead = 0L
                var lastReportedProgress = -1f

                onProgress(0f)
                conn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            bytesRead += read
                            if (totalBytes > 0L) {
                                val progress = (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                if (progress - lastReportedProgress >= 0.01f || progress >= 1f) {
                                    lastReportedProgress = progress
                                    onProgress(progress)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(1f)

                val expected = expectedSha256?.trim()?.lowercase()
                if (!expected.isNullOrBlank()) {
                    val computedSha256 = digest.digest().joinToString("") { byte ->
                        "%02x".format(byte.toInt() and 0xFF)
                    }
                    if (computedSha256 != expected) {
                        tempFile.delete()
                        return@withContext AppUpdateInstallResult.Failed("APK checksum verification failed")
                    }
                }

                if (apkFile.exists()) {
                    apkFile.delete()
                }
                if (!tempFile.renameTo(apkFile)) {
                    tempFile.copyTo(apkFile, overwrite = true)
                    tempFile.delete()
                }

                launchPackageInstaller(apkFile)
            } catch (c: CancellationException) {
                tempFile.delete()
                throw c
            } catch (e: Exception) {
                tempFile.delete()
                AppUpdateInstallResult.Failed(e.message ?: "Update download failed")
            } finally {
                connection?.disconnect()
            }
        }
    }
}
