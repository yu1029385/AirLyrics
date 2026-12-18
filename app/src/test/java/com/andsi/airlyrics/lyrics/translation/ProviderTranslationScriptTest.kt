package com.andsi.airlyrics.lyrics.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderTranslationScriptTest {
    @Test
    fun chineseTracksAreRecognizedByTheirText() {
        assertTrue(ProviderTranslationScript.isChinese("[00:10.00]没有你的夜晚\n[00:14.00]我想你"))
        assertFalse(ProviderTranslationScript.isChinese("[00:10.00]I miss you\n[00:14.00]Stay with me"))
        assertFalse(ProviderTranslationScript.isChinese(""))
    }

    @Test
    fun onlyTheTextOfTimedLinesIsRewritten() {
        val track = "[ti:歌名]\n[00:10.00]没有你\n[00:12.50][00:30.00]我爱你\n[00:14.00]\n"
        val converted = ProviderTranslationScript.convert(track) { "<$it>" }
        assertEquals("[ti:歌名]\n[00:10.00]<没有你>\n[00:12.50][00:30.00]<我爱你>\n[00:14.00]\n", converted)
    }
}
