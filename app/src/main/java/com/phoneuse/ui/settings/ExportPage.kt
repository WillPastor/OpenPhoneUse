package com.phoneuse.ui.settings

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.phoneuse.app.AppGraph
import com.phoneuse.chat.AttachmentFiles
import com.phoneuse.chat.ChatMessage
import com.phoneuse.chat.ChatRepository
import com.phoneuse.chat.Conversation
import com.phoneuse.i18n.tr
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.Segmented
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

val EXPORT_FORMAT_LABELS get() = listOf(ExportFormat.JSON to "JSON", ExportFormat.MARKDOWN to "Markdown", ExportFormat.TEXT to tr("Text", "텍스트"))
val EXPORT_RANGE_LABELS get() = listOf(ExportRange.ALL to tr("All", "전체"), ExportRange.LAST_7 to tr("7 days", "최근 7일"), ExportRange.LAST_30 to tr("30 days", "최근 30일"))

private suspend fun readAll(repo: ChatRepository): List<Pair<Conversation, List<ChatMessage>>> =
    repo.conversations().first().map { it to repo.messages(it.id).first() }

/** Builds the export off the main thread (reading every conversation); attachments are read only as it is written. */
private suspend fun buildExport(context: Context, options: ExportOptions): ExportFile = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, AttachmentFiles.DIR)
    ExportFormats.build(readAll(AppGraph.chats), options, System.currentTimeMillis(), attachmentFile = { AttachmentFiles.resolve(it, dir) })
}

/** Writes [file] to Downloads (MediaStore, no permission needed), as the old one-tap JSON export did. Also for the app log. */
internal suspend fun saveToDownloads(context: Context, file: ExportFile) = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, file.name)
        put(MediaStore.Downloads.MIME_TYPE, file.mime)
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Downloads unavailable")
    try {
        resolver.openOutputStream(uri)?.buffered()?.use { file.writeTo(it) } ?: error("cannot write")
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
}

/** "Save as…" whose file type is chosen when it is launched (the export may be JSON, Markdown, text or ZIP). */
private class CreateAnyDocument : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>) =
        ActivityResultContracts.CreateDocument(input.second).createIntent(context, input.first)

    override fun parseResult(resultCode: Int, intent: android.content.Intent?): Uri? =
        intent.takeIf { resultCode == android.app.Activity.RESULT_OK }?.data
}

/**
 * "대화 내보내기": the format, the range and whether attachments come along, how many conversations that is, then
 * saving to Downloads or to a place the user picks.
 */
@Composable
internal fun ExportPage(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var format by rememberSaveable { mutableStateOf(ExportFormat.JSON) }
    var range by rememberSaveable { mutableStateOf(ExportRange.ALL) }
    var attachments by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ExportFile?>(null) }
    val options = ExportOptions(format, range, attachments)
    val counts by produceState<Pair<Int, Int>?>(null, range) {
        value = runCatching {
            withContext(Dispatchers.IO) {
                val picked = ExportFormats.select(readAll(AppGraph.chats), range, System.currentTimeMillis())
                picked.size to picked.sumOf { it.second.sumOf { m -> m.attachments.size } }
            }
        }.getOrNull()
    }
    val saveAs = rememberLauncherForActivityResult(CreateAnyDocument()) { uri ->
        val file = pending
        pending = null
        if (uri == null || file == null) {
            busy = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).buffered().use { file.writeTo(it) } }.isSuccess
            }
            busy = false
            Toast.makeText(context, if (ok) tr("Saved · ${file.name}", "저장했어요 · ${file.name}") else tr("Couldn't save", "저장하지 못했어요"), Toast.LENGTH_LONG).show()
        }
    }
    fun run(toDownloads: Boolean) {
        busy = true
        scope.launch {
            try {
                val file = buildExport(context, options)
                if (toDownloads) {
                    saveToDownloads(context, file)
                    busy = false
                    Toast.makeText(context, tr("Saved to Downloads · ${file.name}", "다운로드 폴더에 저장했어요 · ${file.name}"), Toast.LENGTH_LONG).show()
                } else {
                    pending = file
                    saveAs.launch(file.name to file.mime)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                busy = false
                Toast.makeText(context, tr("Couldn't export", "내보내지 못했어요"), Toast.LENGTH_LONG).show()
            }
        }
    }

    SettingsPage(tr("Export chats", "대화 내보내기"), onBack, modifier) {
        Note(tr("A copy of your conversations to keep or move elsewhere. Memories and result cards are not included.", "대화를 보관하거나 옮길 수 있게 파일로 저장해요. 기억과 결과 카드는 들어가지 않아요."), Modifier.padding(top = 4.dp))
        Section(tr("Format", "형식"))
        Segmented(EXPORT_FORMAT_LABELS, format, { format = it })
        Note(
            when (format) {
                ExportFormat.JSON -> tr("Every message with its time and steps; for other apps and backups.", "모든 메시지와 시간, 단계까지. 다른 앱이나 백업용이에요.")
                ExportFormat.MARKDOWN -> tr("Easy to read, and opens in note apps like Obsidian or Notion.", "읽기 쉽고 Obsidian, Notion 같은 메모 앱에서 열려요.")
                ExportFormat.TEXT -> tr("Plain text that opens anywhere.", "어디서나 열리는 일반 텍스트예요.")
            },
        )
        Section(tr("Range", "범위"))
        Segmented(EXPORT_RANGE_LABELS, range, { range = it })
        Section(tr("Attachments", "첨부"))
        Group {
            SwitchRow(PuIcons.Photo, tr("Include attachments", "첨부 파일 포함"), tr("Photos and file text go into a ZIP with the chats", "사진과 파일 내용을 대화와 함께 ZIP으로 묶어요"), attachments, first = true) { attachments = it }
        }
        val n = counts
        Note(
            when {
                n == null -> tr("Counting…", "세는 중…")
                n.first == 0 -> tr("No conversations in this range.", "이 범위에는 대화가 없어요.")
                attachments && n.second > 0 -> tr("${n.first} conversations · ${n.second} attachments", "대화 ${n.first}개 · 첨부 ${n.second}개")
                else -> tr("${n.first} conversations", "대화 ${n.first}개")
            },
        )
        Section(tr("Save", "저장"))
        Group {
            val enabled = !busy && (n?.first ?: 0) > 0
            RowDivider(true)
            SettingRow(PuIcons.File, tr("Save to Downloads", "다운로드 폴더에 저장"), enabled = enabled, onClick = { run(true) }, anchor = "privacy.export") { if (busy) Spinner() else ValueText(null) }
            RowDivider(false)
            SettingRow(PuIcons.Folder, tr("Choose where to save", "저장할 위치 고르기"), sub = tr("Drive, a folder or another app", "드라이브, 폴더, 다른 앱"), enabled = enabled, onClick = { run(false) }) { ValueText(null) }
        }
    }
}
