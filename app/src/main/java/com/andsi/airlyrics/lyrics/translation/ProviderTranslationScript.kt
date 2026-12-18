package com.andsi.airlyrics.lyrics.translation

import android.content.Context
import com.andsi.airlyrics.core.model.LyricsScriptPreference
import com.andsi.airlyrics.core.text.ChineseText
import com.andsi.airlyrics.core.text.ChineseToTraditional
import com.andsi.airlyrics.lyrics.LyricsProviderResult
import java.util.concurrent.CancellationException

/**
 * Puts a lyrics source's own Chinese translation into the script the user chose, so the source's
 * human translation is not shown in Simplified Chinese next to a Traditional interface.
 */
internal object ProviderTranslationScript {
    private val taggedLine = Regex("^((?:\\[[^\\]]*])+)(.*)$")

    private fun textsOf(track: String): List<String> =
        track.lineSequence().mapNotNull { taggedLine.matchEntire(it)?.groupValues?.get(2) }.toList()

    private fun script(character: Char): Character.UnicodeScript = Character.UnicodeScript.of(character.code)

    private fun isKanaOrHangul(character: Char): Boolean = when (script(character)) {
        Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL -> true
        else -> false
    }

    /** True when most letters in [texts] are Han characters. */
    fun isChineseText(texts: List<String>): Boolean {
        var han = 0
        var letters = 0
        for (text in texts) for (character in text) {
            if (!character.isLetter()) continue
            letters++
            if (script(character) == Character.UnicodeScript.HAN) han++
        }
        return letters > 0 && han * 2 >= letters
    }

    fun isChinese(track: String): Boolean = isChineseText(textsOf(track))

    /** A line written in Chinese characters, possibly mixed with Latin text, but without kana or hangul. */
    private fun isChineseLine(text: String): Boolean =
        text.any { script(it) == Character.UnicodeScript.HAN } && text.none(::isKanaOrHangul)

    /** Japanese or Korean text: kanji there must not be treated as Simplified Chinese. */
    private fun looksJapaneseOrKorean(texts: List<String>): Boolean {
        var kana = 0
        var letters = 0
        for (text in texts) for (character in text) {
            if (!character.isLetter()) continue
            letters++
            if (isKanaOrHangul(character)) kana++
        }
        return letters > 0 && kana * 10 >= letters
    }

    /** Rewrites the text of every timed line and leaves timestamps and other lines as they are. */
    fun convert(track: String, transform: (String) -> String): String =
        track.lineSequence().joinToString("\n") { line ->
            val match = taggedLine.matchEntire(line)
            val text = match?.groupValues?.get(2)
            if (match == null || text.isNullOrBlank()) line else match.groupValues[1] + transform(text)
        }

    /**
     * Converts the Chinese lines of [track] to the preferred script and leaves every other line alone,
     * so a translation that is mostly English with a few Chinese lines is handled line by line.
     */
    fun convertScript(
        track: String,
        preference: LyricsScriptPreference,
        toTraditional: (String) -> String,
        containsTraditional: (String) -> Boolean,
        toSimplified: (String) -> String,
    ): String {
        if (preference == LyricsScriptPreference.NONE) return track
        val texts = textsOf(track)
        if (texts.none(::isChineseLine) || looksJapaneseOrKorean(texts)) return track
        return convert(track) { line ->
            when {
                !isChineseLine(line) -> line
                preference == LyricsScriptPreference.TRADITIONAL ->
                    // A line that already uses Traditional-only characters is left alone.
                    if (containsTraditional(line)) line else toTraditional(line)
                else -> toSimplified(line)
            }
        }
    }

    /** Never throws; returns [result] unchanged when nothing needs converting or conversion is unavailable. */
    fun apply(context: Context, result: LyricsProviderResult, preference: LyricsScriptPreference): LyricsProviderResult {
        return try {
            val translation = result.translatedLrc?.takeIf { it.isNotBlank() } ?: return result
            if (preference == LyricsScriptPreference.NONE) return result
            val app = context.applicationContext
            ChineseText.ensureLoaded(app)
            if (preference == LyricsScriptPreference.TRADITIONAL) {
                ChineseToTraditional.ensureLoaded(app)
                if (!ChineseToTraditional.isLoaded()) return result
            }
            val converted = convertScript(
                translation,
                preference,
                toTraditional = ChineseToTraditional::toTraditional,
                containsTraditional = ChineseText::containsTraditional,
                toSimplified = ChineseText::toSimplified,
            )
            if (converted == translation) result else result.copy(translatedLrc = converted)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            result
        }
    }
}
