package com.lockin.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.lockin.app.BuildConfig
import com.lockin.app.model.TaskEngine
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkAssetUrl: String,
    val notes: String = ""
)

data class UpdateCheckResult(
    val ok: Boolean,
    val update: UpdateInfo? = null,
    val message: String = ""
)

object AppUpdater {
    private const val RELEASES_LATEST_API =
        "https://api.github.com/repos/peter981911/LockIn/releases/tags/latest"

    private fun openWithRedirects(
        startUrl: String,
        token: String,
        accept: String
    ): HttpURLConnection {
        var currentUrl = startUrl
        val startHost = URL(startUrl).host
        var redirects = 0

        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 7000
                readTimeout = 20000
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "LockIn-Android/${BuildConfig.VERSION_NAME}")
                if (token.isNotBlank() && URL(currentUrl).host.equals(startHost, ignoreCase = true)) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing location")
                currentUrl = loc
                redirects += 1
                continue
            }
            return conn
        }
        throw IllegalStateException("Too many redirects")
    }

    fun checkForUpdate(token: String): UpdateCheckResult {
        return try {
            val conn = openWithRedirects(RELEASES_LATEST_API, token, "application/vnd.github+json")
            val code = conn.responseCode
            if (code == 404 || code == 401 || code == 403) {
                conn.disconnect()
                val msg = if (token.isBlank()) "Add token for private repo" else "Check token access ($code)"
                return UpdateCheckResult(false, message = msg)
            }
            if (code !in 200..299) {
                conn.disconnect()
                return UpdateCheckResult(false, message = "Offline ($code)")
            }

            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()

            val release = JSONObject(body)
            val assets = release.optJSONArray("assets") ?: return UpdateCheckResult(false, message = "No release files")

            var versionUrl = ""
            var apkApiUrl = ""
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                when (a.optString("name")) {
                    "version.json" -> versionUrl = a.optString("url")
                    "app-release.apk" -> apkApiUrl = a.optString("url")
                    "app-debug.apk" -> if (apkApiUrl.isBlank()) apkApiUrl = a.optString("url")
                }
            }

            if (versionUrl.isBlank() || apkApiUrl.isBlank()) {
                return UpdateCheckResult(false, message = "No update metadata yet")
            }

            val vConn = openWithRedirects(versionUrl, token, "application/octet-stream")
            if (vConn.responseCode !in 200..299) {
                vConn.disconnect()
                return UpdateCheckResult(false, message = "Update read failed")
            }
            val vBody = BufferedReader(InputStreamReader(vConn.inputStream, Charsets.UTF_8)).use { it.readText() }
            vConn.disconnect()

            val meta = JSONObject(vBody)
            val latestCode = meta.optInt("versionCode", 0)
            val latestName = meta.optString("versionName", "latest")
            val notes = meta.optString("notes", "")

            if (TaskEngine.isUpdateAvailable(BuildConfig.VERSION_CODE, latestCode)) {
                UpdateCheckResult(
                    ok = true,
                    update = UpdateInfo(latestCode, latestName, apkApiUrl, notes),
                    message = "Update v$latestName ready"
                )
            } else {
                UpdateCheckResult(ok = true, update = null, message = "Up to date (v${BuildConfig.VERSION_NAME})")
            }
        } catch (_: Exception) {
            UpdateCheckResult(false, message = "Offline")
        }
    }

    fun downloadApk(
        context: Context,
        info: UpdateInfo,
        token: String,
        onProgress: (Int) -> Unit
    ): File? {
        return try {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(dir, "lockin-update.apk")
            if (outFile.exists()) outFile.delete()

            val conn = openWithRedirects(info.apkAssetUrl, token, "application/octet-stream")
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }

            val total = conn.contentLengthLong.coerceAtLeast(1L)
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var lastPct = -1
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                    output.flush()
                }
            }
            conn.disconnect()
            outFile
        } catch (_: Exception) {
            null
        }
    }

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    fun launchInstaller(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
