package com.andsi.airlyrics.lyrics.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserByLineTranslationTest {
    private val header = LrcParser.BY_LINE_TRANSLATION_HEADER

    @Test
    fun rowsAreAttachedByLyricLineNumberNotByTime() {
        val lrc = "[ti:t]\n[00:10.00]one\n[00:10.00]two\n[00:20.00]three"
        val track = "$header\n0\tA\n1\tB1\n1\tB2\n2\tC"
        val lines = LrcParser.parseWithTranslation(lrc, track).filter { !it.isMetadata }
        assertEquals(listOf("A", "B1\nB2", "C"), lines.map { it.translation })
        assertEquals(listOf("one", "two", "three"), lines.map { it.text })
    }

    @Test
    fun linesWithoutRowsHaveNoTranslation() {
        val lines = LrcParser.parseWithTranslation("[00:10.00]one\n[00:20.00]two", "$header\n1\tB")
        assertEquals(listOf(null, "B"), lines.map { it.translation })
    }

    @Test
    fun aRowThatRepeatsTheOriginalTextIsDropped() {
        val lines = LrcParser.parseWithTranslation("[00:10.00]Oh oh oh", "$header\n0\tOh oh oh")
        assertEquals(listOf<String?>(null), lines.map { it.translation })
    }

    @Test
    fun malformedRowsAreIgnored() {
        val lines = LrcParser.parseWithTranslation("[00:10.00]one", "$header\nnot a row\nx\tY\n\t\n0\tOK")
        assertEquals(listOf("OK"), lines.map { it.translation })
    }

    @Test
    fun ordinaryTranslationTracksStillMatchByTime() {
        val lines = LrcParser.parseWithTranslation("[00:10.00]one\n[00:20.00]two", "[00:10.20]uno\n[00:20.10]dos")
        assertEquals(listOf("uno", "dos"), lines.map { it.translation })
    }
}
