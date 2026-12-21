package com.andsi.airlyrics.lyrics.translation

import com.andsi.airlyrics.lyrics.parser.LrcParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoTranslationBuilderTest {
    private val header = LrcParser.BY_LINE_TRANSLATION_HEADER
    private val lrc = "[ti:t]\n[00:10.00]안녕하세요\n[00:14.00]보고 싶어\n[00:18.00]Hello world"

    @Test
    fun candidatesSkipMetadataAndBlankLines() {
        val candidates = AutoTranslationBuilder.candidates("$lrc\n[00:20.00]\n")
        assertEquals(listOf("안녕하세요", "보고 싶어", "Hello world"), candidates.map { it.text })
        assertEquals(listOf(10_000L, 14_000L, 18_000L), candidates.map { it.timeMs })
    }

    @Test
    fun romanizationComesBeforeTheTranslationOfTheSameLine() {
        val candidates = AutoTranslationBuilder.candidates(lrc)
        val track = AutoTranslationBuilder.build(candidates, listOf("你好", "我想你", "你好世界"), romanize = true)
        assertEquals("$header\n0\tannyeonghaseyo\n0\t你好\n1\tbogo sipeo\n1\t我想你\n2\t你好世界", track)
    }

    @Test
    fun aSourcesOwnTranslationIsKeptAndNeverReplaced() {
        val candidates = AutoTranslationBuilder.candidates(lrc)
        val track = AutoTranslationBuilder.build(
            candidates,
            translations = listOf("機器譯文", "機器譯文2", null),
            romanize = true,
            existing = listOf("來源譯文", null, null),
        )
        assertEquals("$header\n0\tannyeonghaseyo\n0\t來源譯文\n1\tbogo sipeo\n1\t機器譯文2", track)
    }

    @Test
    fun nothingIsReturnedWhenNothingWasAdded() {
        val candidates = AutoTranslationBuilder.candidates(lrc)
        assertNull(AutoTranslationBuilder.build(candidates, emptyList(), romanize = false))
        assertNull(AutoTranslationBuilder.build(candidates, emptyList(), romanize = false, existing = listOf("a", "b", "c")))
    }

    @Test
    fun linesSharingATimestampEachKeepTheirOwnRows() {
        val layered = "[00:16.00]보고 싶어\n[00:16.00](보고 싶어)\n[00:19.00]사랑해"
        val candidates = AutoTranslationBuilder.candidates(layered)
        val track = AutoTranslationBuilder.build(candidates, listOf("我想你", "(我想你)", "我愛你"), romanize = true)
        val shown = LrcParser.parseWithTranslation(layered, track).map { it.translation }
        assertEquals(listOf("bogo sipeo\n我想你", "(bogo sipeo)\n(我想你)", "saranghae\n我愛你"), shown)
    }

    @Test
    fun linesAreOnlyTranslatedWhenTheyAreNotAlreadyInTheTargetLanguage() {
        assertFalse(AutoTranslationBuilder.shouldTranslate("♪", "zh-TW"))
        assertFalse(AutoTranslationBuilder.shouldTranslate("你好嗎", "zh-TW"))
        assertTrue(AutoTranslationBuilder.shouldTranslate("안녕", "zh-TW"))
        assertTrue(AutoTranslationBuilder.shouldTranslate("Hello", "zh-TW"))
        assertFalse(AutoTranslationBuilder.shouldTranslate("Hello", "en"))
        assertFalse(AutoTranslationBuilder.shouldTranslate("こんにちは", "ja"))
    }

    @Test
    fun layeredVocalsInTheSameLanguageAreStillTranslated() {
        val candidates = AutoTranslationBuilder.candidates(
            "[00:16.00]보고 싶어\n[00:16.00](보고 싶어)\n[00:19.00]사랑해"
        )
        assertFalse(AutoTranslationBuilder.partnerAlreadyTranslated(candidates, 0, "zh-TW"))
        assertFalse(AutoTranslationBuilder.partnerAlreadyTranslated(candidates, 1, "zh-TW"))
    }

    @Test
    fun aLineWhoseTranslationSitsAtTheSameTimestampIsLeftAlone() {
        val candidates = AutoTranslationBuilder.candidates("[00:10.00]보고 싶어\n[00:10.00]我想你\n[00:14.00]사랑해")
        assertTrue(AutoTranslationBuilder.partnerAlreadyTranslated(candidates, 0, "zh-TW"))
        assertFalse(AutoTranslationBuilder.partnerAlreadyTranslated(candidates, 2, "zh-TW"))
    }

    @Test
    fun anEnglishAdLibNextToAKoreanLineDoesNotCountAsItsTranslation() {
        val candidates = AutoTranslationBuilder.candidates("[00:10.00]보고 싶어\n[00:10.00]oh baby")
        assertFalse(AutoTranslationBuilder.partnerAlreadyTranslated(candidates, 0, "en"))
    }
}
