package com.lordxhobo.retube.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.lordxhobo.retube.BuildConfig
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException

data class UpdateInfo(val build: Int, val name: String, val notes: String, val apkUrl: String)

/** Checks GitHub for a newer build and installs it, so no Downloader app is needed. */
object Updater {
    private const val REPO = "LordxHobo/ReTube"

    /** Returns the newer release, or null if this is the latest. Blocking. */
    fun check(): UpdateInfo? {
        val text = Http.getText(
            "https://api.github.com/repos/$REPO/releases/latest",
            mapOf("Accept" to "application/vnd.github+json")
        )
        val json = JSONObject(text)
        val build = json.optString("tag_name").removePrefix("build-").toIntOrNull() ?: return null
        if (build <= BuildConfig.VERSION_CODE) return null
        val asset = Json.objects(json.optJSONArray("assets"))
            .firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
        return UpdateInfo(
            build = build,
            name = json.optString("name").ifBlank { "ReTube build $build" },
            notes = json.optString("body").trim(),
            apkUrl = asset.getString("browser_download_url")
        )
    }

    /** Whether Android lets ReTube install APKs (Fire OS asks for this once). */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Opens the screen where the viewer allows ReTube to install apps. Returns false if there's none. */
    fun openInstallPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** Downloads the APK, reporting progress 0–1. Blocking. */
    fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "ReTube-${info.build}.apk")
        val req = Request.Builder().url(info.apkUrl).header("User-Agent", Http.DESKTOP_UA).build()
        Http.client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("Download failed (HTTP ${res.code})")
            val body = res.body ?: throw IOException("Empty download")
            val total = body.contentLength()
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
        }
        return file
    }

    /** Hands the APK to Android's installer. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
