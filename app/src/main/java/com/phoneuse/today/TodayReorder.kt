package com.phoneuse.today

import kotlin.math.abs

/** Plan a complete drop in display coordinates. A corner resize requires its whole footprint to be free. */
internal fun TodayLayout.previewPlacement(original: TodaySlot, destination: TodaySlot): TodayLayout? {
    if (original !in slots || original.kind != destination.kind || !destination.fitsGrid()) return null
    if (original == destination) return this
    if (canPlace(destination)) return place(original, destination)
    if (original.width != destination.width || original.height != destination.height) return null

    val neighbors = slots.filter { it.kind != original.kind }
    val (covered, untouched) = neighbors.partition { it.overlaps(destination) }
    // Swap a matching tile, or a group that fits inside the vacated rectangle as a unit.
    val swapped = covered.map { neighbor ->
        neighbor.copy(row = neighbor.row + original.row - destination.row, col = neighbor.col + original.col - destination.col)
    }
    if (swapped.all { it.inside(original) && !it.overlaps(destination) }) {
        return orderedLayout(untouched + swapped + destination)
    }

    // At most four neighbors on this board. Prefer leaving an extra tile in place over
    // any saving in travel distance. Among arrangements moving the same number, choose the shortest travel.
    val movePenalty = 1 + neighbors.size * (TodayLayout.COLUMNS + TodayLayout.MAX_ROWS)
    val choices = neighbors.sortedBy { it.kind }.map { neighbor ->
        buildList {
            for (row in 0..(TodayLayout.MAX_ROWS - neighbor.height)) {
                for (col in 0..(TodayLayout.COLUMNS - neighbor.width)) {
                    val slot = neighbor.copy(row = row, col = col)
                    if (!slot.overlaps(destination)) {
                        val cost = if (slot == neighbor) 0 else movePenalty + slot.distanceTo(neighbor)
                        add(Placement(slot, cost))
                    }
                }
            }
        }.sortedWith(compareBy<Placement> { it.cost }.thenBy { it.slot.distanceTo(original) })
    }.sortedBy { it.size } // Place the most constrained rectangle first.
    if (choices.any { it.isEmpty() }) return null

    val minimumRemaining = IntArray(choices.size + 1)
    for (i in choices.indices.reversed()) minimumRemaining[i] = choices[i].first().cost + minimumRemaining[i + 1]
    val placed = mutableListOf(destination)
    var bestCost = Int.MAX_VALUE
    var best: List<TodaySlot>? = null

    fun search(index: Int, cost: Int) {
        if (index == choices.size) {
            bestCost = cost
            best = placed.toList()
            return
        }
        for ((slot, moveCost) in choices[index]) {
            val total = cost + moveCost
            if (total + minimumRemaining[index + 1] >= bestCost) break
            if (placed.any { it.overlaps(slot) }) continue
            placed.add(slot)
            search(index + 1, total)
            placed.removeAt(placed.lastIndex)
        }
    }

    search(0, 0)
    return best?.let(::orderedLayout)
}

private data class Placement(val slot: TodaySlot, val cost: Int)

private fun TodaySlot.inside(area: TodaySlot) = row >= area.row && col >= area.col &&
    row + height <= area.row + area.height && col + width <= area.col + area.width

private fun TodaySlot.distanceTo(other: TodaySlot) = abs(row - other.row) + abs(col - other.col)

private fun orderedLayout(slots: List<TodaySlot>) =
    TodayLayout(slots.sortedWith(compareBy<TodaySlot> { it.row }.thenBy { it.col }))
