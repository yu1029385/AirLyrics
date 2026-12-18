package com.andsi.airlyrics.lyrics.translation

import com.andsi.airlyrics.core.model.LyricsScriptPreference
import com.andsi.airlyrics.core.text.ChineseText
import com.andsi.airlyrics.core.text.ChineseToTraditional
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class ProviderTranslationScriptTest {
    @Before
    fun loadDictionaries() {
        val directory = listOf(
            File("src/main/assets/opencc"),
            File("app/src/main/assets/opencc")
        ).firstOrNull(File::isDirectory) ?: error("dictionary directory not found")
        ChineseText.resetForTest()
        ChineseText.loadFromDirectory(directory)
        ChineseToTraditional.resetForTest()
        ChineseToTraditional.loadFromDirectory(directory)
    }

    @After
    fun unload() {
        ChineseText.resetForTest()
        ChineseToTraditional.resetForTest()
    }

    private fun convert(track: String, preference: LyricsScriptPreference) = ProviderTranslationScript.convertScript(
        track,
        preference,
        toTraditional = ChineseToTraditional::toTraditional,
        containsTraditional = ChineseText::containsTraditional,
        toSimplified = ChineseText::toSimplified,
    )

    @Test
    fun chineseTracksAreRecognizedByTheirText() {
        assertTrue(ProviderTranslationScript.isChinese("[00:10.00]没有你的夜晚\n[00:14.00]我想你"))
        assertFalse(ProviderTranslationScript.isChinese("[00:10.00]I miss you\n[00:14.00]Stay with me"))
        assertFalse(ProviderTranslationScript.isChinese(""))
        assertTrue(ProviderTranslationScript.isChineseText(listOf("没有你的夜晚", "我想你")))
    }

    @Test
    fun onlyTheTextOfTimedLinesIsRewritten() {
        val track = "[ti:歌名]\n[00:10.00]没有你\n[00:12.50][00:30.00]我爱你\n[00:14.00]\n"
        val converted = ProviderTranslationScript.convert(track) { "<$it>" }
        assertEquals("[ti:歌名]\n[00:10.00]<没有你>\n[00:12.50][00:30.00]<我爱你>\n[00:14.00]\n", converted)
    }

    @Test
    fun simplifiedLinesBecomeTraditionalWhenTraditionalIsPreferred() {
        assertEquals(
            "[00:10.00]沒有你的夜晚\n[00:18.00]我想你\n[00:22.00]我愛你",
            convert("[00:10.00]没有你的夜晚\n[00:18.00]我想你\n[00:22.00]我爱你", LyricsScriptPreference.TRADITIONAL)
        )
    }

    @Test
    fun aTranslationThatIsMostlyEnglishStillGetsItsChineseLinesConverted() {
        val track = "[00:10.00]没有你的夜晚\n[00:12.00]I can't sleep without you\n[00:14.00]Baby come back to me\n" +
            "[00:16.00]Stay with me tonight\n[00:18.00]我想你\n[00:20.00]Oh oh oh\n[00:22.00]Baby 我爱你"
        assertEquals(
            "[00:10.00]沒有你的夜晚\n[00:12.00]I can't sleep without you\n[00:14.00]Baby come back to me\n" +
                "[00:16.00]Stay with me tonight\n[00:18.00]我想你\n[00:20.00]Oh oh oh\n[00:22.00]Baby 我愛你",
            convert(track, LyricsScriptPreference.TRADITIONAL)
        )
    }

    @Test
    fun linesThatAlreadyUseTraditionalCharactersAreKept() {
        assertEquals(
            "[00:10.00]沒有你的夜晚\n[00:12.00]我愛你",
            convert("[00:10.00]沒有你的夜晚\n[00:12.00]我爱你", LyricsScriptPreference.TRADITIONAL)
        )
    }

    @Test
    fun simplifiedIsPreferredConvertsTheOtherWay() {
        assertEquals(
            "[00:10.00]没有你的夜晚",
            convert("[00:10.00]沒有你的夜晚", LyricsScriptPreference.SIMPLIFIED)
        )
    }

    @Test
    fun noPreferenceLeavesTheTranslationAlone() {
        val track = "[00:10.00]没有你的夜晚"
        assertEquals(track, convert(track, LyricsScriptPreference.NONE))
    }

    @Test
    fun japaneseAndKoreanTranslationsAreNeverTreatedAsChinese() {
        val japanese = "[00:10.00]愛してる\n[00:12.00]会いたい\n[00:14.00]国"
        assertEquals(japanese, convert(japanese, LyricsScriptPreference.TRADITIONAL))
        val korean = "[00:10.00]사랑해\n[00:12.00]보고 싶어"
        assertEquals(korean, convert(korean, LyricsScriptPreference.TRADITIONAL))
    }
}
