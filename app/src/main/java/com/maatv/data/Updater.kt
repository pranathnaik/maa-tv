package com.maatv.data

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A newer release on GitHub. */
data class Release(val version: String, val apkUrl: String, val sizeBytes: Long)

/** Checks the project's GitHub releases for a newer app, downloads it and opens the installer. */
class Updater(private val context: Context) {

    val currentVersion: String = context.packageManager.run {
        if (Build.VERSION.SDK_INT >= 33) getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") getPackageInfo(context.packageName, 0)
    }.versionName ?: "0"

    /** The latest release if it is newer than this app, otherwise null. */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        val conn = URL(LATEST).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        val body = conn.inputStream.use { it.readBytes().decodeToString() }
        val obj = Json.parseToJsonElement(body).jsonObject
        val version = obj["tag_name"]?.jsonPrimitive?.content?.removePrefix("v") ?: return@withContext null
        val apk = obj["assets"]?.jsonArray?.map { it.jsonObject }
            ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true } ?: return@withContext null
        if (!isNewer(version, currentVersion)) return@withContext null
        Release(
            version,
            apk["browser_download_url"]!!.jsonPrimitive.content,
            apk["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
        )
    }

    /** Downloads the APK into the cache, reporting progress from 0 to 1. */
    suspend fun download(release: Release, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "MaaTV-${release.version}.apk")
        val conn = URL(release.apkUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.sizeBytes
        conn.inputStream.use { input ->
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                }
            }
        }
        file
    }

    /** Hands the APK to Android's installer, which asks before installing. */
    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(context, "com.maatv.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    companion object {
        private const val LATEST = "https://api.github.com/repos/pranathnaik/maa-tv/releases/latest"

        /** Compares dotted versions number by number: 1.10.0 is newer than 1.9.2. */
        fun isNewer(candidate: String, current: String): Boolean {
            val a = candidate.split('.', '-').map { it.toIntOrNull() ?: 0 }
            val b = current.split('.', '-').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(a.size, b.size)) {
                val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
                if (d != 0) return d > 0
            }
            return false
        }
    }
}
