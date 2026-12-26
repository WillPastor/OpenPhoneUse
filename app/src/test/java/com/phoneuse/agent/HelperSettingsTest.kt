package com.phoneuse.agent

import com.phoneuse.model.InputItem
import com.phoneuse.screen.Bounds
import com.phoneuse.screen.CompressedScreen
import com.phoneuse.screen.ScreenSnapshot
import com.phoneuse.screen.TreeCompressor
import com.phoneuse.screen.UiNode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The quick helper reads settings pages for the main model. It must never change what is on them. */
class HelperSettingsTest {
    private val settings = "com.android.settings"
    private val switch = "android.widget.Switch"
    private val option = "android.widget.RadioButton"
    private val checkbox = "android.widget.CheckBox"

    /** A row as One UI's Settings reports it: the row takes the click, and the control in it has no label of its own. */
    private fun row(i: Int, title: String, control: String? = null, ownLabel: String? = null, top: Int = 100 + 200 * i) = UiNode(
        0, listOf(0, i), "android.widget.LinearLayout", ownLabel, null, null, null, Bounds(0, top, 1080, top + 160), clickable = true,
        children = listOfNotNull(
            UiNode(0, listOf(0, i, 0), "android.widget.TextView", title, null, null, null, Bounds(60, top + 40, 700, top + 110)),
            control?.let {
                UiNode(0, listOf(0, i, 1), it, null, null, null, null, Bounds(900, top + 40, 1020, top + 110),
                    clickable = it == switch, checkable = true, checked = true)
            },
        ),
    )

    private fun page(vararg rows: UiNode, app: String = settings) = ScreenSnapshot(app, 1080, 2400, listOf(
        UiNode(0, emptyList(), "android.widget.FrameLayout", null, null, null, null, Bounds(0, 0, 1080, 2400), children = listOf(
            UiNode(0, listOf(0), "androidx.recyclerview.widget.RecyclerView", null, null, null, null, Bounds(0, 0, 1080, 2400),
                scrollable = true, children = rows.toList()),
        )),
    ))

    private fun CompressedScreen.at(vararg path: Int) = elements.entries.single { it.value.path == path.toList() }.key

    private class Outcome(val result: ToolResult, val touches: List<String>, val cards: Int)

    private suspend fun act(page: ScreenSnapshot, tool: String, args: String, fromHelper: Boolean = true): Outcome {
        val device = FakeDeviceController(listOf(page))
        val gate = FakeUserGate()
        val result = ToolExecutor(device, gate)
            .execute(InputItem.FunctionCall("c1", tool, declared(tool, args)), TreeCompressor.compress(page), fromHelper)
        return Outcome(result, device.calls.filter { it.startsWith("tap(") || it.startsWith("longPress(") || it.startsWith("swipe(") },
            gate.confirms.size)
    }

    private suspend fun assertLeftAlone(page: ScreenSnapshot, tool: String, args: String) {
        val o = act(page, tool, args)
        assertTrue("$tool $args: ${o.result.output}", "touching that can change a setting" in o.result.output)
        assertEquals("$tool $args", emptyList<String>(), o.touches)
        assertEquals("$tool $args asked the user about a step that never runs", 0, o.cards)
    }

    private suspend fun assertTouched(page: ScreenSnapshot, tool: String, args: String, fromHelper: Boolean = true) {
        val o = act(page, tool, args, fromHelper)
        assertTrue("$tool $args: ${o.result.output}", o.result.output.startsWith("OK") || o.result.output.startsWith("1. $tool: OK"))
        assertEquals("$tool $args", 1, o.touches.size)
    }

    private val protection = page(row(0, "Accidental touch protection", switch), row(1, "Font size and style"))
    private val onScreen = TreeCompressor.compress(protection)

    /** Every way to touch the first row or its switch. */
    private val touches = listOf(
        "tap" to """{"index":${onScreen.at(0, 0)}}""",
        "tap" to """{"index":${onScreen.at(0, 0, 1)}}""",
        "tap" to """{"index":${onScreen.at(0, 0)},"risk":"change"}""",
        "tap" to """{"x":300,"y":180}""",
        "tap" to """{"x":960,"y":180}""",
        "long_press" to """{"index":${onScreen.at(0, 0)}}""",
        "swipe" to """{"x1":300,"y1":180,"x2":304,"y2":183}""",
        "swipe" to """{"x1":1000,"y1":180,"x2":910,"y2":184}""",
    )

    @Test fun theHelperCannotFlipASwitchHoweverItTouchesIt() = runTest {
        for ((tool, args) in touches) assertLeftAlone(protection, tool, args)
        assertLeftAlone(protection, "batch", """{"actions":[{"tool":"tap","args":{"target":"Accidental touch protection"}}]}""")
    }

    @Test fun theMainModelStillCan() = runTest {
        for ((tool, args) in touches.filter { "risk" !in it.second }) assertTouched(protection, tool, args, fromHelper = false)
    }

    @Test fun theHelperStillOpensAndScrollsEverythingElse() = runTest {
        assertTouched(protection, "tap", """{"index":${onScreen.at(0, 1)}}""")
        // Starting on a switch is no matter when the list scrolls under it.
        assertTouched(protection, "swipe", """{"x1":960,"y1":180,"x2":962,"y2":1400}""")
        // Paging sideways is no matter either, whether it starts on the row's text or on the list between two rows.
        assertTouched(protection, "swipe", """{"x1":800,"y1":180,"x2":100,"y2":182}""")
        assertTouched(protection, "swipe", """{"x1":800,"y1":280,"x2":100,"y2":282}""")
    }

    @Test fun aTextInsideTheRowPassesItsTouchToTheRow() = runTest {
        // A row with a label of its own leaves its texts as elements of their own, and they take no click themselves.
        val page = page(row(0, "Accidental touch protection", switch, ownLabel = "Accidental touch protection, on"))
        assertLeftAlone(page, "tap", """{"index":${TreeCompressor.compress(page).at(0, 0, 0)}}""")
    }

    @Test fun aSwitchBelowTheEdgeOfTheScreenStillCounts() = runTest {
        val page = page(row(0, "Accidental touch protection", switch, top = 2370))
        val seen = TreeCompressor.compress(page)
        assertTrue("the switch itself is not listed", seen.elements.values.none { it.checkable })
        assertLeftAlone(page, "tap", """{"index":${seen.at(0, 0)}}""")
    }

    @Test fun aSwitchDrawnByComposeCounts() = runTest {
        // Compose reports the whole row as one checkable plain View.
        val row = row(0, "Dark theme").copy(className = "android.view.View", checkable = true, checked = true)
        assertLeftAlone(page(row, app = "com.app"), "tap", """{"index":${TreeCompressor.compress(page(row)).at(0, 0)}}""")
    }

    @Test fun anOptionInSettingsAppliesAtOnceButElsewhereItIsOnlyASelection() = runTest {
        for (control in listOf(option, checkbox)) {
            val rows = row(0, "Vibrate", control)
            val index = TreeCompressor.compress(page(rows)).at(0, 0)
            assertLeftAlone(page(rows), "tap", """{"index":$index}""")
            // Picking several photos or going through filters is the helper's kind of work.
            assertTouched(page(rows, app = "com.app"), "tap", """{"index":$index}""")
        }
    }
}
