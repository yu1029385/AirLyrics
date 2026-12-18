package com.andsi.airlyrics.lyrics.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoTranslationBuilderTest {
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
        assertEquals(
            "[00:10.00]annyeonghaseyo\n[00:10.00]你好\n[00:14.00]bogo sipeo\n[00:14.00]我想你\n[00:18.00]你好世界",
            track
        )
    }

    @Test
    fun aSourcesOwnTranslationIsKeptAtTheLyricsTimestampsAndNeverReplaced() {
        val candidates = AutoTranslationBuilder.candidates(lrc)
        val track = AutoTranslationBuilder.build(
            candidates,
            translations = listOf("機器譯文", "機器譯文2", null),
            romanize = true,
            existing = listOf("來源譯文", null, null),
        )
        assertEquals(
            "[00:10.00]annyeonghaseyo\n[00:10.00]來源譯文\n[00:14.00]bogo sipeo\n[00:14.00]機器譯文2",
            track
        )
    }

    @Test
    fun nothingIsReturnedWhenNothingWasAdded() {
        val candidates = AutoTranslationBuilder.candidates(lrc)
        assertNull(AutoTranslationBuilder.build(candidates, emptyList(), romanize = false))
        assertNull(AutoTranslationBuilder.build(candidates, emptyList(), romanize = false, existing = listOf("a", "b", "c")))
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
    fun aBilingualLrcIsRecognizedByItsDuplicateTimestamps() {
        val bilingual = AutoTranslationBuilder.candidates(
            "[00:10.00]a\n[00:10.00]甲\n[00:14.00]b\n[00:14.00]乙\n[00:18.00]c\n[00:18.00]丙"
        )
        assertTrue(AutoTranslationBuilder.looksBilingual(bilingual))
        assertFalse(AutoTranslationBuilder.looksBilingual(AutoTranslationBuilder.candidates(lrc)))
    }
}
