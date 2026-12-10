package com.phoneuse.today

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** These names are also the stable ids in the saved layout. */
enum class TodayKind { PARCELS, ALARM, NOTIFICATIONS, EVENTS, SPENDING }

val TodayTile.kind: TodayKind
    get() = when (this) {
        is TodayTile.Parcels -> TodayKind.PARCELS
        is TodayTile.Alarm -> TodayKind.ALARM
        is TodayTile.Notifications -> TodayKind.NOTIFICATIONS
        is TodayTile.Events -> TodayKind.EVENTS
        is TodayTile.Spending -> TodayKind.SPENDING
    }

/** Row and column are zero-based. Widgets are one row tall and two or four columns wide. */
data class TodaySlot(val kind: TodayKind, val row: Int, val col: Int, val width: Int) {
    internal fun fitsGrid() = (width == 2 || width == 4) && row in 0 until TodayLayout.MAX_ROWS &&
        col in 0..(TodayLayout.COLUMNS - width)

    internal fun overlaps(other: TodaySlot) = row == other.row && col < other.col + other.width && other.col < col + width
}

data class TodayLayout(val slots: List<TodaySlot>) {
    init {
        require(slots.all { it.fitsGrid() })
        require(slots.map { it.kind }.distinct().size == slots.size)
        require(slots.indices.none { i -> (0 until i).any { j -> slots[i].overlaps(slots[j]) } })
    }

    fun canPlace(kind: TodayKind, row: Int, col: Int, width: Int): Boolean {
        val candidate = TodaySlot(kind, row, col, width)
        return candidate.fitsGrid() && slots.none { it.kind != kind && it.overlaps(candidate) }
    }

    fun move(kind: TodayKind, row: Int, col: Int): TodayLayout {
        val old = slots.find { it.kind == kind } ?: return this
        if (!canPlace(kind, row, col, old.width)) return this
        return replace(old.copy(row = row, col = col))
    }

    /** Growing to four columns keeps this row. Only neighbors it covers move, into the first space below. */
    fun resize(kind: TodayKind, width: Int): TodayLayout {
        val old = slots.find { it.kind == kind } ?: return this
        if ((width != 2 && width != 4) || width == old.width) return this
        val resized = old.copy(col = minOf(old.col, COLUMNS - width), width = width)
        val others = slots.filter { it.kind != kind }
        val (covered, untouched) = others.partition { it.overlaps(resized) }
        val placed = (untouched + resized).toMutableList()
        for (neighbor in covered) {
            placed += firstSpace(neighbor.kind, neighbor.width, placed, old.row + 1) ?: return this
        }
        return ordered(placed)
    }

    fun remove(kind: TodayKind) = TodayLayout(slots.filter { it.kind != kind })

    fun put(kind: TodayKind, width: Int): TodayLayout {
        if (width != 2 && width != 4) return this
        if (slots.any { it.kind == kind }) return resize(kind, width)
        val slot = firstSpace(kind, width, slots) ?: return this
        return ordered(slots + slot)
    }

    private fun replace(slot: TodaySlot) = ordered(slots.map { if (it.kind == slot.kind) slot else it })

    /** Save the known kinds too. An unplaced known kind stays hidden, while a new kind can appear after an upgrade. */
    internal fun encode(): String = json.encodeToString(
        SavedLayout.serializer(),
        SavedLayout(
            TodayKind.entries.map { it.name },
            slots.map { SavedSlot(it.kind.name, it.row, it.col, it.width) },
        ),
    )

    companion object {
        const val COLUMNS = 4
        // One more row with each new widget kind leaves room to append it on upgrade, even on a full last row.
        val MAX_ROWS = TodayKind.entries.size + 2

        private val json = Json { ignoreUnknownKeys = true }
        private val order = compareBy<TodaySlot> { it.row }.thenBy { it.col }
        private fun ordered(slots: List<TodaySlot>) = TodayLayout(slots.sortedWith(order))

        private fun firstSpace(kind: TodayKind, width: Int, placed: List<TodaySlot>, startRow: Int = 0): TodaySlot? {
            for (offset in 0 until MAX_ROWS) {
                val row = (startRow + offset) % MAX_ROWS
                for (col in 0..(COLUMNS - width)) {
                    val slot = TodaySlot(kind, row, col, width)
                    if (placed.none { it.overlaps(slot) }) return slot
                }
            }
            return null
        }

        /** The editor uses two supported widths, including on wide homes whose stock uses unequal weights. */
        fun default(wide: Boolean) = TodayLayout(
            listOf(
                TodaySlot(TodayKind.PARCELS, 0, 0, 4),
                TodaySlot(TodayKind.ALARM, 1, 0, 2),
                TodaySlot(TodayKind.NOTIFICATIONS, 1, 2, 2),
                TodaySlot(TodayKind.EVENTS, 2, 0, if (wide) 2 else 4),
                if (wide) TodaySlot(TodayKind.SPENDING, 2, 2, 2) else TodaySlot(TodayKind.SPENDING, 3, 0, 4),
            ),
        )

        internal fun decode(raw: String): TodayLayout {
            val saved = try {
                json.decodeFromString(SavedLayout.serializer(), raw)
            } catch (_: SerializationException) {
                // A damaged custom layout must not redisplay a private card on launch.
                return TodayLayout(emptyList())
            }
            val byName = TodayKind.entries.associateBy { it.name }
            val placed = mutableListOf<TodaySlot>()
            for (entry in saved.slots) {
                val kind = byName[entry.kind] ?: continue
                val slot = TodaySlot(kind, entry.row, entry.col, entry.width)
                if (slot.fitsGrid() && placed.none { it.kind == kind || it.overlaps(slot) }) placed += slot
            }
            // An unreadable catalog cannot tell which absent widgets the user had hidden.
            if (saved.known.none { it in byName }) return ordered(placed)
            for (kind in TodayKind.entries) {
                if (kind.name in saved.known || placed.any { it.kind == kind }) continue
                val nextRow = (placed.maxOfOrNull { it.row } ?: -1) + 1
                val slot = firstSpace(kind, COLUMNS, placed, nextRow) ?: continue
                placed += slot
            }
            return ordered(placed)
        }
    }
}

@Serializable
private data class SavedLayout(val known: List<String>, val slots: List<SavedSlot>)

@Serializable
private data class SavedSlot(val kind: String, val row: Int, val col: Int, val width: Int)
