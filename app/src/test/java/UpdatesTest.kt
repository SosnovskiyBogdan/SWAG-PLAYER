package com.bogdash.swagplayer

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UpdatesTest {
    private val hash = "a".repeat(64)
    private fun release(host: String = "github.com", digest: String = hash) = JSONObject("""
        {"tag_name":"v0.2","assets":[{"name":"SWAG-PLAYER-2.apk",
        "browser_download_url":"https://$host/$REPO/releases/download/v0.2/SWAG-PLAYER-2.apk",
        "digest":"sha256:$digest","size":5000000}]}
    """)
    @Test fun upgrade() = assertEquals(2L, Updates.select(release(), 1)?.code)
    @Test fun same() = assertNull(Updates.select(release(), 2))
    @Test fun downgrade() = assertNull(Updates.select(release(), 3))
    @Test(expected = IllegalArgumentException::class)
    fun invalidDigest() { Updates.select(release(digest = "123"), 1) }
    @Test(expected = IllegalArgumentException::class)
    fun wrongHost() { Updates.select(release("example.org"), 1) }
}
