package com.phoneuse.today

import com.phoneuse.today.TodayKind.ALARM
import com.phoneuse.today.TodayKind.EVENTS
import com.phoneuse.today.TodayKind.NOTIFICATIONS
import com.phoneuse.today.TodayKind.PARCELS
import com.phoneuse.today.TodayKind.SPENDING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayLayoutTest {
    private val pair = TodayLayout(listOf(TodaySlot(ALARM, 0, 0, 2), TodaySlot(EVENTS, 0, 2, 2)))

    @Test fun editorStartsWithAllFiveKindsOnPhoneAndWideHomes() {
        val firstRows = listOf(TodaySlot(PARCELS, 0, 0, 4), TodaySlot(ALARM, 1, 0, 2), TodaySlot(NOTIFICATIONS, 1, 2, 2))
        assertEquals(firstRows + listOf(TodaySlot(EVENTS, 2, 0, 4), TodaySlot(SPENDING, 3, 0, 4)), TodayLayout.default(false).slots)
        assertEquals(firstRows + listOf(TodaySlot(EVENTS, 2, 0, 2), TodaySlot(SPENDING, 2, 2, 2)), TodayLayout.default(true).slots)
    }

    @Test fun moveLeavesGapsAndCanOverlapItsOldPosition() {
        val layout = pair.move(ALARM, 3, 1)
        assertEquals(listOf(TodaySlot(EVENTS, 0, 2, 2), TodaySlot(ALARM, 3, 1, 2)), layout.slots)
        assertTrue(layout.canPlace(ALARM, 3, 0, 2))
        assertFalse(layout.canPlace(ALARM, 0, 1, 2))
        assertEquals(layout, layout.move(ALARM, 0, 1))
        assertEquals(layout, layout.move(ALARM, 7, 0))
        assertEquals(layout, layout.move(ALARM, 0, Int.MAX_VALUE))
        assertEquals(TodaySlot(ALARM, 3, 0, 2), layout.move(ALARM, 3, 0).slots.last())
    }

    @Test fun resizingTheRightCardAnchorsItInTheSameRowAndRehomesOnlyItsNeighbor() {
        val withLowerCard = pair.put(PARCELS, 4).move(PARCELS, 2, 0)
        val resized = withLowerCard.resize(EVENTS, 4)
        assertEquals(
            listOf(TodaySlot(EVENTS, 0, 0, 4), TodaySlot(ALARM, 1, 0, 2), TodaySlot(PARCELS, 2, 0, 4)),
            resized.slots,
        )
        assertEquals(resized, resized.put(EVENTS, 4))
        assertEquals(resized, resized.resize(EVENTS, 3))
        assertEquals(TodaySlot(EVENTS, 0, 0, 2), resized.resize(EVENTS, 2).slots.first())
    }

    @Test fun growingOnTheLastRowUsesTheFirstFreeSpaceAbove() {
        val last = TodayLayout.MAX_ROWS - 1
        val layout = pair.move(ALARM, last, 0).move(EVENTS, last, 2).resize(ALARM, 4)
        assertEquals(listOf(TodaySlot(EVENTS, 0, 0, 2), TodaySlot(ALARM, last, 0, 4)), layout.slots)
    }

    @Test fun addingFillsTheFirstFittingHoleAndRemovingAllStaysEmpty() {
        val withGap = pair.move(ALARM, 3, 0)
        assertEquals(TodaySlot(NOTIFICATIONS, 0, 0, 2), withGap.put(NOTIFICATIONS, 2).slots.first())
        val empty = pair.remove(ALARM).remove(EVENTS)
        assertTrue(empty.slots.isEmpty())
        assertEquals(empty, TodayLayout.decode(empty.encode()))
        assertEquals(listOf(TodaySlot(SPENDING, 0, 0, 4)), empty.put(SPENDING, 4).slots)
        assertEquals(withGap, TodayLayout.decode(withGap.encode()))
    }

    @Test fun upgradeAddsOnlyNewKindsAndLeavesAnExistingGapAndHiddenKindsAlone() {
        // The previous release knew everything except Notifications. Its user hid both Spending and Parcels.
        val saved = """{"known":["PARCELS","ALARM","EVENTS","SPENDING","OLD_KIND"],"slots":[
            {"kind":"OLD_KIND","row":0,"col":0,"width":2},
            {"kind":"ALARM","row":0,"col":2,"width":2},
            {"kind":"EVENTS","row":3,"col":0,"width":4}]}"""
        val layout = TodayLayout.decode(saved)
        assertEquals(
            listOf(TodaySlot(ALARM, 0, 2, 2), TodaySlot(EVENTS, 3, 0, 4), TodaySlot(NOTIFICATIONS, 4, 0, 4)),
            layout.slots,
        )
        assertEquals(layout, TodayLayout.decode(layout.encode()))
    }

    @Test fun invalidSavedSlotsCannotOverlapOrPushCardsOutsideTheBoard() {
        val saved = """{"known":["PARCELS","ALARM","NOTIFICATIONS","EVENTS","SPENDING"],"slots":[
            {"kind":"ALARM","row":0,"col":0,"width":2},
            {"kind":"ALARM","row":1,"col":0,"width":2},
            {"kind":"EVENTS","row":0,"col":1,"width":2},
            {"kind":"SPENDING","row":0,"col":2147483647,"width":4},
            {"kind":"PARCELS","row":-1,"col":0,"width":4}]}"""
        assertEquals(listOf(TodaySlot(ALARM, 0, 0, 2)), TodayLayout.decode(saved).slots)
        assertTrue(TodayLayout.decode("truncated").slots.isEmpty())
        assertTrue(TodayLayout.decode("""{"known":[],"slots":[]}""").slots.isEmpty())
        assertTrue(TodayLayout.decode("""{"known":["GARBLED"],"slots":[]}""").slots.isEmpty())
    }
}
