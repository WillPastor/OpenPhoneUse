package com.phoneuse.ui.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.phoneuse.BuildConfig
import com.phoneuse.i18n.tr
import com.phoneuse.log.AppLog
import com.phoneuse.log.LogReport
import com.phoneuse.ui.chat.copyToClipboard
import com.phoneuse.ui.theme.PuIcons
import com.phoneuse.ui.theme.pu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class LogAction { SHARE, SAVE, COPY, DELETE }

private suspend fun perform(action: LogAction, context: Context) {
    fun say(line: String) = Toast.makeText(context, line, Toast.LENGTH_LONG).show()
    when (action) {
        LogAction.SHARE -> share(context, withContext(Dispatchers.IO) { LogReport.file(context) })
        LogAction.SAVE -> {
            val file = withContext(Dispatchers.IO) { LogReport.file(context) }
            saveToDownloads(context, ExportFile(file.name, "text/plain") { out -> file.inputStream().use { it.copyTo(out) } })
            say(tr("Saved to Downloads · ${file.name}", "다운로드 폴더에 저장했어요 · ${file.name}"))
        }
        LogAction.COPY -> copyToClipboard(context, withContext(Dispatchers.IO) { LogReport.lastTask(context) })
        LogAction.DELETE -> {
            withContext(Dispatchers.IO) { LogReport.delete(context) }
            say(tr("Deleted the log", "로그를 지웠어요"))
        }
    }
}

private fun share(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, file.name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    try {
        context.startActivity(Intent.createChooser(send, tr("Share the log", "로그 공유")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, tr("No app can open this", "열 수 있는 앱이 없어요"), Toast.LENGTH_SHORT).show()
    }
}

/** "앱 로그": what the app did in the last days ([AppLog]), to send to someone who looks into a problem. */
@Composable
internal fun LogPage(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<LogAction?>(null) }
    val run: (LogAction) -> Unit = { action ->
        if (busy == null) scope.launch {
            busy = action
            try {
                perform(action, context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("LogPage", "$action failed", e)
                Toast.makeText(context, tr("That didn't work. Try again", "안 됐어요. 다시 해 보세요"), Toast.LENGTH_LONG).show()
            } finally {
                busy = null
            }
        }
    }
    SettingsPage(tr("App log", "앱 로그"), onBack, modifier) {
        Note(
            tr(
                "What the app did in the last week: each step, how long it took, voice input and errors. Send it when something went wrong. It stays on this phone until you share it.",
                "지난 일주일 동안 앱이 한 일이에요. 단계와 걸린 시간, 음성 입력, 오류가 들어 있어요. 문제가 생겼을 때 보내 주세요. 공유하기 전에는 이 폰에만 있어요.",
            ),
        )
        Note(
            if (BuildConfig.DEBUG) tr(
                "This test version also records the text on the screen during a task, and what you asked for. Share it only with someone who may see that.",
                "이 테스트 버전은 작업 중 화면에 있던 글자와 부탁한 내용도 기록해요. 그걸 봐도 되는 사람에게만 공유하세요.",
            ) else tr(
                "Your messages and the text on the screen are not in it, but an error can quote a few words.",
                "메시지와 화면의 글자는 들어 있지 않지만, 오류에는 몇 마디가 인용될 수 있어요.",
            ),
            color = if (BuildConfig.DEBUG) pu.danger else pu.textSub,
        )
        Section(tr("Share", "공유"))
        Group {
            LogRow(PuIcons.Send, tr("Share the log", "로그 공유"), tr("As a text file, with any app", "텍스트 파일로, 원하는 앱으로"), LogAction.SHARE, busy, run, first = true)
            LogRow(PuIcons.File, tr("Save to Downloads", "다운로드 폴더에 저장"), null, LogAction.SAVE, busy, run)
            LogRow(PuIcons.Copy, tr("Copy the last task", "마지막 작업 복사"), tr("To paste into a message", "메시지에 붙여 넣을 수 있어요"), LogAction.COPY, busy, run)
        }
        Section(tr("Delete", "삭제"))
        Group { LogRow(PuIcons.Trash, tr("Delete the log", "로그 삭제"), null, LogAction.DELETE, busy, run, first = true) }
    }
}

@Composable
private fun LogRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String?, action: LogAction, busy: LogAction?, run: (LogAction) -> Unit, first: Boolean = false,
) {
    RowDivider(first)
    SettingRow(
        icon, title, sub = sub, color = if (action == LogAction.DELETE) pu.danger else pu.text, enabled = busy == null, onClick = { run(action) },
    ) { if (busy == action) Spinner() }
}
