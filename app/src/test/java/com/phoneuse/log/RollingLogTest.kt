package com.phoneuse.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RollingLogTest {
    @get:Rule val folder = TemporaryFolder()
    private val dir get() = File(folder.root, "log")

    @Test fun theLogOutlivesTheProcess() {
        RollingLog(dir, 1_000).add("one")
        val next = RollingLog(dir, 1_000).apply { add("two") }
        assertEquals("one\ntwo\n", next.text())
    }

    @Test fun theNewestLinesStayWithinTheSizeOfTwoFiles() {
        val log = RollingLog(dir, 100)
        for (i in 1..200) log.add("line %03d".format(i))
        val lines = log.text().trimEnd().lines()
        assertEquals("line 200", lines.last())
        // Between one full file and two of them, with no gap.
        assertTrue(log.text().length in 100..200)
        assertEquals((200 - lines.size + 1..200).map { "line %03d".format(it) }, lines)
    }

    @Test fun anEntryLongerThanAFileIsKeptWhole() {
        val log = RollingLog(dir, 10)
        log.add("a".repeat(50))
        log.add("b")
        assertEquals("a".repeat(50) + "\nb\n", log.text())
    }

    @Test fun oldEntriesGoTogetherWithTheirFurtherLines() {
        val log = RollingLog(dir, 40)
        log.add("2026-12-18 10:00 old\n    more of it")
        log.add("2026-12-25 10:00 new\n    more of it")
        log.dropBefore("2026-12-19 00:00")
        assertEquals("2026-12-25 10:00 new\n    more of it\n", log.text())
        log.dropBefore("2027-01-01 00:00")
        assertEquals("", log.text())
    }

    @Test fun clearingLeavesNothing() {
        val log = RollingLog(dir, 10)
        for (i in 1..9) log.add("line $i")
        log.clear()
        assertEquals("", log.text())
        assertFalse(dir.walk().any { it.isFile })
        log.add("again")
        assertEquals("again\n", log.text())
    }
}
