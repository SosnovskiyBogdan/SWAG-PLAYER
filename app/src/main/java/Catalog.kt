package com.bogdash.swagplayer

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

internal data class Hit(val id: String, val title: String, val detail: String)

internal object Catalog {
    const val origin = "https://music.youtube.com"
    private val spaces = Regex("\\s+")
    private val video = Regex("[a-zA-Z0-9_-]{11}")
    fun clean(value: String) = value.trim().replace(spaces, " ").take(160)
    fun searchUrl(q: String) = "$origin/search?q=" + URLEncoder.encode(clean(q), "UTF-8").replace("+", "%20")
    fun watch(id: String): String {
        require(video.matches(id))
        return "$origin/watch?v=$id"
    }

    // Only parse track rows from search shelves. No playback URLs or account data.
    fun parse(root: JSONObject): List<Hit> {
        val contents = root.optJSONObject("contents") ?: return emptyList()
        val sections = (contents.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)?.optJSONObject("tabRenderer")
            ?.optJSONObject("content") ?: contents).optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return emptyList()
        val hits = linkedMapOf<String, Hit>()
        for (i in 0 until sections.length()) {
            val rows = sections.optJSONObject(i)?.optJSONObject("musicShelfRenderer")
                ?.optJSONArray("contents") ?: continue
            for (j in 0 until rows.length()) {
                val row = rows.optJSONObject(j)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                val columns = row.optJSONArray("flexColumns") ?: continue
                fun runs(index: Int) = columns.optJSONObject(index)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")?.optJSONArray("runs")
                val first = runs(0)?.optJSONObject(0) ?: continue
                val id = row.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf(video::matches)
                    ?: first.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")
                        ?.optString("videoId")?.takeIf(video::matches) ?: continue
                val title = first.optString("text").trim()
                if (title.isBlank()) continue
                val detail = runs(1)?.let { list ->
                    (0 until list.length()).joinToString("") { list.optJSONObject(it)?.optString("text").orEmpty() }
                }.orEmpty()
                hits.putIfAbsent(id, Hit(id, title, detail))
                if (hits.size == 30) return hits.values.toList()
            }
        }
        return hits.values.toList()
    }

    fun request(q: String): HttpURLConnection {
        require(clean(q).length >= 2)
        return (URL("$origin/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 4000
            readTimeout = 6000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Origin", origin)
        }
    }

    fun fetch(connection: HttpURLConnection, q: String): List<Hit> {
        val client = JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20250101.01.00").put("hl", "ru")
        val payload = JSONObject().put("context", JSONObject().put("client", client))
            .put("query", clean(q)).put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D")
        connection.outputStream.use { it.write(payload.toString().toByteArray()) }
        check(connection.responseCode == 200)
        val data = connection.inputStream.bufferedReader().use { reader ->
            val buffer = CharArray(8192)
            buildString {
                while (true) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    check(length + n <= 3000000)
                    append(buffer, 0, n)
                }
            }
        }
        return parse(JSONObject(data))
    }
}
