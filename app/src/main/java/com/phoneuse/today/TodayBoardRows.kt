package com.phoneuse.today

/** The order of storage rows on screen, held fixed for the duration of an edit. */
internal class TodayBoardRows private constructor(private val storageRows: List<Int>) {
    private val displayedRows = storageRows.indices.sortedBy { storageRows[it] }

    private fun TodaySlot.remap(rows: List<Int>): TodaySlot? {
        if (!fitsGrid()) return null
        val first = rows[row]
        if ((1 until height).any { offset -> rows[row + offset] != first + offset }) return null
        return copy(row = first)
    }

    private fun remapLayout(layout: TodayLayout, rows: List<Int>): TodayLayout? {
        if (this === identity) return layout
        val slots = layout.slots.map { it.remap(rows) ?: return null }
        return TodayLayout(slots.sortedWith(readingOrder))
    }

    fun projectIfPossible(layout: TodayLayout): TodayLayout? = remapLayout(layout, displayedRows)

    /** A concurrent change can create a tall tile across an old boundary. Show that layout intact. */
    fun project(layout: TodayLayout): TodayLayout = projectIfPossible(layout) ?: layout

    fun needsMaterialization(candidate: TodaySlot): Boolean = candidate.fitsGrid() && candidate.remap(storageRows) == null

    /** Commit the preview in a single write. Another window may have edited the board since pickup. */
    fun place(current: TodayLayout, before: TodayLayout, after: TodayLayout): TodayLayout {
        val view = projectIfPossible(current) ?: return current
        val origins = before.slots - after.slots.toSet()
        val destinations = after.slots - before.slots.toSet()
        if (origins.isEmpty() || origins.map { it.kind }.toSet() != destinations.map { it.kind }.toSet()) return current
        if (!view.slots.containsAll(origins)) return current

        val others = view.slots - origins.toSet()
        if (others.any { other -> destinations.any { it.overlaps(other) } }) return current
        val displayed = TodayLayout((others + destinations).sortedWith(readingOrder))
        // If any displaced tile crosses folded storage rows, keep the complete visible arrangement.
        return remapLayout(displayed, storageRows) ?: displayed
    }

    companion object {
        private val readingOrder = compareBy<TodaySlot> { it.row }.thenBy { it.col }
        val identity = TodayBoardRows((0 until TodayLayout.MAX_ROWS).toList())

        fun forLayout(layout: TodayLayout, available: Set<TodayKind>): TodayBoardRows {
            if (layout.slots.none { it.kind in available }) return identity
            val openOrLive = mutableListOf<Int>()
            val inactive = mutableListOf<Int>()
            var first = 0
            for (end in 1..TodayLayout.MAX_ROWS) {
                // Cut only between complete widgets, including overlapping vertical spans in
                // different columns. Every row of a tall widget must travel in the same band.
                if (layout.slots.any { it.row < end && it.row + it.height > end }) continue
                val band = first until end
                val members = layout.slots.filter { it.row in band }
                val destination = if (members.isEmpty() || members.any { it.kind in available }) openOrLive else inactive
                destination.addAll(band)
                first = end
            }
            val rows = openOrLive + inactive
            return if (rows == identity.storageRows) identity else TodayBoardRows(rows)
        }
    }
}
