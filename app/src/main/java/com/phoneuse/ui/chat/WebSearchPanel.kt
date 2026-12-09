package com.phoneuse.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.cards.CardAction
import com.phoneuse.cards.SourceLink
import com.phoneuse.chat.ReplyExtras
import com.phoneuse.i18n.tr
import com.phoneuse.model.Citation
import com.phoneuse.model.citationUrlKey
import com.phoneuse.model.indexByUrl
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.pu
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal data class SearchSummary(
    val count: Int,
    val sourceCount: Int,
    val byQuery: Map<String, List<SourceLink>>,
    val answerSources: List<SourceLink>,
) {
    val label: String get() = listOfNotNull(
        if (count > 0) tr(if (count == 1) "1 web search" else "$count web searches", "웹 검색 ${count}회") else null,
        if (sourceCount > 0) tr(if (sourceCount == 1) "1 source cited" else "$sourceCount sources cited", "인용 출처 ${sourceCount}개") else null,
    ).joinToString(" · ")
}

/**
 * Two links to one page that a reader cannot tell apart in the list: the same title and address, where one only has
 * query parameters the other lacks (a referral tag). Links whose parameters differ in value are different pages.
 */
private fun SourceLink.looksLike(other: SourceLink): Boolean {
    if (title != other.title) return false
    val a = url.toHttpUrlOrNull() ?: return false
    val b = other.url.toHttpUrlOrNull() ?: return false
    if (a.newBuilder().query(null).build() != b.newBuilder().query(null).build()) return false
    val mine = a.encodedQuery?.split('&').orEmpty()
    val theirs = b.encodedQuery?.split('&').orEmpty()
    return mine.containsAll(theirs) || theirs.containsAll(mine)
}

internal fun searchSummary(extras: ReplyExtras): SearchSummary {
    val citations = extras.sources.map { Citation(it.title, it.url) }.indexByUrl()
        .mapValues { (_, page) -> SourceLink(page.title, page.url) }
    // Look-alike links show as one row, with the first link.
    val shown = mutableListOf<SourceLink>()
    val rowFor = citations.values.associateWith { link ->
        shown.firstOrNull { it.looksLike(link) } ?: link.also(shown::add)
    }
    val byQuery = linkedMapOf<String, MutableSet<SourceLink>>()
    val grouped = mutableSetOf<SourceLink>()
    for (search in extras.searchDetails) {
        val queries = search.queries.map(String::trim).filter(String::isNotEmpty).distinct()
        // A list of URLs returned for several queries does not identify which query found each page.
        val citedPages = if (queries.size != 1) emptyList() else
            search.sources.mapNotNull { citations[it.url.citationUrlKey()] }.map(rowFor::getValue)
        for (query in queries) byQuery.getOrPut(query) { linkedSetOf() }.addAll(citedPages)
        grouped.addAll(citedPages)
    }
    return SearchSummary(
        count = maxOf(extras.webSearches, extras.searchDetails.size),
        sourceCount = shown.size,
        byQuery = byQuery.mapValues { it.value.toList() },
        answerSources = shown.filterNot { it in grouped },
    )
}

@Composable
internal fun WebSearchPanel(extras: ReplyExtras, onCardAction: (CardAction) -> Unit) {
    val summary = remember(extras) { searchSummary(extras) }
    val hasDetails = summary.byQuery.isNotEmpty() || summary.answerSources.isNotEmpty()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val toggle = if (!hasDetails) Modifier else Modifier
        .heightIn(min = 48.dp)
        .clickable(
            role = Role.Button,
            onClickLabel = if (expanded) tr("Hide search details", "검색 상세 내용 접기") else tr("Show search details", "검색 상세 내용 펼치기"),
        ) { expanded = !expanded }
        .semantics { stateDescription = if (expanded) tr("Expanded", "펼쳐짐") else tr("Collapsed", "접힘") }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().then(toggle), verticalAlignment = Alignment.CenterVertically) {
            Icon(PuIcons.Search, null, tint = pu.textSub, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(summary.label, Modifier.weight(1f), fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = pu.text2)
            if (hasDetails) Icon(if (expanded) PuIcons.ChevronUp else PuIcons.ChevronDown, null, tint = pu.textSub, modifier = Modifier.size(16.dp))
        }
        if (expanded && hasDetails) {
            Column(Modifier.padding(start = 24.dp)) {
                for ((query, links) in summary.byQuery) {
                    SearchHeading(query)
                    for (link in links) SearchSource(link, onCardAction)
                }
                if (summary.answerSources.isNotEmpty()) {
                    SearchHeading(tr("Sources cited", "인용한 출처"))
                    for (source in summary.answerSources) SearchSource(source, onCardAction)
                }
            }
        }
    }
}

@Composable
private fun SearchHeading(text: String) {
    Text(
        text, Modifier.semantics { heading() }.padding(vertical = 4.dp),
        fontSize = 13.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = pu.text,
    )
}

@Composable
private fun SearchSource(source: SourceLink, onCardAction: (CardAction) -> Unit) {
    val url = remember(source.url) { source.url.toHttpUrlOrNull() }
    val domain = url?.host.orEmpty()
    val title = source.title.takeUnless {
        it.isBlank() || it == source.url || it.equals(domain.removePrefix("www."), ignoreCase = true)
    } ?: domain.ifBlank { source.url }
    val link = if (url == null) Modifier else Modifier.clickable(
        role = Role.Button,
        onClickLabel = tr("Open source", "출처 열기"),
    ) { onCardAction(CardAction.OpenUrl(url.toString())) }
    Column(
        Modifier.fillMaxWidth().then(link).heightIn(min = 48.dp).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, fontSize = 13.5.sp, lineHeight = 19.sp, color = pu.text2)
        if (domain.isNotEmpty() && domain != title) Text(domain, fontSize = 12.sp, color = pu.textSub)
    }
}
