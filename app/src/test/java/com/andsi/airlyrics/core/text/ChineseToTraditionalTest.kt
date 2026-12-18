package com.andsi.airlyrics.core.text

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

class ChineseToTraditionalTest {
    @Before
    fun loadDictionaries() {
        val directory = listOf(
            File("src/main/assets/opencc"),
            File("app/src/main/assets/opencc")
        ).firstOrNull(File::isDirectory) ?: error("dictionary directory not found")
        ChineseToTraditional.resetForTest()
        ChineseToTraditional.loadFromDirectory(directory)
    }

    @After
    fun unload() {
        ChineseToTraditional.resetForTest()
    }

    @Test
    fun phrasesSettleAmbiguousCharacters() {
        assertEquals("後來的我們", ChineseToTraditional.toTraditional("后来的我们"))
        assertEquals("以後再也不會", ChineseToTraditional.toTraditional("以后再也不会"))
        assertEquals("你的頭髮", ChineseToTraditional.toTraditional("你的头发"))
        assertEquals("皇后", ChineseToTraditional.toTraditional("皇后"))
        assertEquals("一隻小鳥", ChineseToTraditional.toTraditional("一只小鸟"))
        assertEquals("乾淨的天空", ChineseToTraditional.toTraditional("干净的天空"))
        assertEquals("公里", ChineseToTraditional.toTraditional("公里"))
    }

    @Test
    fun taiwanStandardFormsAreUsed() {
        assertEquals("裡面很安靜", ChineseToTraditional.toTraditional("里面很安静"))
        assertEquals("夢裡的夜晚", ChineseToTraditional.toTraditional("梦里的夜晚"))
        assertEquals("著急", ChineseToTraditional.toTraditional("着急"))
    }

    @Test
    fun ordinaryLyricLinesConvertCharacterByCharacter() {
        assertEquals("謝謝你愛我", ChineseToTraditional.toTraditional("谢谢你爱我"))
        assertEquals("留下我一個人，孤單地等待", ChineseToTraditional.toTraditional("留下我一个人，孤单地等待"))
        assertEquals("雲在天上飄", ChineseToTraditional.toTraditional("云在天上飘"))
    }

    @Test
    fun textThatNeedsNoConversionIsKept() {
        assertEquals("我想你", ChineseToTraditional.toTraditional("我想你"))
        assertEquals("Baby, come back 回來", ChineseToTraditional.toTraditional("Baby, come back 回来"))
        assertEquals("♪ ♪", ChineseToTraditional.toTraditional("♪ ♪"))
        assertEquals("", ChineseToTraditional.toTraditional(""))
        assertEquals("發現你的愛", ChineseToTraditional.toTraditional("發現你的愛"))
    }

    @Test
    fun textIsReturnedUnchangedUntilTheDictionariesAreLoaded() {
        ChineseToTraditional.resetForTest()
        assertEquals("谢谢你", ChineseToTraditional.toTraditional("谢谢你"))
    }
}
