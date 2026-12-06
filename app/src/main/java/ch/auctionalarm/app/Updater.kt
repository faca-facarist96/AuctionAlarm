package ch.auctionalarm.app

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Looks for a newer build on GitHub (release "latest", body contains "versionCode=N"). */
object Updater {
    const val APK_URL = "https://github.com/faca-facarist96/AuctionAlarm/releases/download/latest/AuctionAlarm.apk"
    private const val API_URL = "https://api.github.com/repos/faca-facarist96/AuctionAlarm/releases/tags/latest"

    fun installedVersion(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }

    /** Returns (versionCode, versionName) of the newest build, or null. Call off the main thread. */
    fun latest(): Pair<Long, String>? {
        val conn = URL(API_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        if (conn.responseCode != 200) {
            conn.disconnect()
            return null
        }
        val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val body = o.optString("body")
        val code = Regex("""versionCode=(\d+)""").find(body)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val name = Regex("""versionName=([\w.]+)""").find(body)?.groupValues?.get(1) ?: ""
        return code to name
    }
}
