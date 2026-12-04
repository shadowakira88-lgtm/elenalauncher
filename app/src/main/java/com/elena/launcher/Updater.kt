package com.elena.launcher

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Semak dan pasang kemas kini daripada GitHub Releases. */
object Updater {
    private const val REPO = "shadowakira88-lgtm/elenalauncher"

    class Info(val code: Int, val tag: String, val url: String)

    const val ACTION = "com.elena.launcher.INSTALL_RESULT"

    /** Dipanggil (thread utama) bila ada status pemasangan untuk dipaparkan. */
    @Volatile
    var listener: ((String) -> Unit)? = null

    /** Pulangkan release terbaharu, atau null jika tiada APK. Baling exception jika rangkaian gagal. */
    fun latest(): Info? {
        val body = httpGet("https://api.github.com/repos/$REPO/releases/latest")
        val j = JSONObject(body)
        val tag = j.getString("tag_name")
        val code = tag.substringAfterLast('.').toIntOrNull() ?: 0
        val assets = j.getJSONArray("assets")
        for (k in 0 until assets.length()) {
            val a = assets.getJSONObject(k)
            if (a.getString("name").endsWith(".apk")) {
                return Info(code, tag, a.getString("browser_download_url"))
            }
        }
        return null
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "ElenaLauncher")
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun download(ctx: Context, url: String, onProgress: (Int) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates")
        dir.mkdirs()
        val out = File(dir, "ElenaLauncher.apk")
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "ElenaLauncher")
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(32768)
                    var done = 0L
                    var last = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val p = (done * 100 / total).toInt()
                            if (p != last) {
                                last = p
                                onProgress(p)
                            }
                        }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        return out
    }

    /** Pulang false jika perlu kebenaran "pasang apl tidak diketahui" dahulu. */
    fun install(act: Activity, f: File): Boolean {
        if (!act.packageManager.canRequestPackageInstalls()) {
            act.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${act.packageName}"))
            )
            return false
        }
        try {
            installSession(act, f)
        } catch (e: Exception) {
            // Jalan terakhir: pemasang sistem biasa.
            val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", f)
            val i = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            act.startActivity(i)
        }
        return true
    }

    /**
     * Pasang melalui PackageInstaller session: sistem yang gantikan apl di latar belakang,
     * jadi tiada skrin pemasang yang tergantung bila apl sendiri sedang berjalan.
     */
    private fun installSession(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        val id = installer.createSession(params)
        val session = installer.openSession(id)
        try {
            apk.inputStream().use { input ->
                session.openWrite("ElenaLauncher.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val i = Intent(ctx, InstallReceiver::class.java).setAction(ACTION)
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= 31) flags = flags or PendingIntent.FLAG_MUTABLE
            val pi = PendingIntent.getBroadcast(ctx, id, i, flags)
            session.commit(pi.intentSender)
        } catch (e: Exception) {
            session.abandon()
            throw e
        } finally {
            session.close()
        }
    }
}
