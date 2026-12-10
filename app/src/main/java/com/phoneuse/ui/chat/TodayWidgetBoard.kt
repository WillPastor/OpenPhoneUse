package com.phoneuse.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.i18n.tr
import com.phoneuse.today.TodayKind
import com.phoneuse.today.TodayLayout
import com.phoneuse.today.TodaySlot
import com.phoneuse.today.TodayTile
import com.phoneuse.today.kind
import com.phoneuse.ui.theme.pu
import kotlin.math.abs
import kotlin.math.roundToInt

/** Observe the press before a nested event row handles it. Short taps and scrolls stay with the original controls. */
@Composable
internal fun Modifier.editWidgetOnHold(kind: TodayKind, onEdit: ((TodayKind) -> Unit)?): Modifier {
    if (onEdit == null) return this
    val edit by rememberUpdatedState(onEdit)
    return semantics { onLongClick(tr("Edit widget", "위젯 편집")) { edit(kind); true } }
        .pointerInput(kind) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    do {
                        val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                        val finger = changes.singleOrNull()
                        if (finger == null || !finger.pressed || (finger.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    } while (true)
                    true
                }
                if (ended == null) {
                    edit(kind)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
        }
}

/** The stock arrangement is used until the first layout edit. In the editor a widget keeps its place even on a day without data. */
@Composable
internal fun TodayWidgetBoard(
    tiles: List<TodayTile>,
    actions: TodayTileActions,
    wide: Boolean,
    layout: TodayLayout?,
    editing: Boolean,
    selected: TodayKind?,
    onSelect: (TodayKind?) -> Unit,
    onStartEditing: (TodayKind?) -> Unit,
    onMove: (TodayKind, Int, Int) -> Unit,
    onResize: (TodayKind, Int) -> Unit,
) {
    val startEdit by rememberUpdatedState(onStartEditing)
    Box(Modifier.fillMaxWidth()) {
        if (!editing) Spacer(Modifier.matchParentSize().pointerInput(Unit) {
            detectTapGestures(onLongPress = { startEdit(null) })
        })
        if (layout == null && !editing) {
            if (wide) TodayTilesWide(tiles, actions, onStartEditing) else TodayTiles(tiles, actions, onStartEditing)
            return@Box
        }
        val board = layout ?: TodayLayout.default(wide)
        val byKind = tiles.associateBy { it.kind }
        val slots = board.slots.filter { editing || it.kind in byKind }
        val last = slots.maxOfOrNull { it.row } ?: -1
        val rows = if (editing) (last + 2).coerceIn(2, TodayLayout.MAX_ROWS) else last + 1
        val active = board.slots.firstOrNull { it.kind == selected }
        val rowCoordinates = remember { mutableMapOf<Int, LayoutCoordinates>() }
        var target by remember(layout, editing) { mutableStateOf<Pair<Int, Int>?>(null) }
        val reversed = LocalLayoutDirection.current == LayoutDirection.Rtl
        val gap = 8.dp
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stride = (maxWidth + gap) / TodayLayout.COLUMNS
            val stridePx = with(LocalDensity.current) { stride.toPx() }
            val gapPx = with(LocalDensity.current) { gap.toPx() }
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                for (row in 0 until rows) {
                    val inRow = slots.filter { it.row == row }
                    // Only a deliberately empty row reserves space. A day's missing data leaves no blank row.
                    if (!editing && inRow.isEmpty() && board.slots.any { it.row == row }) continue
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min).onGloballyPositioned { rowCoordinates[row] = it },
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        var col = 0
                        while (col < TodayLayout.COLUMNS) {
                            val column = col
                            val slot = inRow.firstOrNull { it.col == column }
                            if (slot == null) {
                                val cell = Modifier.width(stride - gap).heightIn(min = 88.dp).fillMaxHeight()
                                if (editing) {
                                    val valid = active != null && board.canPlace(active.kind, row, column, active.width)
                                    val marked = target?.let { (r, c) -> active != null && r == row && column in c until c + active.width } == true
                                    EmptyWidgetCell(row, column, active?.kind, valid, marked, cell) {
                                        if (active != null) onMove(active.kind, row, column)
                                    }
                                } else Spacer(cell)
                                col++
                                continue
                            }
                            key(slot.kind) {
                                val widget = Modifier.width(stride * slot.width - gap).heightIn(min = 88.dp).fillMaxHeight()
                                val tile = byKind[slot.kind]?.let { if (slot.width == 2 && it is TodayTile.Events) it.copy(items = it.items.take(1)) else it }
                                if (!editing && tile != null) {
                                    TodayTileFace(tile, actions, slot.width == 4, widget.editWidgetOnHold(slot.kind, onStartEditing))
                                } else {
                                    EditableWidget(
                                        slot, tile, selected == slot.kind, widget, stridePx, reversed, onSelect, onResize,
                                        canMove = { r, c -> board.canPlace(slot.kind, r, c, slot.width) },
                                        move = { r, c -> onMove(slot.kind, r, c) },
                                        previewMove = { y, shift ->
                                            val newRow = (0 until rows).firstOrNull { r ->
                                                val coord = rowCoordinates[r]
                                                if (coord == null || !coord.isAttached) false else {
                                                    val top = coord.positionInRoot().y
                                                    y >= top && y < top + coord.size.height + gapPx
                                                }
                                            }
                                            val newCol = (slot.col + shift).coerceIn(0, TodayLayout.COLUMNS - slot.width)
                                            target = if (newRow != null && board.canPlace(slot.kind, newRow, newCol, slot.width)) newRow to newCol else null
                                        },
                                        finishMove = { drop ->
                                            if (drop) target?.let { (r, c) -> onMove(slot.kind, r, c) }
                                            target = null
                                        },
                                    )
                                }
                            }
                            col += slot.width
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyWidgetCell(row: Int, col: Int, kind: TodayKind?, valid: Boolean, marked: Boolean, modifier: Modifier, move: () -> Unit) {
    val c = pu
    val shape = RoundedCornerShape(12.dp)
    val blue = todaySelectionColor
    val label = if (kind == null) "" else tr("Move ${kind.displayName()} to row ${row + 1}, column ${col + 1}", "${kind.displayName()} 위젯을 ${row + 1}행 ${col + 1}열로 이동")
    Box(
        modifier.clip(shape).background(if (marked) blue.copy(alpha = .14f) else c.surface)
            .border(if (marked) 2.dp else 1.dp, if (marked) blue else c.line, shape)
            .then(if (valid) Modifier.clickable(role = Role.Button, onClick = move).semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (valid) Text("+", Modifier.clearAndSetSemantics {}, color = c.textSub, fontSize = 20.sp)
    }
}

@Composable
private fun EditableWidget(
    slot: TodaySlot, tile: TodayTile?, isSelected: Boolean, modifier: Modifier, stridePx: Float, reversed: Boolean,
    select: (TodayKind?) -> Unit, resize: (TodayKind, Int) -> Unit,
    canMove: (Int, Int) -> Boolean, move: (Int, Int) -> Unit,
    previewMove: (Float, Int) -> Unit, finishMove: (Boolean) -> Unit,
) {
    val c = pu
    val blue = todaySelectionColor
    val shape = RoundedCornerShape(18.dp)
    val name = slot.kind.displayName()
    val label = tr("$name, row ${slot.row + 1}, column ${slot.col + 1}, ${slot.width} × 1", "$name, ${slot.row + 1}행 ${slot.col + 1}열, ${slot.width} × 1")
    val selectWidget by rememberUpdatedState(select)
    val preview by rememberUpdatedState(previewMove)
    val finish by rememberUpdatedState(finishMove)
    val selectedAtDown by rememberUpdatedState(isSelected)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val noData = tr("No data today", "오늘 표시할 정보 없음")
    val horizontal = if (reversed) -1 else 1
    fun step(dr: Int, dc: Int): Boolean {
        val row = slot.row + dr
        val col = slot.col + dc
        if (!canMove(row, col)) return false
        move(row, col)
        return true
    }
    val moves = buildList {
        fun available(label: String, dr: Int, dc: Int) {
            if (canMove(slot.row + dr, slot.col + dc)) add(CustomAccessibilityAction(label) { step(dr, dc) })
        }
        if (isSelected) {
            available(tr("Move up", "위로 이동"), -1, 0)
            available(tr("Move down", "아래로 이동"), 1, 0)
            available(tr("Move left", "왼쪽으로 이동"), 0, -horizontal)
            available(tr("Move right", "오른쪽으로 이동"), 0, horizontal)
        }
    }
    Box(modifier) {
        Box(
            Modifier.fillMaxSize().clip(shape).background(c.surface)
                .onPreviewKeyEvent {
                    if (!isSelected || !it.isAltPressed || it.type != KeyEventType.KeyDown) false else when (it.key) {
                        Key.DirectionUp -> step(-1, 0)
                        Key.DirectionDown -> step(1, 0)
                        Key.DirectionLeft -> step(0, -horizontal)
                        Key.DirectionRight -> step(0, horizontal)
                        else -> false
                    }
                }
                .clickable(role = Role.Button, onClickLabel = tr("Select widget", "위젯 선택")) { select(slot.kind) }
                .semantics { contentDescription = if (tile == null) "$label, $noData" else label; selected = isSelected; customActions = moves }
                .onGloballyPositioned { coordinates = it }
                .pointerInput(slot, stridePx, reversed) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // Swiping over unselected widgets scrolls the board. A selected widget drags immediately.
                        val start = if (selectedAtDown) awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            else awaitLongPressOrCancellation(down.id)
                        if (start != null) {
                            start.consume()
                            selectWidget(slot.kind)
                            val dropped = drag(start.id) { change ->
                                val coords = coordinates
                                if (coords != null && coords.isAttached) {
                                    val shift = ((change.position.x - down.position.x) * horizontal / stridePx).roundToInt()
                                    preview(coords.localToRoot(change.position).y, shift)
                                }
                                change.consume()
                            }
                            finish(dropped)
                        }
                    }
                },
        ) {
            Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
                if (tile != null) TodayTileFace(tile, null, slot.width == 4, Modifier.fillMaxSize())
                else Column(Modifier.padding(12.dp)) {
                    Text(name, fontSize = 14.sp, color = c.text)
                    Text(noData, fontSize = 12.sp, color = c.textSub)
                }
            }
        }
        if (isSelected) {
            Box(Modifier.matchParentSize().border(2.dp, blue, shape))
            val startEdge = slot.width == 2 && slot.col == TodayLayout.COLUMNS - slot.width
            val outwardSign = if (startEdge != reversed) -1 else 1
            val changeWidth by rememberUpdatedState(resize)
            val toggle = if (slot.width == 2) 4 else 2
            val resizeLabel = tr("Resize $name to $toggle × 1", "$name 위젯을 $toggle × 1 크기로 변경")
            Box(
                Modifier.align(if (startEdge) Alignment.CenterStart else Alignment.CenterEnd)
                    .size(36.dp, 48.dp)
                    .clickable(role = Role.Button) { resize(slot.kind, toggle) }
                    .semantics { contentDescription = resizeLabel }
                    .pointerInput(slot, stridePx, outwardSign) {
                        var distance = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { distance = 0f },
                            onDragEnd = {
                                val width = if (distance * outwardSign > 0) 4 else 2
                                if (abs(distance) >= stridePx / 2 && width != slot.width) changeWidth(slot.kind, width)
                            },
                        ) { change, dx -> change.consume(); distance += dx }
                    },
                contentAlignment = if (startEdge) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Spacer(Modifier.width(9.dp).height(30.dp).background(blue, shape).border(2.dp, c.surface, shape))
            }
        }
    }
}
