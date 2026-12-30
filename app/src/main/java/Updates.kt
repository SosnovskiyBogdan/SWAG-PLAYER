package com.bogdash.swagplayer

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageInfo
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

internal const val REPO = "SosnovskiyBogdan/SWAG-PLAYER"
internal data class Update(val code: Long, val url: String, val size: Long, val digest: String)

internal fun PackageInfo.code() = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()

internal object Updates {
    private const val MAX = 150L * 1024 * 1024

    private fun <T> read(url: String, block: (java.io.InputStream) -> T): T {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 25000
        conn.setRequestProperty("User-Agent", "SWAG-PLAYER-Android")
        try {
            check(conn.responseCode == 200)
            return conn.inputStream.use(block)
        } finally {
            conn.disconnect()
        }
    }

    fun latest(current: Long): Update? {
        val json = read("https://api.github.com/repos/$REPO/releases/latest") {
            JSONObject(it.bufferedReader().readText())
        }
        return select(json, current)
    }

    internal fun select(json: JSONObject, current: Long): Update? {
        val assets = json.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val item = assets.getJSONObject(i)
            val name = item.getString("name")
            val match = Regex("""SWAG-PLAYER-([1-9][0-9]*)\.apk""").matchEntire(name) ?: continue
            val code = match.groupValues[1].toLong()
            if (code <= current) return null
            val url = item.getString("browser_download_url")
            require(url == "https://github.com/$REPO/releases/download/${json.getString("tag_name")}/$name")
            val size = item.getLong("size")
            val hash = item.getString("digest").removePrefix("sha256:")
            require(size in 1..MAX && hash.matches(Regex("[a-f0-9]{64}")))
            return Update(code, url, size, hash)
        }
        error("Missing APK")
    }

    @Synchronized fun download(context: Context, update: Update): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val tmp = File.createTempFile("download", ".part", dir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            read(update.url) { source ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= update.size)
                        out.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                    }
                    require(total == update.size)
                }
            }
            require(digest.digest().joinToString("") { "%02x".format(it) } == update.digest)
            val pm = context.packageManager
            val flags = PackageManager.GET_SIGNATURES
            val installed = pm.getPackageInfo(context.packageName, flags)
            val apk = requireNotNull(pm.getPackageArchiveInfo(tmp.path, flags))
            require(apk.packageName == installed.packageName && apk.code() == update.code && apk.code() > installed.code())
            val certs = requireNotNull(installed.signatures)
            require(certs.isNotEmpty() && certs.contentEquals(apk.signatures))
            val dest = File(dir, "player-${update.code}.apk")
            check(tmp.renameTo(dest))
            return dest
        } finally {
            tmp.delete()
        }
    }
}
