package com.andsi.airlyrics.lyrics.translation

import android.content.Context
import android.util.Log
import com.andsi.airlyrics.core.model.LyricsSettings
import com.andsi.airlyrics.lyrics.LyricsLookupCancellationToken
import com.andsi.airlyrics.lyrics.LyricsProviderResult
import java.util.concurrent.CancellationException

/**
 * Adds a romanization and/or machine translation track to a lyrics result that has none.
 *
 * The output goes into [LyricsProviderResult.translatedLrc], which the floating window already
 * renders according to the existing "original / translation" display setting. Nothing is written
 * to the saved lyrics; translations live in [AutoTranslationCache].
 */
internal object AutoTranslation {
    private const val TAG = "AirLyricsTranslate"
    private const val CACHE_MIN_COVERAGE = 0.9

    fun augment(
        context: Context,
        settings: LyricsSettings,
        targetLanguage: String,
        result: LyricsProviderResult,
        token: LyricsLookupCancellationToken?,
    ): LyricsProviderResult {
        return try {
            augmentOrNull(context.applicationContext, settings, targetLanguage, result, token) ?: result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "auto translation skipped: ${error.javaClass.simpleName}")
            result
        }
    }

    private fun augmentOrNull(
        context: Context,
        settings: LyricsSettings,
        targetLanguage: String,
        result: LyricsProviderResult,
        token: LyricsLookupCancellationToken?,
    ): LyricsProviderResult? {
        if (result.isUntimed || result.lineLrc.isBlank()) return null
        val translateEnabled = settings.autoTranslateEnabled
        val romanizeEnabled = settings.romanizationEnabled
        if (!translateEnabled && !romanizeEnabled) return null

        val candidates = AutoTranslationBuilder.candidates(result.lineLrc)
        if (candidates.isEmpty()) return null

        val providerTranslation = result.translatedLrc?.takeIf { it.isNotBlank() }
        val translations = if (translateEnabled && providerTranslation == null &&
            !AutoTranslationBuilder.looksBilingual(candidates)
        ) {
            translationsFor(context, targetLanguage, result.lineLrc, candidates, token)
        } else {
            emptyList()
        }

        val generated = AutoTranslationBuilder.build(candidates, translations, romanizeEnabled)
        val combined = when {
            generated == null -> return null
            providerTranslation == null -> generated
            // Keep the provider's own translation and put the romanization in front of it.
            else -> generated + "\n" + providerTranslation
        }
        return result.copy(translatedLrc = combined)
    }

    private fun translationsFor(
        context: Context,
        targetLanguage: String,
        lineLrc: String,
        candidates: List<LyricCandidate>,
        token: LyricsLookupCancellationToken?,
    ): List<String?> {
        val cache = AutoTranslationCache(context)
        cache.read(lineLrc, targetLanguage, candidates.size)?.let { return it }

        val wanted = candidates.indices.filter { AutoTranslationBuilder.shouldTranslate(candidates[it].text, targetLanguage) }
        if (wanted.isEmpty()) return emptyList()
        token?.throwIfCancellationRequested()

        val translated = GoogleLineTranslator(targetLanguage)
            .translate(wanted.map { candidates[it].text }) { token?.isCancellationRequested == true }
        token?.throwIfCancellationRequested()

        val aligned = arrayOfNulls<String>(candidates.size)
        wanted.forEachIndexed { position, candidateIndex -> aligned[candidateIndex] = translated.getOrNull(position) }
        val result = aligned.toList()

        val coverage = translated.count { !it.isNullOrBlank() }.toDouble() / wanted.size
        if (coverage >= CACHE_MIN_COVERAGE) cache.write(lineLrc, targetLanguage, result)
        return result
    }

    /** Translation language code understood by the translator, derived from the app language. */
    fun targetLanguage(locale: java.util.Locale): String {
        if (locale.language != "zh") return locale.language.ifEmpty { "en" }
        val traditional = locale.script.equals("Hant", ignoreCase = true) ||
            locale.country.uppercase(java.util.Locale.ROOT) in setOf("TW", "HK", "MO")
        return if (traditional) "zh-TW" else "zh-CN"
    }
}
