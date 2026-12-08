package com.phoneuse.ui.chat

import com.phoneuse.cards.SourceLink
import com.phoneuse.chat.ReplyExtras
import com.phoneuse.chat.SearchDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSummaryTest {
    private val forecast = SourceLink("River forecast", "https://example.org/forecast")
    private val gauge = SourceLink("Gauge readings", "https://example.org/gauge")
    private val news = SourceLink("Local news", "https://news.example.org/")

    @Test fun groupsOnlyCitedSourcesThatTheProviderLinkedToOneQuery() {
        val first = SearchDetail(listOf("river forecast"), listOf(forecast.copy(title = "Search result"), news))
        val second = SearchDetail(listOf("gauge height", "gauge history"), listOf(gauge))
        val summary = searchSummary(ReplyExtras(
            webSearches = 2, sources = listOf(forecast, gauge, forecast), searchDetails = listOf(first, second),
        ))
        assertEquals(2, summary.count)
        assertEquals(2, summary.sourceCount)
        assertEquals(listOf("river forecast", "gauge height", "gauge history"), summary.byQuery.keys.toList())
        assertEquals(listOf(forecast), summary.byQuery.getValue("river forecast"))
        assertTrue(summary.byQuery.getValue("gauge height").isEmpty())
        assertTrue(summary.byQuery.getValue("gauge history").isEmpty())
        assertEquals(listOf(gauge), summary.answerSources)
    }

    @Test fun keepsQueriesWhenNoSourcesAreCited() {
        val search = SearchDetail(listOf("weather"), listOf(forecast))
        val summary = searchSummary(ReplyExtras(webSearches = 1, searchDetails = listOf(search)))
        assertEquals(mapOf("weather" to emptyList<SourceLink>()), summary.byQuery)
        assertEquals(0, summary.sourceCount)
        assertTrue(summary.answerSources.isEmpty())
    }

    @Test fun legacyRepliesCanHaveJustACountOrJustCitations() {
        val countOnly = searchSummary(ReplyExtras(webSearches = 3))
        assertEquals(3, countOnly.count)
        assertTrue(countOnly.byQuery.isEmpty())
        assertTrue(countOnly.answerSources.isEmpty())
        val citationsOnly = searchSummary(ReplyExtras(sources = listOf(forecast)))
        assertEquals(0, citationsOnly.count)
        assertEquals(1, citationsOnly.sourceCount)
        assertEquals(listOf(forecast), citationsOnly.answerSources)
    }
}
