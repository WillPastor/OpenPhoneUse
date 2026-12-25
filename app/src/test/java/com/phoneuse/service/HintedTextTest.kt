package com.phoneuse.service

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class HintedTextTest {
    @Test fun discardedWriteOpensFieldAndRetriesOnceAfterFocus() = runTest {
        val events = mutableListOf<String>()
        var polls = 0
        assertEquals(true, setHintedText(
            "compact", "draft",
            write = { events.add("write $it") },
            read = { events.add("read $it"); if ("write editor" in events) "draft" else "" },
            open = { events.add("tap") },
            focused = { if (++polls == 1) null else "editor" },
        ))
        assertEquals(listOf("write compact", "read compact", "tap", "read editor", "write editor", "read editor"), events)
        assertEquals(2, polls)
    }

    @Test fun placeholderEchoesDraftUntilExpansionReplacesItWithAnEmptyEditor() = runTest {
        val writes = mutableListOf<String>()
        var expanded = false
        assertEquals(true, setHintedText(
            "placeholder", "draft",
            write = writes::add,
            read = { if (it in writes) "draft" else "" },
            open = { expanded = true; true },
            focused = { if (expanded) "editor" else null },
            focusable = false,
        ))
        assertEquals(listOf("placeholder", "editor"), writes)
    }

    @Test fun anEditorThatCannotBeVerifiedFailsEvenWhileThePlaceholderEchoesTheDraft() = runTest {
        val writes = mutableListOf<String>()
        assertEquals(false, setHintedText(
            "placeholder", "draft",
            write = writes::add,
            read = { if (it == "placeholder") "draft" else null },
            open = { true },
            focused = { "relabelled editor" },
            focusable = false,
        ))
        assertEquals(listOf("placeholder"), writes)
    }

    @Test fun anEchoIsNotAStoredDraftWhenTheEditorCannotBeOpened() = runTest {
        val writes = mutableListOf<String>()
        assertEquals(false, setHintedText(
            "placeholder", "draft", writes::add, { "draft" }, { false }, { error("focus") }, focusable = false,
        ))
        assertEquals(listOf("placeholder"), writes)
    }

    @Test fun anEchoIsNotAStoredDraftWhenNoEditorTakesFocus() = runTest {
        val writes = mutableListOf<String>()
        assertEquals(false, setHintedText(
            "placeholder", "draft", writes::add, { "draft" }, { true }, { null }, focusable = false,
        ))
        assertEquals(listOf("placeholder"), writes)
    }

    @Test fun acceptedFormattedNumberDoesNotRetry() = runTest {
        val formatted = "010-1234-5678"
        assertEquals(true, setHintedText(
            1, "01012345678", { true }, { formatted }, { error("tap") }, { null }, focusable = false,
        ))
    }

    @Test fun refusedWriteFallsThroughToOverlappingEditorWithAnotherId() = runTest {
        val writes = mutableListOf<Int>()
        val result = setHintedText(
            1, "draft", { writes.add(it); false }, { error("read") }, { error("retry") }, { null },
        ) ?: writes.add(2)
        assertTrue(result)
        assertEquals(listOf(1, 2), writes)
    }

    @Test fun retainedWriteDoesNotTap() = runTest {
        assertEquals(true, setHintedText(1, "draft", { true }, { "draft" }, { error("tap") }, { null }))
    }

    @Test fun missingFocusOrAnExistingDraftPreventsASecondWrite() = runTest {
        for (focus in listOf(null, 2)) {
            val writes = mutableListOf<Int>()
            assertEquals(false, setHintedText(1, "draft", writes::add, { if (it == 1) "" else "existing" }, { true }, { focus }))
            assertEquals(listOf(1), writes)
        }
    }

    @Test fun expandedEditorMayFormatTheRetry() = runTest {
        val writes = mutableListOf<Int>()
        assertEquals(true, setHintedText(
            1, "01012345678", writes::add,
            read = { if (it == 2 && it in writes) "010-1234-5678" else "" },
            open = { true }, focused = { 2 },
        ))
        assertEquals(listOf(1, 2), writes)
    }

    @Test fun expandedEditorRejectsChangedValuesAfterRetry() = runTest {
        for ((text, retained) in listOf(
            "01012345678" to "999",
            "01012345678" to "010-1234-567",
            "01012345678" to "010-1234-5679",
            "+01012345678" to "010-1234-5678",
            "draft1" to "draft-1",
        )) {
            val writes = mutableListOf<Int>()
            assertEquals(retained, false, setHintedText(
                1, text, writes::add,
                read = { if (it == 2 && it in writes) retained else "" },
                open = { true }, focused = { 2 },
            ))
            assertEquals(listOf(1, 2), writes)
        }
    }

    @Test fun failedVerificationDoesNotRepeatTheWrite() = runTest {
        val writes = mutableListOf<Int>()
        assertEquals(false, setHintedText(1, "draft", writes::add, { "" }, { true }, { 2 }))
        assertEquals(listOf(1, 2), writes)
    }
}
