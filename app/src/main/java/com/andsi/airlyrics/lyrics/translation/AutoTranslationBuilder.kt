package com.andsi.airlyrics.lyrics.translation

import com.andsi.airlyrics.lyrics.parser.LrcParser
import java.util.Locale

/** One lyric line that can be translated or romanized. */
internal data class LyricCandidate(val timeMs: Long, val text: String)

/**
 * Pure helpers that turn the original line-synced LRC into the extra "translation" track that
 * AirLyrics already knows how to display: romanization and translation rows addressed by lyric
 * line number, which [LrcParser.parseWithTranslation] attaches to the matching lines.
 */
internal object AutoTranslationBuilder {
    fun candidates(lineLrc: String): List<LyricCandidate> =
        LrcParser.parse(lineLrc)
            .filter { !it.isMetadata && it.text.isNotBlank() }
            .map { LyricCandidate(it.timeMs, it.text.trim()) }

    /**
     * True when another lyric line at the same timestamp is already written in the target language
     * and in a different script, which is how bilingual LRC files carry their translation. Layered
     * vocals in the same language do not count, so such songs are still translated. Only for
     * targets in a non-Latin script: there a Latin line at the same time is usually an ad-lib.
     */
    fun partnerAlreadyTranslated(candidates: List<LyricCandidate>, index: Int, targetLanguage: String): Boolean {
        val target = targetLanguage.lowercase(Locale.ROOT).substringBefore('-')
        if (target != "zh" && target != "ja" && target != "ko") return false
        val line = candidates[index]
        return candidates.indices.any { other ->
            other != index &&
                candidates[other].timeMs == line.timeMs &&
                candidates[other].text.any { it.isLetter() } &&
                !shouldTranslate(candidates[other].text, targetLanguage) &&
                shouldTranslate(line.text, targetLanguage)
        }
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
     * Builds the extra translation track, or null when there is nothing to add.
     *
     * [translations] is aligned with [candidates]; null or blank entries mean "no translation for
     * this line". [existing] holds the translation a lyrics source already supplied for each line;
     * it is kept as is, and a line that has one is never machine translated. Romanization, when
     * requested, is placed before the translation of the same line.
     *
     * The track is addressed by line number ([LrcParser.BY_LINE_TRANSLATION_HEADER]), never by
     * timestamp, so lines that share a timestamp and sources whose timestamps drift cannot
     * misplace a row. Nothing is returned unless something was added (romanization or a translation),
     * so a source's own translation track is left untouched when there is nothing to add.
     */
    fun build(
        candidates: List<LyricCandidate>,
        translations: List<String?>,
        romanize: Boolean,
        existing: List<String?> = emptyList(),
    ): String? {
        val rows = ArrayList<String>()
        var added = 0
        candidates.forEachIndexed { index, candidate ->
            if (romanize && HangulRomanizer.containsHangul(candidate.text)) {
                val romanized = HangulRomanizer.romanize(candidate.text).trim()
                if (romanized.isNotEmpty()) {
                    rows += "$index\t$romanized"
                    added++
                }
            }
            val kept = existing.getOrNull(index).orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            kept.forEach { rows += "$index\t$it" }
            if (kept.isEmpty()) {
                val translated = translations.getOrNull(index)?.trim().orEmpty()
                if (translated.isNotEmpty() && translated != candidate.text) {
                    rows += "$index\t" + translated.replace('\n', ' ')
                    added++
                }
            }
        }
        return if (added == 0) null else (listOf(LrcParser.BY_LINE_TRANSLATION_HEADER) + rows).joinToString("\n")
    }
}
