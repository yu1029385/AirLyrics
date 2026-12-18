package com.andsi.airlyrics.lyrics.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HangulRomanizerTest {
    private fun assertRomanized(expected: String, hangul: String) =
        assertEquals(hangul, expected, HangulRomanizer.romanize(hangul))

    @Test
    fun plainSyllablesFollowRevisedRomanization() {
        assertRomanized("annyeonghaseyo", "안녕하세요")
        assertRomanized("saranghae", "사랑해")
        assertRomanized("bogo sipeo", "보고 싶어")
        assertRomanized("barabwa", "바라봐")
        assertRomanized("mwo", "뭐")
        assertRomanized("naui", "나의")
        assertRomanized("gwaenchana", "괜찮아")
    }

    @Test
    fun finalConsonantsMoveOntoAFollowingVowel() {
        assertRomanized("gapsi", "값이")
        assertRomanized("babeul", "밥을")
        assertRomanized("dari", "달이")
        assertRomanized("masisseo", "맛있어")
        assertRomanized("isseo", "있어")
        assertRomanized("joa", "좋아")
        assertRomanized("ana", "않아")
    }

    @Test
    fun soundChangesAcrossSyllablesAreTranscribed() {
        assertRomanized("gachi", "같이")
        assertRomanized("guji", "굳이")
        assertRomanized("kkochi", "꽃이")
        assertRomanized("gungmul", "국물")
        assertRomanized("silla", "신라")
        assertRomanized("seollal", "설날")
        assertRomanized("jongnyu", "종류")
        assertRomanized("dongnip", "독립")
        assertRomanized("seomni", "섭리")
        assertRomanized("jota", "좋다")
        assertRomanized("noko", "놓고")
        assertRomanized("datyeo", "닫혀")
    }

    @Test
    fun finalsBeforeAConsonantOrAPauseUseTheirRepresentativeSound() {
        assertRomanized("ikda", "읽다")
        assertRomanized("itda", "있다")
        assertRomanized("hakgyo", "학교")
        assertRomanized("bakke", "밖에")
        assertRomanized("ape", "앞에")
    }

    @Test
    fun otherCharactersPassThrough() {
        assertRomanized("Love neoreul", "Love 너를")
        assertRomanized("ㅋㅋ useo", "ㅋㅋ 웃어")
        assertRomanized("", "")
    }

    @Test
    fun hangulIsDetected() {
        assertTrue(HangulRomanizer.containsHangul("Love 너를"))
        assertFalse(HangulRomanizer.containsHangul("Love you"))
        assertFalse(HangulRomanizer.containsHangul("ㅋㅋ"))
    }
}
