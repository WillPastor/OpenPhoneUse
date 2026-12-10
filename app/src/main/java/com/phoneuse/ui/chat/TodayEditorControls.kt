package com.phoneuse.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phoneuse.i18n.tr
import com.phoneuse.today.TodayKind
import com.phoneuse.today.TodaySlot
import com.phoneuse.ui.theme.ButtonKind
import com.phoneuse.ui.theme.IconBtn
import com.phoneuse.ui.theme.MonoStyle
import com.phoneuse.ui.theme.PuButton
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.pu

internal val todaySelectionColor: Color
    @Composable get() = if (pu.dark) Color(0xFFA6C5FF) else Color(0xFF235BC4)

@Composable
internal fun TodayHomeHeader(date: String, editing: Boolean, ready: Boolean, onDone: () -> Unit, onEdit: () -> Unit, onAdd: () -> Unit) {
    val c = pu
    var menu by remember { mutableStateOf(false) }
    val startEdit by rememberUpdatedState(onEdit)
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val hold = if (ready && !editing) Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { startEdit() }) } else Modifier
        Column(Modifier.weight(1f).then(hold), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(date, style = MonoStyle, fontSize = 12.5.sp, color = c.textSub)
            Text(if (editing) tr("Edit Today", "오늘 화면 편집") else tr("Today", "오늘 챙길 것"),
                fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = c.text)
        }
        if (editing) {
            PuButton(tr("Done", "완료"), onDone, height = 48.dp)
        } else if (ready) {
            Box {
                IconBtn(PuIcons.More, tr("More options for Today", "오늘 화면 더보기"), { menu = true }, Modifier.size(48.dp).rotate(90f))
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.surface) {
                    DropdownMenuItem(text = { Text(tr("Edit layout", "배치 편집"), color = c.text) }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text(tr("Add widget", "위젯 추가"), color = c.text) }, onClick = { menu = false; onAdd() })
                }
            }
        }
    }
}

@Composable
internal fun TodayEditorFooter(slot: TodaySlot?, onResize: (TodayKind, Int) -> Unit, onRemove: (TodayKind) -> Unit, onAdd: () -> Unit) {
    val c = pu
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        if (slot != null) {
            Text(slot.kind.displayName(), color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.selectableGroup()) {
                    for (width in listOf(2, 4)) {
                        val active = width == slot.width
                        val label = if (width == 2) tr("Half width", "절반 너비") else tr("Full width", "전체 너비")
                        Box(
                            Modifier.clip(RoundedCornerShape(12.dp)).background(if (active) c.primary else c.surface)
                                .selectable(selected = active, role = Role.RadioButton, onClick = { onResize(slot.kind, width) })
                                .semantics { contentDescription = label }.sizeIn(minWidth = 56.dp, minHeight = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("$width × 1", color = if (active) c.onPrimary else c.text) }
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { onRemove(slot.kind) }) { Text(tr("Remove", "제거"), color = c.text) }
            }
        }
        PuButton(tr("Add widget", "위젯 추가"), onAdd, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINE)
    }
}
