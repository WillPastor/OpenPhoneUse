package com.phoneuse.agent

import com.phoneuse.screen.CompressedScreen
import com.phoneuse.screen.UiNode

/**
 * Lists a scroll up could not move. Some apps offer that scroll at the very top too (YouTube's results do), so the
 * list stayed marked more-above there and the model kept scrolling up. The mark is left out while the list shows
 * the rows it had then, and is back as soon as others show.
 */
internal class ListTops {
    private class Top(val app: String?, val viewId: String?, val className: String?, val rows: List<String>)

    private val tops = ArrayDeque<Top>()

    /** A scroll up of [list] (null: the screen's only list) left [screen] as it was. */
    fun reached(screen: CompressedScreen, list: UiNode?) {
        val marked = marked(screen)
        val at = if (list == null) marked.keys.singleOrNull()
            else marked.entries.firstOrNull { (_, n) -> n.windowId == list.windowId && n.path == list.path }?.key
        val node = marked[at ?: return] ?: return
        val rows = rows(screen, node)
        // Rows that all read the same ("Photo", "Photo") cannot tell the top from any other place.
        if (rows.distinct().size < 2) return
        tops += Top(screen.packageName, node.viewId, node.className, rows)
        if (tops.size > KEPT) tops.removeFirst()
    }

    /** The lists of [screen] marked more-above that are at their top. */
    fun of(screen: CompressedScreen): Set<Int> {
        if (tops.isEmpty()) return emptySet()
        return marked(screen).filterValues { node ->
            val rows = rows(screen, node)
            tops.any {
                it.app == screen.packageName && it.viewId == node.viewId && it.className == node.className && startsLike(it.rows, rows)
            }
        }.keys
    }

    private fun marked(screen: CompressedScreen) =
        screen.elements.filterValues { it.scrollable && it.moreBefore && !it.horizontal }

    private fun rows(screen: CompressedScreen, list: UiNode): List<String> = screen.elements.mapNotNull { (i, n) ->
        if (n.windowId != list.windowId || n.path.size <= list.path.size || n.path.take(list.path.size) != list.path) null
        else screen.fullLabels[i]?.takeIf { it.isNotBlank() }
    }

    /** A bar that slides in above pushes the last rows out and may cut the last one's text short; the first ones stay. */
    private fun startsLike(top: List<String>, now: List<String>): Boolean =
        now.isNotEmpty() && now.size <= top.size && now.dropLast(1) == top.take(now.size - 1) && top[now.size - 1].startsWith(now.last())

    private companion object {
        const val KEPT = 8
    }
}
