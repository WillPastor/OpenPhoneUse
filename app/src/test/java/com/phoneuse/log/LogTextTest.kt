package com.phoneuse.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class LogTextTest {
    private val at = LocalDateTime.of(2026, 12, 31, 23, 59, 58, 7_000_000)

    @Test fun anEntryStartsWithItsTimeAndIndentsWhatFollows() {
        assertEquals("2026-12-31 23:59:58.007 W PhoneUse: failed\n    java.io.IOException: gone", LogText.entry(at, 'W', "PhoneUse", "failed\njava.io.IOException: gone\n"))
        // A week is counted by comparing text, so the times have to sort across a new year.
        assertTrue(LogText.time(at) < LogText.time(at.plusSeconds(2)))
    }

    @Test fun keysAndSignInsNeverGetIn() {
        val secret = "Zq3xW9_kLm7Rt5Vb2Np8"
        val lines = listOf(
            "Authorization: Bearer $secret", "key sk-ant-api03-$secret rejected", "xai-$secret", "AIzaSy$secret", "ghp_$secret",
            "https://example.com/v1?key=$secret&alt=sse", "https://example.com/callback?code=$secret&state=1",
            """{"access_token":"$secret","expires_in":3600}""", """{"client_secret": "$secret"}""", "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.$secret",
        )
        for (line in lines) assertFalse(line, secret in LogText.clean(line))
        assertEquals("""{"access_token":"●●●","expires_in":3600}""", LogText.clean(lines[7]))
        assertFalse("4111" in LogText.clean("card 4111 1111 1111 1111 saved"))
    }

    @Test fun oneTimeCodesAreHidden() {
        assertEquals("notification: Your verification code is ●●●●●●", LogText.clean("notification: Your verification code is 482913"))
    }

    @Test fun whatHelpsToFindAProblemStays() {
        for (line in listOf(
            "step=3 in=18234 cached=16384 out=212 ms=5231",
            """HTTP 400 {"error":{"type":"invalid_request_error","message":"prompt is too long"}}""",
            "step=4 call=tap args={\"x\":540,\"y\":1216} -> OK",
            "voice input closed, recognizers 1, unlocked",
        )) assertEquals(line, LogText.clean(line))
    }

    @Test fun theLastTaskIsCopiedFromItsFirstLineOn() {
        val log = "1 app started\n2 task started: A\n3 step\n4 task started: B\n5 step\n"
        assertEquals("4 task started: B\n5 step\n", LogText.since(log, "task started:", 100))
        assertEquals(log, LogText.since(log, "never", 1_000))
        // A long one keeps its end, in whole lines.
        assertEquals("...\n5 step\n", LogText.since(log, "task started:", 12))
    }

    @Test fun androidsLinesWithoutTheChatterAndWithoutOurOwn() {
        fun useful(line: String) = LogText.useful(line) { it == "PhoneUse" }
        assertTrue(useful("12-26 00:26:51.123  1234  5678 E AudioRecord: start() status -38"))
        assertTrue(useful("12-26 00:26:51.123 11234 15678 W honeuse.skydive: Long monitor contention"))
        assertFalse(useful("12-26 00:26:51.123  1234  5678 I PhoneUse: step=3"))
        assertFalse(useful("12-26 00:26:51.123  1234  5678 I VRI[MainActivity]@59f9aa0: relayout"))
        assertFalse(useful("12-26 00:26:51.123  1234  5678 D View    : setRequestedFrameRate"))
        assertFalse(useful("--------- beginning of main"))
    }
}
