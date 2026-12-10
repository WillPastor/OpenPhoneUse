package com.phoneuse.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun extractsQueriesFromWebSearchCall() {
        val single = WebSearch.parseCall(obj("""{"type":"web_search_call","id":"ws_1","status":"completed","action":{"type":"search","query":"주말 전시"}}"""))
        assertEquals(WebSearchCall("ws_1", listOf("주말 전시")), single)
        val many = WebSearch.parseCall(obj("""{"type":"web_search_call","id":"ws_2","action":{"type":"search","query":"a","queries":["a","b"]}}"""))
        assertEquals(listOf("a", "b"), many!!.queries)
        val pending = WebSearch.parseCall(obj("""{"type":"web_search_call","id":"ws_3","status":"in_progress"}"""))
        assertEquals(WebSearchCall("ws_3", emptyList()), pending)
        assertNull(WebSearch.parseCall(obj("""{"type":"message","id":"m"}""")))
    }

    @Test fun collectsUrlCitations() {
        val output = Json.parseToJsonElement(
            """[
              {"type":"web_search_call","id":"ws_1","action":{"type":"search","query":"x"}},
              {"type":"message","content":[{"type":"output_text","text":"…","annotations":[
                {"type":"url_citation","url":"https://museum.example/a","title":"시립 미술관","start_index":0,"end_index":3},
                {"type":"url_citation","url":"https://museum.example/a","title":"dup","start_index":5,"end_index":6},
                {"type":"file_citation","file_id":"f"},
                {"type":"url_citation","url":"https://blog.example.com/post","title":""},
                {"type":"url_citation","url":"javascript:alert(1)","title":"bad"}
              ]}]}
            ]""",
        ).jsonArray
        assertEquals(
            listOf(Citation("시립 미술관", "https://museum.example/a"), Citation("blog.example.com", "https://blog.example.com/post")),
            WebSearch.citations(output),
        )
    }

    @Test fun stripsInlineCitationMarks() {
        val raw = "분산해도 손실을 막을 수는 없습니다.\n\uE200cite\uE202turn853051search1\uE202turn853051search4\uE201\n\n토스에서 확인했어요."
        assertEquals("분산해도 손실을 막을 수는 없습니다.\n\n토스에서 확인했어요.", WebSearch.stripMarks(raw))
        assertEquals("맑아요 12도.", WebSearch.stripMarks("맑아요 12도. \uE200cite\uE202turn0search0\uE201"))
        // Mid-stream, a mark not yet closed is hidden.
        assertEquals("맑아요", WebSearch.stripMarks("맑아요 \uE200cite\uE202tur"))
        assertEquals("그대로 둬요 (cite)", WebSearch.stripMarks("그대로 둬요 (cite)"))
    }

    @Test fun aRemovedMarkDoesNotJoinTheSpacesAroundIt() {
        // As in real answers: a mark after a sentence, with the next sentence on the same line.
        assertEquals(
            "후지산은 해발 3,776m예요. 마지막 분화는 1707년이에요.",
            WebSearch.stripMarks("후지산은 해발 3,776m예요. \uE200cite\uE202turn0search4\uE201 마지막 분화는 1707년이에요."),
        )
        // Inside a sentence, two marks in a row, and the end of a table cell.
        assertEquals("서울은 맑아요.", WebSearch.stripMarks("서울은 \uE200cite\uE202turn0search0\uE201 맑아요."))
        assertEquals(
            "맑아요. 내일은 비가 와요.",
            WebSearch.stripMarks("맑아요. \uE200cite\uE202turn0search0\uE201 \uE200cite\uE202turn0search1\uE201 내일은 비가 와요."),
        )
        assertEquals("| 무료 배송. |", WebSearch.stripMarks("| 무료 배송. \uE200cite\uE202turn0view0\uE201 |"))
        // A mark that touches no space leaves none; a space only between two marks still leaves one.
        assertEquals("맑아요", WebSearch.stripMarks("맑\uE200cite\uE202turn0search0\uE201아요"))
        assertEquals("맑아요 내일은", WebSearch.stripMarks("맑아요\uE200cite\uE202turn0search0\uE201 \uE200cite\uE202turn0search1\uE201내일은"))
        // Spaces on one side of a mark stay as written: indentation at the start of a line, and four after a mark.
        assertEquals("목록:\n  - 항목", WebSearch.stripMarks("목록:\n\uE200cite\uE202turn0search2\uE201  - 항목"))
        assertEquals("합계:    42", WebSearch.stripMarks("합계:\uE200cite\uE202turn0search0\uE201    42"))
        // With spaces or tabs on both sides, all of those before the mark stay and none after it: two spaces stay
        // two, and a tab stays a tab. A double space away from a mark stays too.
        assertEquals("맑아요.  내일은", WebSearch.stripMarks("맑아요.  \uE200cite\uE202turn0search0\uE201 내일은"))
        assertEquals("맑아요.\t내일은", WebSearch.stripMarks("맑아요.\t\uE200cite\uE202turn0search0\uE201 내일은"))
        assertEquals("두 칸  띄운 글 끝", WebSearch.stripMarks("두 칸  띄운 글 \uE200cite\uE202turn0search0\uE201 끝"))
        // At the start of a line all of them stay: they are indentation, and two spaces keep a bullet nested.
        assertEquals("- 과일\n  - 사과", WebSearch.stripMarks("- 과일\n \uE200cite\uE202turn0search0\uE201 - 사과"))
        // A stray opening character not closed before the next mark is removed on its own, so the spaces after it
        // still count.
        assertEquals("맑아요 내일은", WebSearch.stripMarks("맑아요\uE200 내일은 \uE200cite\uE202turn0search0\uE201"))
        assertEquals("목록:\n  - 항목", WebSearch.stripMarks("목록:\n\uE200  - 항목 \uE200cite\uE202turn0search0\uE201"))
    }

    @Test fun streamedTextIsTheStartOfTheFinalText() {
        // Like a real answer, and with two spaces before the mark, which the streamed text keeps at its end until
        // the mark arrives.
        val answers = listOf(
            "후지산은 해발 3,776m예요. \uE200cite\uE202turn0search4\uE201 마지막 분화는 1707년이에요.",
            "후지산은 해발 3,776m예요.  \uE200cite\uE202turn0search4\uE201 마지막 분화는 1707년이에요.",
        )
        for (raw in answers) {
            val whole = WebSearch.stripMarks(raw)
            for (end in 1..raw.length) {
                val shown = WebSearch.stripMarks(raw.substring(0, end))
                assertTrue("after $end characters: $shown", whole.startsWith(shown))
            }
        }
    }
}
