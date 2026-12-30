package com.bogdash.swagplayer

import org.junit.Assert.*
import org.junit.Test

class VideoLinkTest {
    private val key = "sample_12-3"
    @Test fun music() = assertEquals(key, VideoLink.parse("https://music.youtube.com/watch?list=a&v=$key&si=test"))
    @Test fun short() = assertEquals(key, VideoLink.parse("https://youtu.be/$key?si=test"))
    @Test fun mobile() = assertEquals(key, VideoLink.parse("https://m.youtube.com/watch?v=$key"))
    @Test fun rejectSpoof() = assertNull(VideoLink.parse("https://youtube.com.example.org/watch?v=$key"))
    @Test fun rejectInjectedID() = assertNull(VideoLink.parse("https://youtu.be/$key%22"))
    @Test fun rejectPlaylist() = assertNull(VideoLink.parse("https://music.youtube.com/playlist?list=$key"))
    @Test fun embed() = assertTrue(VideoLink.page(key).contains("https://www.youtube.com/embed/$key?"))
    @Test(expected = IllegalArgumentException::class)
    fun rejectMarkup() { VideoLink.page("<script>") }
}
