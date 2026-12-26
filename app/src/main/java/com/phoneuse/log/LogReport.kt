package com.phoneuse.log

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import com.phoneuse.BuildConfig
import com.phoneuse.service.PhoneUseAccessibilityService
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * What a user shares to report a problem: the app, the phone and what the app may do, then [AppLog]. The file also
 * has why Android ended the app the last times, and Android's own recent lines about it. All of it is blocking.
 */
object LogReport {
    private const val MAX_COPY = 60_000
    private const val EXITS = 8
    private const val ANDROID_LINES = 4_000
    private const val ANDROID_WAIT_S = 5L

    /** Writes the file into the cache, in place of an earlier one. */
    fun file(context: Context): File {
        val dir = File(context.cacheDir, "log")
        dir.deleteRecursively()
        dir.mkdirs()
        val time = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT).format(LocalDateTime.now())
        return File(dir, "OpenPhoneUse-log-$time.txt").apply {
            bufferedWriter().use { out ->
                out.appendLine(facts(context)).appendLine()
                out.appendLine("== why the app ended, newest first")
                exits(context).forEach(out::appendLine)
                out.appendLine().appendLine("== the app's log")
                out.appendLine(AppLog.text()).appendLine("== Android's lines about the app")
                androidLines().forEach(out::appendLine)
            }
        }
    }

    /** The last task, short enough to paste into a message. */
    fun lastTask(context: Context): String = facts(context) + "\n\n" + LogText.since(AppLog.text(), AppLog.TASK, MAX_COPY)

    /** Deletes the log and the last file that was shared. */
    fun delete(context: Context) {
        AppLog.clear()
        File(context.cacheDir, "log").deleteRecursively()
    }

    private fun facts(context: Context): String {
        fun yes(on: Boolean?) = if (on == true) "yes" else "no"
        fun allowed(permission: String) = yes(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)
        val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        return listOf(
            "${context.packageName} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}, installed ${time(updated)}",
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.DISPLAY}, ${Build.SUPPORTED_ABIS.first()}",
            "now ${LogText.time(LocalDateTime.now())} ${OffsetDateTime.now().offset}, language ${Locale.getDefault().toLanguageTag()}",
            "accessibility on: ${yes(PhoneUseAccessibilityService.connected.value)}, " +
                "assistant app: ${yes(context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT))}, " +
                "microphone allowed: ${allowed(Manifest.permission.RECORD_AUDIO)}, " +
                "notifications allowed: ${yes(context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled())}, " +
                "battery unrestricted: ${yes(context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName))}",
        ).joinToString("\n")
    }

    private fun exits(context: Context): List<String> =
        context.getSystemService(ActivityManager::class.java)?.getHistoricalProcessExitReasons(null, 0, EXITS).orEmpty()
            .map { "${time(it.timestamp)} $it" }

    /** An app may read its own lines, and no others. They reach back minutes to hours. */
    private fun androidLines(): List<String> = try {
        val logcat = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", "$ANDROID_LINES").redirectErrorStream(true).start()
        // It ends by itself. If it ever does not, the report goes without the rest.
        thread(isDaemon = true) { if (!logcat.waitFor(ANDROID_WAIT_S, TimeUnit.SECONDS)) logcat.destroy() }
        logcat.inputStream.bufferedReader().useLines { lines ->
            lines.filter { LogText.useful(it, AppLog::has) }.map(LogText::clean).toList()
        }
    } catch (e: IOException) {
        listOf("not readable: ${e.message}")
    }

    private fun time(ms: Long): String = LogText.time(LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()))
}
