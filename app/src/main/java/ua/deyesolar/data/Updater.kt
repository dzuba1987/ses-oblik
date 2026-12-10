package ua.deyesolar.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A newer release found on GitHub. [sha256] is GitHub's asset digest, when it publishes one. */
data class Release(val version: String, val apkUrl: String, val sha256: String?)

/**
 * Self-update from GitHub Releases of the public repo. Android never installs silently for a
 * sideloaded app: we download the APK and hand it to the system installer, the user confirms.
 * The installer itself rejects an APK signed with another key, so a swapped file cannot replace us.
 */
class Updater(private val context: Context) {

    /** Latest release when it is newer than [current], else null. Blocking. */
    fun check(current: String): Release? {
        val json = JSONObject(get(LATEST_URL).bufferedReader().use { it.readText() })
        val version = json.optString("tag_name").removePrefix("v")
        if (!isNewer(version, current)) return null
        val assets = json.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
        return Release(
            version = version,
            apkUrl = apk.optString("browser_download_url"),
            sha256 = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
        )
    }

    /** Downloads the APK into the app cache and checks its digest. Blocking. */
    fun download(release: Release, onProgress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "ses-oblik-${release.version}.apk")
        val conn = open(release.apkUrl)
        try {
            val total = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (release.sha256 != null && !release.sha256.equals(actual, ignoreCase = true)) {
                file.delete()
                throw DeyeException("Файл оновлення пошкоджений (контрольна сума не збігається). Спробуйте ще раз.")
            }
            return file
        } finally {
            conn.disconnect()
        }
    }

    /** Android 8+: installing needs a per-app «install unknown apps» grant from the user. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun get(url: String) = open(url).inputStream

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw DeyeException("GitHub відповів HTTP $code")
        } catch (e: IOException) {
            throw DeyeException("Немає зв'язку з GitHub: ${e.message ?: e.javaClass.simpleName}")
        }
        return conn
    }

    companion object {
        const val REPO = "dzuba1987/ses-oblik"
        private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
        const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

        /** Compares dotted versions numerically: 1.10 > 1.9, 2.0 > 1.99. */
        fun isNewer(candidate: String, current: String): Boolean {
            val a = candidate.split('.').map { it.toIntOrNull() ?: return false }
            val b = current.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
