package com.phoneuse.app

import com.phoneuse.cards.SourceLink
import com.phoneuse.chat.SearchDetail
import com.phoneuse.model.Citation
import com.phoneuse.model.WebSearchCall
import org.junit.Assert.assertEquals
import org.junit.Test

class RunWebSearchTest {
    @Test fun completedItemsEnrichStreamedSearchesAndRecoverMissedCalls() {
        val web = RunWebSearch()
        val page = Citation("Exhibition hours", "https://museum.example/hours")
        val search = WebSearchCall("first", listOf("museum hours"))
        val anonymous = WebSearchCall(null, listOf("museum admission"))
        web.searching(search.copy(queries = emptyList()))
        web.searching(search)
        web.searching(anonymous)
        web.completed(
            listOf(search.copy(sources = listOf(page)), anonymous, anonymous),
            listOf(page),
        )
        val saved = web.snapshot()
        assertEquals(3, saved.webSearches)
        assertEquals(listOf("museum hours", "museum admission", "museum admission"), saved.searchDetails.flatMap { it.queries })
        assertEquals(listOf(SourceLink(page.title, page.url)), saved.searchDetails.first().sources)
    }

    @Test fun retryRemovesOnlyCurrentAttemptAndLaterCitationsCanMatchAnEarlierSearch() {
        val web = RunWebSearch()
        val page = Citation("Museum hours", "https://museum.example/hours")
        val uncited = Citation("Tickets", "https://museum.example/tickets")
        val answerOnly = Citation("City guide", "https://city.example/museums")
        val first = WebSearchCall("search", listOf("museum hours"), listOf(page, uncited))
        web.searching(first)
        web.completed(listOf(first), emptyList())
        assertEquals(emptyList<SourceLink>(), web.snapshot().searchDetails.single().sources)
        web.nextTurn()
        web.searching(WebSearchCall("search", listOf("retried query"), listOf(answerOnly)))
        web.retry()
        val next = WebSearchCall("search", listOf("admission", "memberships"))
        web.searching(next)
        web.completed(emptyList(), listOf(page.copy(title = page.url), answerOnly))
        val saved = web.snapshot()
        val link = SourceLink(page.title, page.url)
        assertEquals(listOf(link, SourceLink(answerOnly.title, answerOnly.url)), saved.sources)
        assertEquals(listOf(SearchDetail(first.queries, listOf(link)), SearchDetail(next.queries)), saved.searchDetails)
        assertEquals(2, saved.webSearches)
    }

    @Test fun aPageTitleOnTheResultReplacesTheProviderHostnameFallback() {
        val page = Citation("Museum hours", "https://www.museum.example/hours")
        for (fallback in listOf("www.museum.example", "museum.example")) {
            val web = RunWebSearch()
            val search = WebSearchCall("s", listOf("hours"), listOf(page))
            web.completed(listOf(search), listOf(page.copy(title = fallback)))
            val saved = web.snapshot()
            val link = SourceLink(page.title, page.url)
            assertEquals(listOf(link), saved.sources)
            assertEquals(listOf(link), saved.searchDetails.single().sources)
        }
    }

    @Test fun openingAPageKeepsWebUsageAndAnswerCitationsWithoutInflatingSearchCount() {
        val web = RunWebSearch()
        val page = Citation("Hours", "https://a.example/hours")
        web.searching(WebSearchCall("open", emptyList()))
        web.completed(listOf(WebSearchCall("open", emptyList(), isSearch = false)), listOf(page))
        assertEquals(true, web.usedWebTool)
        assertEquals(0, web.snapshot().webSearches)
        assertEquals(emptyList<SearchDetail>(), web.snapshot().searchDetails)
        assertEquals(listOf(SourceLink(page.title, page.url)), web.snapshot().sources)
        web.nextTurn()
        web.completed(listOf(WebSearchCall("search", emptyList())), emptyList())
        assertEquals(1, web.snapshot().webSearches)
    }
}
