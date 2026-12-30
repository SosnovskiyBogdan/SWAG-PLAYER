package com.bogdash.swagplayer

import java.net.URI

internal object VideoLink {
    private val id = Regex("[a-zA-Z0-9_-]{11}")
    fun valid(value: String) = id.matches(value)

    fun parse(text: String): String? {
        val url = runCatching { URI(text.trim()) }.getOrNull() ?: return null
        if (url.scheme != "https" || url.userInfo != null || url.port != -1) return null
        val path = url.rawPath ?: return null
        val value = when (url.host?.lowercase()) {
            "youtu.be" -> path.removePrefix("/")
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com" -> when {
                path == "/watch" -> url.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.drop(2)
                path.startsWith("/shorts/") -> path.removePrefix("/shorts/")
                else -> null
            }
            else -> null
        }
        return value?.takeIf(::valid)
    }

    fun page(video: String): String {
        require(valid(video))
        return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
          <meta name="referrer" content="strict-origin-when-cross-origin">
          <style>html,body,iframe{margin:0;width:100%;height:100%;border:0;background:black;display:block}</style>
          </head><body><iframe title="YouTube" allow="encrypted-media; picture-in-picture"
          src="https://www.youtube.com/embed/$video?playsinline=1&amp;controls=1"></iframe></body></html>"""
    }
}
