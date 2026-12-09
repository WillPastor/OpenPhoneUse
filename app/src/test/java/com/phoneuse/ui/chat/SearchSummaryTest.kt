package com.phoneuse.ui.chat

import com.phoneuse.cards.SourceLink
import com.phoneuse.chat.CardsColumn
import com.phoneuse.chat.ReplyExtras
import com.phoneuse.chat.SearchDetail
import com.phoneuse.i18n.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSummaryTest {
    private val forecast = SourceLink("River forecast", "https://example.org/forecast")
    private val gauge = SourceLink("Gauge readings", "https://example.org/gauge")
    private val news = SourceLink("Local news", "https://news.example.org/")

    private fun reopened(extras: ReplyExtras) = searchSummary(CardsColumn.decode(CardsColumn.encode(emptyList(), extras)).second)

    @Test fun sameTitledLinksWhoseParametersDifferInValueKeepTheirOwnRows() {
        val a = SourceLink("Forecast", "https://example.org/forecast?station=A&utm_source=openai")
        val b = SourceLink("Forecast", "https://example.org/forecast?station=B&utm_source=openai")
        val summary = reopened(ReplyExtras(
            webSearches = 2, sources = listOf(a, b),
            searchDetails = listOf(SearchDetail(listOf("station A"), listOf(a)), SearchDetail(listOf("station B"), listOf(b))),
        ))
        assertEquals(listOf(a, b), summary.pages)
        assertEquals(listOf("station A", "station B"), summary.queries)
    }

    @Test fun linksWithTheSameTitleAndPageShowAsOneRowAndOtherPagesStaySeparate() {
        val url = "https://science.nasa.gov/mission/mars-2020-perseverance/"
        val first = SourceLink("Mars 2020: Perseverance Rover - NASA Science", url + "?utm_source=openai")
        val duplicate = first.copy(url = url + "?ICID=ref_fark&utm_source=openai")
        val other = SourceLink("Landing day timeline - NASA Science", url + "?article=landing&utm_source=openai")
        val summary = reopened(ReplyExtras(
            webSearches = 1, sources = listOf(first, duplicate, other),
            searchDetails = listOf(SearchDetail(listOf("Perseverance rover Mars landing date"), listOf(first, duplicate))),
        ))
        assertEquals(listOf(first, other), summary.pages)
        assertEquals("출처 2개", summary.buttonLabel)
    }

    @Test fun listsCitedPagesOnceAndEachReportedQueryOnceInOrder() {
        val first = SearchDetail(listOf("site:example.org river forecast", " gauge height "), listOf(forecast.copy(title = "Search result"), news))
        val second = SearchDetail(listOf("gauge height", "", "gauge history"), listOf(gauge))
        val summary = searchSummary(ReplyExtras(
            webSearches = 2, sources = listOf(forecast, gauge, forecast), searchDetails = listOf(first, second),
        ))
        assertEquals(2, summary.count)
        // A search result the answer did not cite (news) is not a row.
        assertEquals(listOf(forecast, gauge), summary.pages)
        assertEquals(listOf("site:example.org river forecast", "gauge height", "gauge history"), summary.queries)
    }

    @Test fun aSearchThatCitedNoPageStillOpensItsQueries() {
        val summary = searchSummary(ReplyExtras(webSearches = 1, searchDetails = listOf(SearchDetail(listOf("weather"), listOf(forecast)))))
        assertTrue(summary.pages.isEmpty())
        assertEquals(listOf("weather"), summary.queries)
        assertTrue(summary.hasDetails)
        assertEquals("웹 검색 1회", summary.buttonLabel)
    }

    @Test fun equivalentUrlsFromSavedRepliesAreOneRowAndDistinctFragmentsStaySeparate() {
        val first = SourceLink("example.org", "https://EXAMPLE.org:443/forecast#today")
        val titled = SourceLink("River forecast", "https://example.org/forecast#today")
        val tomorrow = SourceLink("Tomorrow", "https://example.org/forecast#tomorrow")
        val summary = reopened(ReplyExtras(
            webSearches = 1, sources = listOf(first, titled, tomorrow),
            searchDetails = listOf(SearchDetail(listOf("river"), listOf(titled))),
        ))
        assertEquals(listOf(first.copy(title = titled.title), tomorrow), summary.pages)
    }

    @Test fun legacyRepliesCanHaveJustACountOrJustCitations() {
        val countOnly = searchSummary(ReplyExtras(webSearches = 3))
        assertEquals(3, countOnly.count)
        assertFalse(countOnly.hasDetails)
        assertEquals("웹 검색 3회", countOnly.searchLabel)
        val citationsOnly = searchSummary(ReplyExtras(sources = listOf(forecast)))
        assertEquals(0, citationsOnly.count)
        assertEquals(listOf(forecast), citationsOnly.pages)
        assertTrue(citationsOnly.queries.isEmpty())
        assertEquals("출처 1개", citationsOnly.buttonLabel)
    }

    @Test fun labelsInEnglish() {
        val korean = Lang.korean
        Lang.korean = false
        try {
            assertEquals("1 web search", searchSummary(ReplyExtras(webSearches = 1)).searchLabel)
            val summary = searchSummary(ReplyExtras(webSearches = 2, sources = listOf(forecast, gauge, news)))
            assertEquals("2 web searches", summary.searchLabel)
            assertEquals("Sources · 3", summary.buttonLabel)
        } finally {
            Lang.korean = korean
        }
    }

    @Test fun reopenedSearchMatchesTheOpenAiTagAndPreservesOtherQueryParametersAndFragments() {
        val url = "https://example.org/forecast?station=a%26b&day=Sat&day=Sun"
        val result = SourceLink("Forecast", "$url#details")
        // Another title, so the look-alike rule is not what joins the tagged link to the untagged one.
        val citation = SourceLink("Weekend forecast", "$url&utm_source=openai#details")
        val otherCitations = listOf(
            result.copy(url = "$url&utm_source=newsletter#details"),
            result.copy(url = "$url&utm_source=openai-labs#details"),
            result.copy(url = "$url&utm_campaign=openai#details"),
            result.copy(url = "$url&utm_source=openai#outlook"),
            result.copy(url = "https://example.org/forecast?station=a%26b&day=Sun&utm_source=openai#details"),
        ).mapIndexed { i, link -> link.copy(title = "Forecast ${i + 2}") } // distinct titles, so only URL matching is tested
        // The untagged address and its OpenAI-tagged form are one page: the first link and title are kept.
        val summary = reopened(ReplyExtras(
            webSearches = 1,
            sources = listOf(result, citation) + otherCitations,
            searchDetails = listOf(SearchDetail(listOf("Saturday and Sunday"), listOf(result))),
        ))
        assertEquals(listOf(result) + otherCitations, summary.pages)
    }
}
