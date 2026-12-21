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
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Android in-app self-updater that downloads the latest signed release APK from labserver,
 * verifies its SHA-256 checksum, and launches the system package installer via [FileProvider].
 */
class AndroidAppUpdateBridge(
    private val appContext: Context,
) : AppUpdateBridge {

    override val canSelfUpdate: Boolean = true

    override suspend fun downloadAndInstall(
        apkUrl: String,
        bearerToken: String,
        expectedSha256: String?,
        onProgress: (Float) -> Unit,
    ): AppUpdateInstallResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(settingsIntent)
            return AppUpdateInstallResult.PermissionRequired
        }

        return withContext(Dispatchers.IO) {
            val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "tudu-update.apk")
            var connection: HttpURLConnection? = null
            try {
                if (apkFile.exists()) {
                    apkFile.delete()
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
                    apkFile.delete()
                    return@withContext AppUpdateInstallResult.Failed("Download failed (HTTP $code)")
                }

                val totalBytes = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(16 * 1024)
                var bytesRead = 0L
                var lastReportedProgress = -1f

                onProgress(0f)
                conn.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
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
                        apkFile.delete()
                        return@withContext AppUpdateInstallResult.Failed("APK checksum verification failed")
                    }
                }

                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    apkFile,
                )
                val installIntent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(installIntent)
                AppUpdateInstallResult.InstallerLaunched
            } catch (c: CancellationException) {
                apkFile.delete()
                throw c
            } catch (e: Exception) {
                apkFile.delete()
                AppUpdateInstallResult.Failed(e.message ?: "Update download failed")
            } finally {
                connection?.disconnect()
            }
        }
    }
}
