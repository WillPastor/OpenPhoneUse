package com.phoneuse.app

import com.phoneuse.cards.SourceLink
import com.phoneuse.chat.ReplyExtras
import com.phoneuse.chat.SearchDetail
import com.phoneuse.model.Citation
import com.phoneuse.model.WebSearchCall
import com.phoneuse.model.hasPageTitle

/** Collected by one run's event consumer. A retry discards only the current model turn's searches. */
internal class RunWebSearch {
    private val previous = mutableListOf<WebSearchCall>()
    private val current = mutableListOf<WebSearchCall>()
    private val cited = linkedMapOf<String, Citation>()

    val usedWebTool: Boolean get() = previous.isNotEmpty() || current.isNotEmpty()

    fun nextTurn() {
        previous += current
        current.clear()
    }

    fun retry() = current.clear()

    fun searching(call: WebSearchCall) {
        val index = if (call.id == null) -1 else current.indexOfFirst { it.id == call.id }
        if (index < 0) current += call else current[index] = current[index].updatedBy(call)
    }

    fun completed(searches: List<WebSearchCall>, citations: List<Citation>) {
        if (searches.isNotEmpty()) {
            // The completed output can supply a search missing from the stream or enrich an earlier item.
            // An ID-less call is counted once from the final output; matching by query would conflate repeats.
            val streamed = current.filter { it.id != null }.associateBy { it.id }
            current.clear()
            for (call in searches) searching(streamed[call.id]?.updatedBy(call) ?: call)
        }
        for (source in citations) {
            val first = cited[source.url]
            if (first == null || (!first.hasPageTitle() && source.hasPageTitle())) cited[source.url] = source
        }
    }

    fun snapshot(): ReplyExtras {
        val calls = (previous + current).filter { it.isSearch }
        val links = cited.mapValuesTo(linkedMapOf()) { (_, c) -> SourceLink(c.title, c.url) }
        // Some providers give a title on the search result and only a URL or hostname on the citation.
        for (call in calls) for (result in call.sources) {
            val citation = cited[result.url] ?: continue
            if (!citation.hasPageTitle() && result.hasPageTitle()) links[result.url] = SourceLink(result.title, result.url)
        }
        return ReplyExtras(
            webSearches = calls.size,
            sources = links.values.toList(),
            searchDetails = calls.map { call ->
                SearchDetail(call.queries, call.sources.mapNotNull { links[it.url] }.distinctBy { it.url })
            },
        )
    }
}
