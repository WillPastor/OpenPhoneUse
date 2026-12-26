package com.phoneuse.agent

import com.phoneuse.model.InputItem
import com.phoneuse.screen.Bounds
import com.phoneuse.screen.ScreenSnapshot
import com.phoneuse.screen.TreeCompressor
import com.phoneuse.screen.UiNode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A list that offers a scroll up wherever it is, as YouTube's results do. */
class ListTopsTest {
    private fun node(text: String?, path: List<Int>, y: Int, list: Boolean = false, rows: List<UiNode> = emptyList()) = UiNode(
        windowId = 0, path = path, className = if (list) "RecyclerView" else "Button", text = text, contentDescription = null, hint = null,
        viewId = if (list) "results" else null, bounds = if (list) Bounds(0, y, 1080, 2300) else Bounds(0, y, 1080, y + 90),
        clickable = !list, scrollable = list, moreBefore = list, moreAfter = list, children = rows,
    )

    /** [bar] stands above the list, which is element [bar].size + 1. */
    private fun page(vararg rows: String, bar: List<String> = listOf("Search"), y: Int = 300, name: String? = null) = ScreenSnapshot(
        "com.video", 1080, 2400,
        bar.mapIndexed { i, t -> node(t, listOf(i), 20 + i) } +
            node(name, listOf(bar.size), 200, list = true, rows = rows.mapIndexed { i, t -> node(t, listOf(bar.size, i), y + i * 100) }),
    )

    private val top = page("One", "Two", "Three", "Four")
    private var now = top
    private val dev = FakeDeviceController(listOf(top)).also { it.snapshotHook = { now } }
    private val executor = ToolExecutor(dev, FakeUserGate())
    private var shown = TreeCompressor.compress(top)

    /** One scroll by the model, which leads to [to]. */
    private suspend fun scroll(direction: String, to: ScreenSnapshot, index: Int? = 2): String {
        val from = now
        dev.snapshotHook = { if (dev.calls.lastIndexOf("scroll(${if (index == null) "screen" else "node"},$direction)") > start) to else from }
        start = dev.calls.size - 1
        val args = """{"direction":"$direction"${index?.let { ""","index":$it""" }.orEmpty()}}"""
        val result = executor.execute(InputItem.FunctionCall("c", "scroll", args), shown)
        now = to
        shown = checkNotNull(result.screen)
        assertTrue("the text and the screen must agree, or it is never shortened later", result.output.endsWith(shown.shownText))
        return result.output
    }
    private var start = 0

    private val String.moreAbove get() = "scrollable more-above" in this

    @Test fun aScrollUpThatMovesNothingEndsTheMark() = runTest {
        val output = scroll("up", top)
        assertTrue(output, output.startsWith("OK (no visible change)\n\n# Screen\n"))
        assertFalse(output, output.moreAbove)
        assertTrue(output, "scrollable more-below" in output)
        assertFalse(scroll("up", top, index = null).moreAbove)
    }

    @Test fun aScrollUpWithoutAnElementMeansTheOnlyList() = runTest {
        assertFalse(scroll("up", top, index = null).moreAbove)
    }

    @Test fun theMarkIsBackOnceTheListMovedAndGoneAgainAtTheTop() = runTest {
        scroll("up", top)
        assertTrue(scroll("down", page("Three", "Four", "Five", "Six")).moreAbove)
        // A filter bar slid in: the rows are lower, the last one is gone and the one before it cut short.
        assertFalse(scroll("up", page("One", "Two", "Thr", y = 370)).moreAbove)
    }

    @Test fun aListThatMovedKeepsTheMark() = runTest {
        now = page("Five", "Six", "Seven")
        shown = TreeCompressor.compress(now)
        assertTrue(scroll("up", page("Three", "Four", "Five")).moreAbove)
    }

    @Test fun aHeaderThatStaysInTheListIsNotItsTop() = runTest {
        scroll("up", page("Today", "All", "One", "Two").also { now = it; shown = TreeCompressor.compress(it) })
        assertTrue(scroll("down", page("Today", "All", "Three", "Four")).moreAbove)
        assertTrue(scroll("down", page("Today", "All", "Four")).moreAbove)
    }

    @Test fun rowsThatAllReadTheSameProveNothing() = runTest {
        val photos = page("Photo", "Photo", "Photo")
        now = photos; shown = TreeCompressor.compress(photos)
        assertTrue(scroll("up", photos).moreAbove)
    }

    @Test fun aScrollDownThatMovesNothingKeepsBothMarks() = runTest {
        val output = scroll("down", top)
        assertTrue(output, output.startsWith("OK (no visible change)"))
        assertTrue(output, "scrollable more-above more-below" in output)
    }

    /** The mark is only left out of the text: a later step still compares equal to the screen it acted on. */
    @Test fun aSecondUselessScrollIsStillSeenAsOne() = runTest {
        scroll("up", top)
        assertTrue(scroll("up", top).startsWith("OK (no visible change)"))
        assertEquals(ScreenJournal.exactPrint(TreeCompressor.compress(top)), ScreenJournal.exactPrint(shown))
    }

    @Test fun aLabelThatReadsLikeTheMarkIsLeftAlone() = runTest {
        val odd = page("One more-above", "Two", name = "News more-above")
        now = odd; shown = TreeCompressor.compress(odd)
        val output = scroll("up", odd)
        assertTrue(output, "\"News more-above\" scrollable more-below" in output && "\"One more-above\" clickable" in output)
    }
}
