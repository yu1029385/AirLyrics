package com.andsi.airlyrics.lyrics.translation

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.URLDecoder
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

    /** Answers like the service: by the text asked for and the source language stated. */
    private fun answering(answers: Map<Pair<String, String>, String>, asked: MutableList<Pair<String, String>>) =
        translator({ url ->
            val language = url.substringAfter("sl=").substringBefore('&')
            val text = URLDecoder.decode(url.substringAfter("&q="), "UTF-8")
            asked += text to language
            response(answers[text to language] ?: throw IOException("no answer for $text"))
        })

    @Test
    fun aForeignWordLeftInTheTranslationIsTranslatedAndPutBack() {
        val asked = mutableListOf<Pair<String, String>>()
        val result = answering(
            mapOf(
                ("Can you be my 새색시" to "auto") to "你可以成為我的새색시嗎",
                ("새색시" to "ko") to "新娘",
            ),
            asked,
        ).translate(listOf("Can you be my 새색시")) { false }
        assertEquals(listOf("你可以成為我的新娘嗎"), result)
        assertEquals(listOf("Can you be my 새색시" to "auto", "새색시" to "ko"), asked)
    }

    @Test
    fun aLineReturnedUntranslatedIsAskedForAgainWithItsLanguage() {
        val asked = mutableListOf<Pair<String, String>>()
        val result = answering(
            mapOf(("새색시" to "auto") to "새색시", ("새색시" to "ko") to "新娘"),
            asked,
        ).translate(listOf("새색시")) { false }
        assertEquals(listOf("新娘"), result)
    }

    @Test
    fun aCompleteTranslationNeedsNoSecondRequest() {
        val asked = mutableListOf<Pair<String, String>>()
        val result = answering(mapOf(("사랑해" to "auto") to "我愛你"), asked).translate(listOf("사랑해")) { false }
        assertEquals(listOf("我愛你"), result)
        assertEquals(1, asked.size)
    }

    @Test
    fun aWordTheServiceCannotTranslateStaysAsItWas() {
        val asked = mutableListOf<Pair<String, String>>()
        val result = answering(
            mapOf(("my 지수" to "auto") to "我的지수", ("지수" to "ko") to "지수"),
            asked,
        ).translate(listOf("my 지수")) { false }
        assertEquals(listOf("我的지수"), result)
    }
}
