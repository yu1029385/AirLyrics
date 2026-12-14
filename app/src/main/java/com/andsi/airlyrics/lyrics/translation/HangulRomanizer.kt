package com.andsi.airlyrics.lyrics.translation

/**
 * Offline Korean romanization following the Revised Romanization of Korean.
 *
 * It applies the sound changes that Revised Romanization transcribes (liaison, nasalization,
 * liquidization, palatalization and aspiration) inside a run of Hangul syllables, and leaves
 * every other character untouched. Tensing is not transcribed, as in the official system.
 * Sound changes are not applied across spaces: each word is romanized on its own.
 */
internal object HangulRomanizer {
    private const val FIRST = 0xAC00
    private const val LAST = 0xD7A3

    // Initial (choseong) indexes used by the rules below.
    private const val I_G = 0
    private const val I_N = 2
    private const val I_D = 3
    private const val I_R = 5
    private const val I_M = 6
    private const val I_B = 7
    private const val I_S = 9
    private const val I_SS = 10
    private const val I_NONE = 11
    private const val I_J = 12
    private const val I_CH = 14
    private const val I_K = 15
    private const val I_T = 16
    private const val I_P = 17
    private const val I_H = 18

    // Final (jongseong) indexes.
    private const val F_NONE = 0
    private const val F_G = 1
    private const val F_N = 4
    private const val F_D = 7
    private const val F_L = 8
    private const val F_M = 16
    private const val F_B = 17
    private const val F_NG = 21

    private const val MEDIAL_I = 20

    private val INITIALS = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"
    )
    private val MEDIALS = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi",
        "yu", "eu", "ui", "i"
    )

    /** Sound of a final that is already one of the seven representative finals. */
    private fun finalSound(final: Int): String = when (final) {
        F_G -> "k"
        F_N -> "n"
        F_D -> "t"
        F_L -> "l"
        F_M -> "m"
        F_B -> "p"
        F_NG -> "ng"
        else -> ""
    }

    private class Syllable(var initial: Int, val medial: Int, var final: Int)

    fun containsHangul(text: String): Boolean = text.any { it.code in FIRST..LAST }

    fun romanize(text: String): String {
        val out = StringBuilder()
        var index = 0
        while (index < text.length) {
            if (text[index].code !in FIRST..LAST) {
                out.append(text[index])
                index++
                continue
            }
            val run = ArrayList<Syllable>()
            while (index < text.length && text[index].code in FIRST..LAST) {
                val code = text[index].code - FIRST
                run += Syllable(code / 588, (code % 588) / 28, code % 28)
                index++
            }
            out.append(romanizeRun(run))
        }
        return out.toString()
    }

    private fun romanizeRun(run: List<Syllable>): String {
        for (position in 0 until run.size - 1) applyBoundary(run[position], run[position + 1])
        val out = StringBuilder()
        var previousFinal = F_NONE
        for (syllable in run) {
            out.append(initialSound(syllable.initial, previousFinal))
            out.append(MEDIALS[syllable.medial])
            val representative = representative(syllable.final)
            out.append(finalSound(representative))
            previousFinal = representative
        }
        return out.toString()
    }

    private fun initialSound(initial: Int, previousFinal: Int): String =
        if (initial == I_R && previousFinal == F_L) "l" else INITIALS[initial]

    /** Reduces any final, simple or compound, to the sound it has before a consonant or a pause. */
    private fun representative(final: Int): Int = when (final) {
        0 -> F_NONE
        1, 2, 3, 9, 24 -> F_G
        4, 5, 6 -> F_N
        7, 19, 20, 22, 23, 25, 27 -> F_D
        8, 11, 12, 13, 15 -> F_L
        10, 16 -> F_M
        14, 17, 18, 26 -> F_B
        21 -> F_NG
        else -> F_NONE
    }

    /** Rewrites the pair of syllables in place so that each one carries the sound it has in speech. */
    private fun applyBoundary(left: Syllable, right: Syllable) {
        val final = left.final
        if (final == F_NONE) return

        if (right.initial == I_NONE) {
            liaison(left, right)
            return
        }

        // Aspiration: a final ㅎ before ㄱ/ㄷ/ㅈ, or a plain stop final before ㅎ.
        if (final == 27 || final == 6 || final == 15) {
            val aspirated = when (right.initial) {
                I_G -> I_K
                I_D -> I_T
                I_J -> I_CH
                else -> -1
            }
            if (aspirated >= 0) {
                right.initial = aspirated
                left.final = when (final) { 6 -> F_N; 15 -> F_L; else -> F_NONE }
                return
            }
        }
        if (right.initial == I_H) {
            val aspirated = when (final) {
                1, 2, 3, 24 -> I_K
                7, 19, 20, 25 -> I_T
                22, 23 -> I_CH
                17, 18, 26 -> I_P
                else -> -1
            }
            if (aspirated >= 0) {
                right.initial = aspirated
                left.final = F_NONE
                return
            }
        }

        var reduced = representative(final)
        if (final == 9 && right.initial == I_G) reduced = F_L

        // Liquidization and nasalization.
        when {
            reduced == F_N && right.initial == I_R -> { reduced = F_L }
            reduced == F_L && right.initial == I_N -> { right.initial = I_R }
            (reduced == F_G || reduced == F_D || reduced == F_B) && right.initial == I_R -> {
                right.initial = I_N
                reduced = nasal(reduced)
            }
            (reduced == F_M || reduced == F_NG) && right.initial == I_R -> { right.initial = I_N }
            (reduced == F_G || reduced == F_D || reduced == F_B) && (right.initial == I_N || right.initial == I_M) ->
                reduced = nasal(reduced)
        }
        left.final = reduced
    }

    private fun nasal(final: Int): Int = when (final) {
        F_G -> F_NG
        F_D -> F_N
        F_B -> F_M
        else -> final
    }

    /** The final moves onto a following syllable that starts with the silent ㅇ. */
    private fun liaison(left: Syllable, right: Syllable) {
        val final = left.final
        if (final == F_NG) return
        // ㄷ/ㅌ before 이 is palatalized: 같이 → gachi, 굳이 → guji.
        if (right.medial == MEDIAL_I) {
            if (final == 7) { left.final = F_NONE; right.initial = I_J; return }
            if (final == 25) { left.final = F_NONE; right.initial = I_CH; return }
        }
        val (remaining, moved) = when (final) {
            1 -> F_NONE to I_G
            2 -> F_NONE to 1
            3 -> F_G to I_S
            4 -> F_NONE to I_N
            5 -> F_N to I_J
            6 -> F_N to SILENT
            7 -> F_NONE to I_D
            8 -> F_NONE to I_R
            9 -> F_L to I_G
            10 -> F_L to I_M
            11 -> F_L to I_B
            12 -> F_L to I_S
            13 -> F_L to I_T
            14 -> F_L to I_P
            15 -> F_L to SILENT
            16 -> F_NONE to I_M
            17 -> F_NONE to I_B
            18 -> F_B to I_S
            19 -> F_NONE to I_S
            20 -> F_NONE to I_SS
            22 -> F_NONE to I_J
            23 -> F_NONE to I_CH
            24 -> F_NONE to I_K
            25 -> F_NONE to I_T
            26 -> F_NONE to I_P
            27 -> F_NONE to SILENT
            else -> return
        }
        left.final = remaining
        if (moved != SILENT) right.initial = moved
    }

    private const val SILENT = -1
}
