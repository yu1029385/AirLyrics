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

    /** True when most letters in the track's text are Han characters. */
    fun isChinese(track: String): Boolean {
        var han = 0
        var letters = 0
        for (line in track.lineSequence()) {
            val text = taggedLine.matchEntire(line)?.groupValues?.get(2) ?: continue
            for (character in text) {
                if (!character.isLetter()) continue
                letters++
                if (Character.UnicodeScript.of(character.code) == Character.UnicodeScript.HAN) han++
            }
        }
        return letters > 0 && han * 2 >= letters
    }

    /** Rewrites the text of every timed line and leaves timestamps and other lines as they are. */
    fun convert(track: String, transform: (String) -> String): String =
        track.lineSequence().joinToString("\n") { line ->
            val match = taggedLine.matchEntire(line)
            val text = match?.groupValues?.get(2)
            if (match == null || text.isNullOrBlank()) line else match.groupValues[1] + transform(text)
        }

    /** Never throws; returns [result] unchanged when nothing needs converting or conversion is unavailable. */
    fun apply(context: Context, result: LyricsProviderResult, preference: LyricsScriptPreference): LyricsProviderResult {
        return try {
            val translation = result.translatedLrc?.takeIf { it.isNotBlank() } ?: return result
            if (preference == LyricsScriptPreference.NONE || !isChinese(translation)) return result
            val app = context.applicationContext
            ChineseText.ensureLoaded(app)
            val converted = when (preference) {
                LyricsScriptPreference.TRADITIONAL -> {
                    ChineseToTraditional.ensureLoaded(app)
                    if (!ChineseToTraditional.isLoaded()) return result
                    // A line that already uses Traditional-only characters is left alone.
                    convert(translation) { if (ChineseText.containsTraditional(it)) it else ChineseToTraditional.toTraditional(it) }
                }
                else -> convert(translation) { ChineseText.toSimplified(it) }
            }
            if (converted == translation) result else result.copy(translatedLrc = converted)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            result
        }
    }
}
