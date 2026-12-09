package com.phoneuse.ui.chat

import com.phoneuse.cards.SourceLink
import com.phoneuse.chat.CardsColumn
import com.phoneuse.chat.ReplyExtras
import com.phoneuse.chat.SearchDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSummaryTest {
    private val forecast = SourceLink("River forecast", "https://example.org/forecast")
    private val gauge = SourceLink("Gauge readings", "https://example.org/gauge")
    private val news = SourceLink("Local news", "https://news.example.org/")

    @Test fun sameTitledLinksWhoseParametersDifferInValueKeepTheirOwnRows() {
        val a = SourceLink("Forecast", "https://example.org/forecast?station=A&utm_source=openai")
        val b = SourceLink("Forecast", "https://example.org/forecast?station=B&utm_source=openai")
        val extras = ReplyExtras(
            webSearches = 2, sources = listOf(a, b),
            searchDetails = listOf(SearchDetail(listOf("station A"), listOf(a)), SearchDetail(listOf("station B"), listOf(b))),
        )
        val summary = searchSummary(CardsColumn.decode(CardsColumn.encode(emptyList(), extras)).second)
        assertEquals(2, summary.sourceCount)
        assertEquals(listOf(a), summary.byQuery.getValue("station A"))
        assertEquals(listOf(b), summary.byQuery.getValue("station B"))
    }

    @Test fun linksWithTheSameTitleAndPageShowAsOneRowAndOtherPagesStaySeparate() {
        val url = "https://science.nasa.gov/mission/mars-2020-perseverance/"
        val first = SourceLink("Mars 2020: Perseverance Rover - NASA Science", url + "?utm_source=openai")
        val duplicate = first.copy(url = url + "?ICID=ref_fark&utm_source=openai")
        val other = SourceLink("Landing day timeline - NASA Science", url + "?article=landing&utm_source=openai")
        val query = "Perseverance rover Mars landing date Jezero Crater"
        val links = listOf(first, duplicate)
        val extras = ReplyExtras(webSearches = 1, sources = links + other, searchDetails = listOf(SearchDetail(listOf(query), links)))
        val stored = CardsColumn.encode(emptyList(), extras)

        val summary = searchSummary(CardsColumn.decode(stored).second)
        assertEquals(2, summary.sourceCount)
        assertEquals(listOf(first), summary.byQuery.getValue(query))
        assertEquals(listOf(other), summary.answerSources)
    }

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

    @Test fun groupsEquivalentUrlsFromSavedRepliesAndKeepsDistinctFragments() {
        val first = SourceLink("example.org", "https://EXAMPLE.org:443/forecast#today")
        val titled = SourceLink("River forecast", "https://example.org/forecast#today")
        val tomorrow = SourceLink("Tomorrow", "https://example.org/forecast#tomorrow")
        val search = SearchDetail(listOf("river"), listOf(titled))
        val extras = ReplyExtras(webSearches = 1, sources = listOf(first, titled, tomorrow), searchDetails = listOf(search))
        val stored = CardsColumn.encode(emptyList(), extras)
        val summary = searchSummary(CardsColumn.decode(stored).second)
        assertEquals(2, summary.sourceCount)
        assertEquals(listOf(first.copy(title = titled.title)), summary.byQuery.getValue("river"))
        assertEquals(listOf(tomorrow), summary.answerSources)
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

    @Test fun reopenedSearchMatchesTheOpenAiTagAndPreservesOtherQueryParametersAndFragments() {
        val url = "https://example.org/forecast?station=a%26b&day=Sat&day=Sun"
        val result = SourceLink("Forecast", "$url#details")
        val citation = result.copy(url = "$url&utm_source=openai#details")
        val otherCitations = listOf(
            result.copy(url = "$url&utm_source=newsletter#details"),
            result.copy(url = "$url&utm_source=openai-labs#details"),
            result.copy(url = "$url&utm_campaign=openai#details"),
            result.copy(url = "$url&utm_source=openai#outlook"),
            result.copy(url = "https://example.org/forecast?station=a%26b&day=Sun&utm_source=openai#details"),
        ).mapIndexed { i, link -> link.copy(title = "Forecast ${i + 2}") } // distinct titles, so only URL matching is tested
        val extras = ReplyExtras(
            webSearches = 1,
            sources = listOf(citation) + otherCitations,
            searchDetails = listOf(SearchDetail(listOf("Saturday and Sunday"), listOf(result))),
        )
        val stored = CardsColumn.encode(emptyList(), extras)
        val summary = searchSummary(CardsColumn.decode(stored).second)
        assertEquals(listOf(citation), summary.byQuery.getValue("Saturday and Sunday"))
        assertEquals(otherCitations, summary.answerSources)
    }
}
