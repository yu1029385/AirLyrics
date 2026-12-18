package com.andsi.airlyrics.lyrics.translation

import com.andsi.airlyrics.lyrics.parser.LrcParser
import java.util.Locale

/** One lyric line that can be translated or romanized. */
internal data class LyricCandidate(val timeMs: Long, val text: String)

/**
 * Pure helpers that turn the original line-synced LRC into the extra "translation" track that
 * AirLyrics already knows how to display: romanization and translation lines are emitted at the
 * original timestamps, and the existing [LrcParser.parseWithTranslation] merges them per line.
 */
internal object AutoTranslationBuilder {
    fun candidates(lineLrc: String): List<LyricCandidate> =
        LrcParser.parse(lineLrc)
            .filter { !it.isMetadata && it.text.isNotBlank() }
            .map { LyricCandidate(it.timeMs, it.text.trim()) }

    /**
     * A single LRC that already carries two lines for the same timestamp is a bilingual file;
     * translating it again would translate the existing translation.
     */
    fun looksBilingual(candidates: List<LyricCandidate>): Boolean {
        if (candidates.size < 4) return false
        val distinct = candidates.map { it.timeMs }.toSet().size
        return distinct < candidates.size * 0.9
    }

    fun shouldTranslate(text: String, targetLanguage: String): Boolean {
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return false
        val target = targetLanguage.lowercase(Locale.ROOT).substringBefore('-')
        val hasHan = letters.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
        val hasKana = letters.any {
            val script = Character.UnicodeScript.of(it.code)
            script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA
        }
        val hasHangul = letters.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HANGUL }
        return when (target) {
            "zh" -> !(hasHan && !hasKana && !hasHangul)
            "ja" -> !hasKana
            "ko" -> !hasHangul
            "en" -> letters.count { it.code < 128 } < letters.length * 0.9
            else -> true
        }
    }

    /**
     * Builds the extra LRC track, or null when there is nothing to add.
     *
     * [translations] is aligned with [candidates]; null or blank entries mean "no translation for
     * this line". [existing] holds the translation a lyrics source already supplied for each line;
     * it is kept as is, and a line that has one is never machine translated. Romanization, when
     * requested, is placed before the translation of the same line. Every line is written at the
     * original line's timestamp, so the order never depends on the source's own timestamps.
     *
     * Returns null unless something was added (romanization or a translation), so a source's own
     * translation track is left untouched when there is nothing to add.
     */
    fun build(
        candidates: List<LyricCandidate>,
        translations: List<String?>,
        romanize: Boolean,
        existing: List<String?> = emptyList(),
    ): String? {
        val lines = ArrayList<String>()
        var added = 0
        candidates.forEachIndexed { index, candidate ->
            val tag = timeTag(candidate.timeMs)
            if (romanize && HangulRomanizer.containsHangul(candidate.text)) {
                val romanized = HangulRomanizer.romanize(candidate.text).trim()
                if (romanized.isNotEmpty()) {
                    lines += tag + romanized
                    added++
                }
            }
            val kept = existing.getOrNull(index).orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            kept.forEach { lines += tag + it }
            if (kept.isEmpty()) {
                val translated = translations.getOrNull(index)?.trim().orEmpty()
                if (translated.isNotEmpty() && translated != candidate.text) {
                    lines += tag + translated.replace('\n', ' ')
                    added++
                }
            }
        }
        return if (added == 0) null else lines.joinToString("\n")
    }

    private fun timeTag(timeMs: Long): String {
        val minutes = timeMs / 60_000L
        val seconds = (timeMs % 60_000L) / 1_000L
        val centiseconds = (timeMs % 1_000L) / 10L
        return String.format(Locale.ROOT, "[%02d:%02d.%02d]", minutes, seconds, centiseconds)
    }
}
