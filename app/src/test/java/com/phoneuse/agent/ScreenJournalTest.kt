package com.phoneuse.agent

import com.phoneuse.screen.Bounds
import com.phoneuse.screen.CompressedScreen
import com.phoneuse.screen.ScreenSnapshot
import com.phoneuse.screen.TreeCompressor
import com.phoneuse.screen.UiNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenJournalTest {
    private fun screen(vararg texts: String) = TreeCompressor.compress(
        ScreenSnapshot(
            "viva.republica.toss", 1080, 2400,
            texts.mapIndexed { i, t ->
                UiNode(
                    windowId = 0, path = listOf(i), className = "Button", text = t, contentDescription = null,
                    hint = null, viewId = null, bounds = Bounds(0, 100 + i * 100, 500, 160 + i * 100), clickable = true,
                )
            },
        ),
    )

    @Test fun tabsVisitedBackAndForthAreNamed() {
        val j = ScreenJournal()
        val assets = screen("자산", "수익", "총자산 1,234,000원")
        val profit = screen("자산", "수익", "수익률 +3.2%")
        assertNull(j.revisit(1, "탭: 수익", profit))
        assertNull(j.revisit(2, "탭: 자산", assets))
        assertEquals(
            "Seen before: this screen looks the same as after step 1 (탭: 수익) (2 visits).",
            j.revisit(3, "탭: 수익", profit),
        )
    }

    @Test fun livePricesDoNotMakeAScreenNew() {
        val j = ScreenJournal()
        j.revisit(1, "탭: 새로고침", screen("삼성전자", "70,100원"))
        assertEquals(
            "Seen before: this screen looks the same as after step 1 (탭: 새로고침) (2 visits).",
            j.revisit(2, "탭: 새로고침", screen("삼성전자", "70,300원")),
        )
    }

    @Test fun manyVisitsNameTheLatestFour() {
        val j = ScreenJournal()
        val s = screen("자산")
        for (i in 1..6) j.revisit(i, "탭 $i", s)
        assertEquals(
            "Seen before: this screen looks the same as after step 3 (탭 3), step 4 (탭 4), step 5 (탭 5), step 6 (탭 6) and 2 more (7 visits).",
            j.revisit(7, "탭 7", s),
        )
    }

    // The home-screen loop: tapping the page indicator flips between two pages, round after round.
    @Test fun theSameStepFromTheSameScreenToTheSameScreenIsCalledALoop() {
        val j = ScreenJournal()
        val p3 = screen("4 페이지 중 3 페이지입니다", "취업알바")
        val p4 = screen("4 페이지 중 4 페이지입니다", "게임")
        assertNull(j.revisit(1, "탭: 페이지 표시", p4, from = p3))
        assertNull(j.revisit(2, "탭: 페이지 표시", p3, from = p4).takeIf { it?.contains("Loop") == true })
        val third = j.revisit(3, "탭: 페이지 표시", p4, from = p3)!!
        assertTrue(third, third.contains("Loop: step 1 did the same"))
        assertNull(j.loopRefusal("탭: 페이지 표시", p4))
        j.revisit(4, "탭: 페이지 표시", p3, from = p4)
        val refusal = j.loopRefusal("탭: 페이지 표시", p3)!!
        assertTrue(refusal, refusal.startsWith("NOT RUN: loop."))
        assertNull(j.loopRefusal("스와이프: 왼쪽", p3))
    }

    @Test fun openingDifferentItemsFromOneListIsNotALoop() {
        val j = ScreenJournal()
        val list = screen("받은편지함", "메일 하나", "메일 둘", "메일 셋")
        for ((i, item) in listOf("메일 하나", "메일 둘", "메일 셋").withIndex()) {
            val detail = screen("본문", item)
            assertNull(j.revisit(i * 2 + 1, "탭: $item", detail, from = list))
            j.revisit(i * 2 + 2, "키: back", list, from = detail)
            assertNull(j.loopRefusal("탭: ${listOf("메일 하나", "메일 둘", "메일 셋").getOrElse(i + 1) { "x" }}", list))
        }
        // Going back to the list three times is the same step each time, but it leaves from a different screen.
        assertNull(j.loopRefusal("키: back", screen("본문", "메일 넷")))
    }

    @Test fun aScrollThatNoLongerMovesIsStoppedOnTheThirdTry() {
        val j = ScreenJournal()
        val end = screen("마지막 항목")
        j.revisit(1, "스크롤: 아래", end, from = end)
        assertNull(j.loopRefusal("스크롤: 아래", end))
        j.revisit(2, "스크롤: 아래", end, from = end)
        assertTrue(j.loopRefusal("스크롤: 아래", end)!!.startsWith("NOT RUN: loop."))
    }

    // Tapping "+" until the quantity reads 5 changes only a digit each time; that is progress, not a loop.
    @Test fun aCounterGoingUpIsNotALoop() {
        val j = ScreenJournal()
        for (n in 1..4) {
            assertNull(j.loopRefusal("탭: +", screen("수량", "$n", "+")))
            j.revisit(n, "탭: +", screen("수량", "${n + 1}", "+"), from = screen("수량", "$n", "+"))
        }
    }

    @Test fun alternateButtonsCanReopenTheSameChat() {
        val j = ScreenJournal()
        val list = screen("Chats", "Me")
        val chat = screen("Me", "Compose")
        j.revisit(1, "tap avatar", chat, list)
        j.revisit(2, "back", list, chat)
        assertTrue(j.revisit(3, "tap title", chat, list)!!.contains("Repeated round trip"))
        assertNull(j.loopRefusal("type", chat))
    }

    @Test fun digestKeepsTheAppAndFirstLabels() {
        assertEquals("[earlier screen: viva.republica.toss · 자산 | 수익]", ScreenJournal.digest(screen("자산", "수익")))
    }

    @Test fun switchingAppsPreservesEachVisibleValueIncludingItsLastCharacters() {
        val labels = listOf("Current inventory: 890527", "수하물 보관함 수령 위치와 접수 번호는 B-0987-XY", "Total after discount: 1,290.05 EUR")
        val digest = ScreenJournal.digest(screen(*labels.toTypedArray()))
        labels.forEach { assertTrue(digest, it in digest) }
    }

    @Test fun digestNeverExpandsAnAlreadyShortenedLabelOrIncludesMoreThanTwelveItems() {
        val page = screen("a".repeat(110) + "hidden", *Array(11) { "item $it" }, "thirteenth", "fourteenth")
        val digest = ScreenJournal.digest(page)
        assertTrue(page.labels.values.first() in digest)
        assertTrue("hidden" !in digest && "teenth" !in digest)
        assertTrue(digest, digest.endsWith("item 10 | +2 more]"))
    }

    /** A results page: eight buttons above the list, which [offset] scrolls. */
    private fun results(offset: Int, titles: List<String>, app: String = "com.video"): CompressedScreen {
        val bar = List(8) { "button $it" }.mapIndexed { i, t -> node(i, t, Bounds(i * 100, 0, i * 100 + 90, 90)) }
        val rows = titles.mapIndexed { i, t -> node(8 + i, t, Bounds(0, 100 + i * 500 - offset, 1000, 580 + i * 500 - offset)) }
        return TreeCompressor.compress(ScreenSnapshot(app, 1080, 2400, bar + rows.filter { it.bounds.top >= 100 && it.bounds.top < 2400 }))
    }

    private fun node(at: Int, text: String, bounds: Bounds) = UiNode(
        windowId = 0, path = listOf(at), className = "Button", text = text, contentDescription = null,
        hint = null, viewId = null, bounds = bounds, clickable = true,
    )

    private val videos = List(8) { "Video $it, 1${it}0 thousand views" }

    /** On YouTube the eight labels kept were all buttons above the results, so the agent scrolled back to read them again. */
    @Test fun aDigestKeepsTheItemsThatScrolledAwayAndNotTheToolbar() {
        val top = results(0, videos)
        val down = results(1500, videos)
        val digest = ScreenJournal.digest(top, down)
        for (gone in videos.take(3)) assertTrue(digest, gone in digest)
        assertTrue(digest, "button" !in digest)
        val back = ScreenJournal.digest(down, top)
        for (gone in videos.subList(5, 8)) assertTrue(back, gone in back)
        assertTrue(back, "button" !in back)
    }

    /** A browser hides its address bar on the first scroll, so the page's own buttons move up with it. */
    @Test fun aToolbarThatMovedDoesNotPushOutTheItems() {
        val buttons = List(12) { "button $it" }.toTypedArray()
        val digest = ScreenJournal.digest(screen("address", *buttons, "first", "second", "third"), screen(*buttons, "third", "fourth"))
        assertEquals("[earlier screen: viva.republica.toss · address | first | second]", digest)
    }

    /** Two items can share a price: dropping it because the next screen shows the same one would leave this item without. */
    @Test fun aRepeatedValueStaysWithItsItemWhileThereIsRoom() {
        assertEquals("[earlier screen: viva.republica.toss · A | 5,000원 | B | 7,000원]",
            ScreenJournal.digest(screen("A", "5,000원", "B", "7,000원"), screen("C", "9,000원", "D", "5,000원")))
    }

    @Test fun aValueThatChangedInItsPlaceIsKept() {
        assertEquals("[earlier screen: viva.republica.toss · 70,100원]", ScreenJournal.digest(screen("삼성전자", "70,100원"), screen("삼성전자", "70,200원")))
    }

    @Test fun aScreenThatDidNotChangeKeepsItsFirstLabels() {
        assertEquals("[earlier screen: viva.republica.toss · 자산 | 수익]", ScreenJournal.digest(screen("자산", "수익"), screen("자산", "수익")))
    }
}
