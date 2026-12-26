package com.phoneuse.log

import android.content.Context
import android.util.Log
import com.phoneuse.BuildConfig
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

/**
 * The app's log, kept for a week in its private storage. So a problem can be looked into later and without a computer:
 * Android drops an app's lines within minutes on a busy phone, and shows them only to a connected computer.
 *
 * Use it in place of android.util.Log, which still gets every line: `import com.phoneuse.log.AppLog as Log`. The lines
 * of the app's java.util.logging loggers, such as PU_TRACE, are kept too. [LogText.clean] takes keys and codes out.
 */
object AppLog {
    /** What the line about a new task starts with; [LogReport.lastTask] looks for it. */
    const val TASK = "task started:"

    private const val MAX_BYTES = 1_000_000L
    private const val KEEP_DAYS = 7L
    private const val MAX_WORDS = 500
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "app-log").apply { isDaemon = true } }
    private val tags: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile private var log: RollingLog? = null

    fun init(context: Context) {
        val log = RollingLog(File(context.noBackupFilesDir, "log"), MAX_BYTES).also { this.log = it }
        write { log.dropBefore(LogText.time(LocalDateTime.now().minusDays(KEEP_DAYS))) }
        Logger.getLogger("").addHandler(Loggers)
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            keep('E', "App", "crash in thread ${thread.name}", e)
            // The process ends after this, so the line has to be written first.
            runCatching { writer.submit {}.get(2, TimeUnit.SECONDS) }
            next?.uncaughtException(thread, e)
        }
        i("App", "app started: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}")
    }

    fun d(tag: String, message: String) {
        Log.d(tag, message)
        keep('D', tag, message)
    }

    fun i(tag: String, message: String) {
        Log.i(tag, message)
        keep('I', tag, message)
    }

    fun w(tag: String, message: String, e: Throwable? = null) {
        Log.w(tag, message, e)
        keep('W', tag, message, e)
    }

    fun e(tag: String, message: String, e: Throwable? = null) {
        Log.e(tag, message, e)
        keep('E', tag, message, e)
    }

    /** What the user or the model said, for a line: the words in debug builds only, as with PU_TRACE. */
    fun words(text: String?): String = when {
        text == null -> "nothing"
        BuildConfig.DEBUG -> "\"${text.take(MAX_WORDS)}\""
        else -> "${text.length} characters"
    }

    /** Everything kept so far. Blocking. */
    fun text(): String = writer.submit(Callable { log?.text().orEmpty() }).get()

    /** Blocking. */
    fun clear() {
        writer.submit { log?.clear() }.get()
    }

    /** Whether lines with [tag] are kept here. */
    internal fun has(tag: String): Boolean = tag in tags

    private fun keep(level: Char, tag: String, message: String, e: Throwable? = null) {
        val log = log ?: return
        val at = LocalDateTime.now()
        tags += tag
        write { log.add(LogText.entry(at, level, tag, if (e == null) message else "$message\n${e.stackTraceToString()}")) }
    }

    private fun write(block: () -> Unit) = writer.execute {
        try {
            block()
        } catch (e: IOException) {
            // A full disk costs lines, never the app.
            Log.w("AppLog", "not written: ${e.message}")
        }
    }

    private object Loggers : Handler() {
        override fun publish(record: LogRecord) {
            val name = record.loggerName.orEmpty()
            // The app's own loggers have a plain name, a library's is that of a package or class.
            if (name.isEmpty() || '.' in name) return
            val level = when {
                record.level.intValue() >= Level.SEVERE.intValue() -> 'E'
                record.level.intValue() >= Level.WARNING.intValue() -> 'W'
                else -> 'I'
            }
            keep(level, name, record.message.orEmpty(), record.thrown)
        }

        override fun flush() = Unit
        override fun close() = Unit
    }
}
