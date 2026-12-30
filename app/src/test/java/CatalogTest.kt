package com.bogdash.swagplayer

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    private fun row(id: String) = """{"musicResponsiveListItemRenderer":{
      "playlistItemData":{"videoId":"$id"},
      "flexColumns":[
        {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Пример"}]}}},
        {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Автор"},{"text":" • 3:10"}]}}}
      ]}}"""

    private fun catalog(vararg rows: String) = JSONObject("""{"contents":{"tabbedSearchResultsRenderer":{
        "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
        {"musicShelfRenderer":{"contents":[${rows.joinToString()}]}}]}}}}]}}}""")

    @Test fun duplicateAndBroken() {
        val item = row("ab_123456-7")
        assertEquals(listOf(Hit("ab_123456-7", "Пример", "Автор • 3:10")),
            Catalog.parse(catalog("{}", item, item, row("../x"))))
    }
    @Test fun titleEndpoint() {
        val r = row("invalid").replace(""""text":"Пример"""",
            """"text":"Пример","navigationEndpoint":{"watchEndpoint":{"videoId":"abcdefghijk"}}""")
        assertEquals("abcdefghijk", Catalog.parse(catalog(r)).single().id)
    }
    @Test fun empty() = assertTrue(Catalog.parse(JSONObject()).isEmpty())
    @Test fun limit() = assertEquals(30, Catalog.parse(catalog(*(1..50).map {
        row(it.toString().padStart(11, '0'))
    }.toTypedArray())).size)
    @Test fun encoded() = assertEquals("https://music.youtube.com/search?q=%D0%AF%20%26%20%23%2B",
        Catalog.searchUrl("  Я   & #+ "))
    @Test(expected = IllegalArgumentException::class)
    fun invalidLink() { Catalog.watch("anything&x=") }
}
