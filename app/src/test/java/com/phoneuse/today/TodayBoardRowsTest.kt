package com.phoneuse.today

import com.phoneuse.today.TodayKind.ALARM
import com.phoneuse.today.TodayKind.EVENTS
import com.phoneuse.today.TodayKind.NOTIFICATIONS
import com.phoneuse.today.TodayKind.PARCELS
import com.phoneuse.today.TodayKind.SPENDING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayBoardRowsTest {
    private val events = TodaySlot(EVENTS, 0, 0, 2)
    private val parcels = TodaySlot(PARCELS, 1, 2, 2)
    private val alarm = TodaySlot(ALARM, 2, 2, 2)
    private val layout = TodayLayout(listOf(events, parcels, alarm))
    private val rows = TodayBoardRows.forLayout(layout, setOf(EVENTS, ALARM))
    private val before = rows.project(layout)

    private fun placeSingle(current: TodayLayout, original: TodaySlot, destination: TodaySlot) =
        rows.place(current, before, before.place(original, destination))

    @Test fun inactiveRowsFollowBothTheLiveRowsAndTheIntentionalGaps() {
        val spending = TodaySlot(SPENDING, 5, 0, 4)
        val notices = TodaySlot(NOTIFICATIONS, 3, 2, 2)
        val saved = TodayLayout(listOf(parcels, alarm, notices, spending))
        val displayed = TodayBoardRows.forLayout(saved, setOf(SPENDING, NOTIFICATIONS)).project(saved)
        // Storage row 0 is intentionally empty. The gap at row 4 remains between the active tiles.
        assertEquals(listOf(notices.copy(row = 1), spending.copy(row = 3),
            parcels.copy(row = 5), alarm.copy(row = 6)), displayed.slots)
        assertSame(saved, TodayBoardRows.forLayout(saved, emptySet()).project(saved))
        assertSame(saved, TodayBoardRows.forLayout(saved, setOf(EVENTS)).project(saved))
    }

    @Test fun intersectingVerticalSpansStayTogetherWheneverEitherWidgetHasData() {
        val left = TodaySlot(ALARM, 1, 0, 2, 2)
        val right = TodaySlot(EVENTS, 2, 2, 2, 2)
        val saved = TodayLayout(listOf(parcels.copy(row = 0), left, right))
        val displayed = TodayBoardRows.forLayout(saved, setOf(EVENTS)).project(saved)
        assertEquals(listOf(left.copy(row = 0), right.copy(row = 1), parcels.copy(row = 6)), displayed.slots)
        val inactiveTall = TodaySlot(PARCELS, 0, 0, 2, 2)
        val active = TodaySlot(ALARM, 2, 0, 2)
        val other = TodayLayout(listOf(inactiveTall, active))
        assertEquals(listOf(active.copy(row = 0), inactiveTall.copy(row = 5)),
            TodayBoardRows.forLayout(other, setOf(ALARM)).project(other).slots)
    }

    @Test fun aMoveAmongContiguousStorageRowsChangesOnlyThePickedTile() {
        val from = alarm.copy(row = 1)
        val to = from.copy(row = 2, height = 2)
        assertFalse(rows.needsMaterialization(to))
        val updated = placeSingle(layout, from, to)
        assertEquals(listOf(events, parcels, alarm.copy(row = 3, height = 2)), updated.slots)
        assertTrue(to in rows.project(updated).slots)
    }

    @Test fun growingAcrossASeamMaterializesTheCurrentDisplayIncludingConcurrentEdits() {
        val grown = events.copy(height = 2)
        assertTrue(rows.needsMaterialization(grown))
        val newer = layout.move(PARCELS, 1, 0)
        val updated = placeSingle(newer, events, grown)
        assertEquals(listOf(grown, alarm.copy(row = 1), parcels.copy(row = 6, col = 0)), updated.slots)
        assertEquals(updated, TodayBoardRows.identity.project(updated))
        assertEquals(updated, TodayLayout.decode(updated.encode()))
    }

    @Test fun releaseRechecksTheGestureOriginAndFootprintBeforeTheWrite() {
        val staleOrigin = layout.move(EVENTS, 0, 2)
        assertSame(staleOrigin, placeSingle(staleOrigin, events, events.copy(height = 2)))
        val occupied = layout.move(ALARM, 2, 0)
        assertSame(occupied, placeSingle(occupied, events, events.copy(height = 2)))
        assertSame(layout, placeSingle(layout, events, events.copy(height = Int.MAX_VALUE)))
        val crossing = layout.place(events.copy(height = 2))
        assertNull(rows.projectIfPossible(crossing))
        assertSame(crossing, rows.project(crossing))
        assertSame(crossing, placeSingle(crossing, events, events.copy(row = 4)))
    }

    @Test fun aSwapSavesBothPositionsAndKeepsAnIndependentEdit() {
        val left = events.copy(row = 2)
        val saved = TodayLayout(listOf(parcels, left, alarm))
        val projection = TodayBoardRows.forLayout(saved, setOf(EVENTS, ALARM))
        val previous = projection.project(saved)
        val from = previous.slots.single { it.kind == EVENTS }
        val swapped = requireNotNull(previous.previewPlacement(from, from.copy(col = 2)))

        val otherChange = saved.move(PARCELS, 1, 0)
        val written = projection.place(otherChange, previous, swapped)
        assertEquals(listOf(parcels.copy(col = 0), alarm.copy(col = 0), left.copy(col = 2)),
            TodayLayout.decode(written.encode()).slots)

        for (stale in listOf(saved.move(ALARM, 3, 2), saved.remove(ALARM))) {
            assertSame(stale, projection.place(stale, previous, swapped))
        }
    }

    @Test fun aDisplacedTallNeighborCanCrossFoldedRowsEvenWhenThePickedTileDoesNot() {
        val tall = alarm.copy(col = 0, height = 2)
        val saved = TodayLayout(listOf(events, parcels, tall))
        val projection = TodayBoardRows.forLayout(saved, setOf(EVENTS, ALARM))
        val previous = projection.project(saved)
        val dragged = events.copy(row = 2)
        val shifted = tall.copy(row = 0)
        val after = TodayLayout(listOf(shifted, dragged, previous.slots.single { it.kind == PARCELS }))
        assertFalse(projection.needsMaterialization(dragged))
        assertTrue(projection.needsMaterialization(shifted))
        assertEquals(after, projection.place(saved, previous, after))
    }

    @Test fun aCornerResizeAcrossFoldedRowsCommitsItsDisplacedNeighborInTheSameWrite() {
        val grown = events.resized(TodayCorner.BOTTOM_RIGHT, 1, 1)
        val preview = requireNotNull(before.previewPlacement(events, grown))
        val concurrent = layout.move(PARCELS, 1, 0)
        val written = rows.place(concurrent, before, preview)
        assertEquals(listOf(grown, alarm.copy(row = 2), parcels.copy(row = 6, col = 0)),
            TodayLayout.decode(written.encode()).slots)

        val removedNeighbor = layout.remove(ALARM)
        assertSame(removedNeighbor, rows.place(removedNeighbor, before, preview))
    }
}
