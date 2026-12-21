package com.andsi.airlyrics.lyrics.translation

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class GoogleLineTranslatorTest {
    private fun response(text: String) = "[[[\"$text\",\"src\",null,null,10]],null,\"ko\"]"

    private fun translator(request: (String) -> String, attempts: Int = 3) = GoogleLineTranslator(
        targetLanguage = "zh-TW",
        concurrency = 1,
        attempts = attempts,
        sleep = {},
        request = request,
    )

    @Test
    fun segmentsOfOneAnswerAreJoined() {
        val body = "[[[\"你好，\",\"안녕하세요,\",null,null,10],[\"世界\",\"세계\",null,null,10]],null,\"ko\"]"
        assertEquals("你好，世界", GoogleLineTranslator.parseResponse(body))
    }

    @Test
    fun anAnswerWithoutTextIsEmptyNotAFailure() {
        assertEquals("", GoogleLineTranslator.parseResponse("[[[null,\"x\"]],null,\"ko\"]"))
        assertEquals("", GoogleLineTranslator.parseResponse("[]"))
    }

    @Test(expected = JSONException::class)
    fun aMalformedAnswerIsAFailure() {
        GoogleLineTranslator.parseResponse("<html>429</html>")
    }

    @Test
    fun aFailedLineIsRetriedAndTheOthersAreUnaffected() {
        val calls = AtomicInteger(0)
        val result = translator({ url ->
            // The first request of the run fails, every later one succeeds.
            if (calls.incrementAndGet() == 1) throw IOException("HTTP 429") else response("譯")
        }).translate(listOf("a", "b", "c")) { false }
        assertEquals(listOf("譯", "譯", "譯"), result)
        assertEquals(4, calls.get())
    }

    @Test
    fun aLineThatKeepsFailingIsReportedAsNotTranslated() {
        val result = translator({ url ->
            if (url.contains("bad")) throw IOException("HTTP 503") else response("譯")
        }).translate(listOf("good", "bad", "good2")) { false }
        assertEquals(listOf("譯", null, "譯"), result)
    }

    @Test
    fun oneBadLineNeverStopsTheLinesAfterIt() {
        val result = translator({ url ->
            if (url.contains("bad")) throw IOException("HTTP 503") else response("譯")
        }, attempts = 1).translate(listOf("bad1", "bad2", "bad3", "good1", "good2")) { false }
        assertEquals(listOf(null, null, null, "譯", "譯"), result)
    }

    @Test
    fun anUnreachableServiceMakesTheRunGiveUpEarly() {
        val calls = AtomicInteger(0)
        val lines = List(40) { "line $it" }
        val result = translator({ calls.incrementAndGet(); throw IOException("offline") }).translate(lines) { false }
        assertTrue(result.all { it == null })
        assertTrue("gave up after ${calls.get()} requests", calls.get() < 40)
    }

    @Test
    fun cancellationStopsRequests() {
        val calls = AtomicInteger(0)
        val result = translator({ calls.incrementAndGet(); response("譯") }).translate(listOf("a", "b")) { true }
        assertEquals(listOf<String?>(null, null), result)
        assertEquals(0, calls.get())
    }
}
