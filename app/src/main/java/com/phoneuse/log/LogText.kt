package com.phoneuse.log

import com.phoneuse.phone.SmsParsers
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How the entries of [AppLog] look, and what never gets into them. Plain JVM code. */
object LogText {
    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)

    /** Room for an exception with its cause, which comes last. */
    private const val MAX_ENTRY = 8_000
    private const val HIDDEN = "●●●"

    /** Keys and sign-ins as they look in a header, a link, a JSON body or on their own, and card numbers. */
    private val secrets = listOf(
        Regex("""(?i)\b(bearer|basic)\s+[\w.~+/=-]{8,}""") to "$1 $HIDDEN",
        Regex("""(?i)([?&](?:key|api_?key|token|access_token|refresh_token|id_token|client_secret|code)=)[^&\s"'|]+""") to "$1$HIDDEN",
        Regex("""(?i)("(?:api_?key|token|access_token|refresh_token|id_token|client_secret|password|authorization)"\s*:\s*")[^"]+""") to "$1$HIDDEN",
        Regex("""\b(?:sk|xai|gsk|ghp|gho|ntn|secret)[-_][\w-]{16,}""") to HIDDEN,
        Regex("""\bAIza[\w-]{20,}""") to HIDDEN,
        Regex("""\beyJ[\w-]{8,}\.[\w-]+(?:\.[\w-]*)?""") to HIDDEN,
        Regex("""(?<![\d.])(?:\d[ -]?){12,18}\d(?![\d.])""") to HIDDEN,
    )

    /** Android's lines about drawing, input and windows: many, and never the reason for a problem here. */
    private val chatter = Regex(
        """VRI\[.*|View|ViewRootImpl.*|BLASTBufferQueue.*|BufferQueue.*|Insets.*|Surface.*|HWUI|HardwareRenderer|Adreno.*|vulkan|""" +
            """Input(Transport|MethodManager.*)|Ime.*|DecorView|WindowOnBackDispatcher|Choreographer|GraphicsEnvironment|NativeCustomFrequencyManager|""" +
            """perf_hint|IDS_TAG|ApplicationLoaders|nativeloader|OpenGLRenderer|WindowManager|CompatChangeReporter|DesktopModeFlags.*""",
    )
    private val androidLine = Regex("""^[\d-]+ [\d:.]+ +\d+ +\d+ [VDIWEF] (.*?) *: .*""")

    /** Sorts like the time itself. */
    fun time(at: LocalDateTime): String = TIME.format(at)

    fun entry(at: LocalDateTime, level: Char, tag: String, text: String): String =
        "${time(at)} $level $tag: " + clean(text).take(MAX_ENTRY).trimEnd().lines().joinToString("\n    ")

    /** [text] without keys, sign-ins, card numbers and one-time codes. */
    fun clean(text: String): String = SmsParsers.maskCodes(secrets.fold(text) { t, (secret, hidden) -> secret.replace(t, hidden) })

    /** What [log] has from its last line with [start] on, or all of it without one. Whole lines, about [max] characters at most. */
    fun since(log: String, start: String, max: Int): String {
        val at = log.lastIndexOf(start)
        val part = if (at < 0) log else log.substring(log.lastIndexOf('\n', at) + 1)
        return if (part.length <= max) part else "...\n" + part.takeLast(max).substringAfter('\n')
    }

    /** True for a line of Android's log (`-v threadtime`) worth sharing: no chatter, and not from a [own] tag, which [AppLog] has already. */
    fun useful(line: String, own: (tag: String) -> Boolean): Boolean {
        val tag = androidLine.matchEntire(line)?.groupValues?.get(1) ?: return false
        return !own(tag) && !chatter.matches(tag)
    }
}
