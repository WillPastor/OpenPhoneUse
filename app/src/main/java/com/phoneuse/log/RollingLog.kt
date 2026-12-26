package com.phoneuse.log

import java.io.File
import java.io.FileOutputStream

/**
 * The newest lines of a log, in two files of at most [maxBytes] each: a full one takes the place of the older one. So
 * the log outlives the process and never grows. Blocking, and one thread at a time ([AppLog] has one for it).
 */
class RollingLog(private val dir: File, private val maxBytes: Long) {
    private val older = File(dir, "app.1.log")
    private val newer = File(dir, "app.log")

    fun add(entry: String) {
        val bytes = "$entry\n".toByteArray()
        if (newer.length() > 0 && newer.length() + bytes.size > maxBytes) {
            older.delete()
            if (!newer.renameTo(older)) newer.delete()
        }
        dir.mkdirs()
        FileOutputStream(newer, true).use { it.write(bytes) }
    }

    /** All of it, oldest first. */
    fun text(): String = listOf(older, newer).filter { it.exists() }.joinToString("") { it.readText() }

    /** Drops every entry from before [time], which looks like the time an entry starts with ([LogText.time]). */
    fun dropBefore(time: String) {
        for (file in listOf(older, newer)) {
            if (!file.exists()) continue
            val lines = file.readLines()
            // The further lines of an entry are indented, so they never count as the first one to keep.
            val keep = lines.indexOfFirst { it >= time }
            if (keep < 0) file.delete() else if (keep > 0) file.writeText(lines.drop(keep).joinToString("") { "$it\n" })
        }
    }

    fun clear() {
        older.delete()
        newer.delete()
    }
}
