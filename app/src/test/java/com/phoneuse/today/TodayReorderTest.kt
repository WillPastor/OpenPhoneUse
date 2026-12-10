package com.phoneuse.today

import com.phoneuse.today.TodayKind.ALARM
import com.phoneuse.today.TodayKind.EVENTS
import com.phoneuse.today.TodayKind.NOTIFICATIONS
import com.phoneuse.today.TodayKind.PARCELS
import com.phoneuse.today.TodayKind.SPENDING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TodayReorderTest {
    private val left = TodaySlot(ALARM, 2, 0, 2)
    private val right = TodaySlot(EVENTS, 2, 2, 2)
    private val untouched = TodaySlot(SPENDING, 5, 1, 3)
    private val row = TodayLayout(listOf(left, right, untouched))

    @Test fun draggingEitherWayAcrossAFullRowSwapsThePairAndPreservesGaps() {
        val swapped = TodayLayout(listOf(right.copy(col = 0), left.copy(col = 2), untouched))
        assertEquals(swapped, row.previewPlacement(left, left.copy(col = 2)))
        assertEquals(swapped, row.previewPlacement(right, right.copy(col = 0)))
        assertEquals(row, swapped.previewPlacement(left.copy(col = 2), left))
        assertEquals(swapped, TodayLayout.decode(swapped.encode()))
    }

    @Test fun aWideTileCanExchangeRowsWithTwoNeighborsWithoutChangingTheirOrder() {
        val wide = TodaySlot(PARCELS, 0, 0, 4)
        val saved = TodayLayout(listOf(wide, left, right, untouched))
        val expected = TodayLayout(listOf(left.copy(row = 0), right.copy(row = 0), wide.copy(row = 2), untouched))
        assertEquals(expected, saved.previewPlacement(wide, wide.copy(row = 2)))
    }

    @Test fun partialOverlapUsesNearbySpaceAndLeavesUnrelatedTilesAlone() {
        val drop = left.copy(col = 1)
        val preview = row.previewPlacement(left, drop)!!
        assertEquals(listOf(right.copy(row = 1), drop, untouched), preview.slots)
        assertEquals(preview, TodayLayout(row.slots.reversed()).previewPlacement(left, drop))
    }

    @Test fun fullBoardCanShiftATallNeighborAndOneMoreTileToMakeRoom() {
        val picked = TodaySlot(ALARM, 0, 0, 4)
        val tall = TodaySlot(PARCELS, 1, 0, 4, 3)
        val middle = TodaySlot(EVENTS, 4, 0, 4, 2)
        val last = TodaySlot(NOTIFICATIONS, 6, 0, 4)
        val drop = picked.copy(row = 2)
        val layout = TodayLayout(listOf(picked, tall, middle, last))
        assertEquals(listOf(middle.copy(row = 0), drop, tall.copy(row = 3), last), layout.previewPlacement(picked, drop)?.slots)
    }

    @Test fun anImpossibleMoveAndAnOccupiedCornerResizeKeepTheSavedLayoutIntact() {
        val picked = TodaySlot(ALARM, 0, 0, 4)
        val tall = TodaySlot(EVENTS, 1, 0, 4, 4)
        val layout = TodayLayout(listOf(picked, tall))
        assertNull(layout.previewPlacement(picked, picked.copy(row = 3)))
        assertNull(row.previewPlacement(left, left.copy(width = 3)))
        assertEquals(listOf(picked, tall), layout.slots)
    }

    @Test fun validatesTheGestureOriginAndBoundsAndUsesOrdinaryPlacementForFreeSpace() {
        assertNull(row.previewPlacement(left.copy(row = 0), left))
        assertNull(row.previewPlacement(left, right))
        assertNull(row.previewPlacement(left, left.copy(row = Int.MAX_VALUE)))
        assertSame(row, row.previewPlacement(left, left))
        val free = left.copy(row = 3)
        assertEquals(row.place(left, free), row.previewPlacement(left, free))
        val grown = left.copy(height = 2)
        assertEquals(row.place(left, grown), row.previewPlacement(left, grown))
    }
}
