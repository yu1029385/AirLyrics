package com.andsi.airlyrics.lyrics.translation

import android.content.Context
import android.util.Log
import com.andsi.airlyrics.core.model.LyricsSettings
import com.andsi.airlyrics.lyrics.LyricsProviderResult
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Translates lyric lines; implemented by [GoogleLineTranslator] and replaceable in tests. */
internal fun interface LineTranslator {
    /** Returns one entry per input line; null where the line could not be translated. */
    fun translate(lines: List<String>, isCancelled: () -> Boolean): List<String?>
}

/**
 * Adds a romanization and/or machine translation track to a lyrics result that has none.
 *
 * The output goes into [LyricsProviderResult.translatedLrc], which the floating window already
 * renders according to the existing "original / translation" display setting. Nothing is written
 * to the saved lyrics; translations live in [AutoTranslationCache].
 *
 * Showing lyrics never waits for the network: [augmentCached] is instant (romanization is local and
 * translations come from the cache), and [translateInBackground] fetches missing translations
 * afterwards and hands back an updated result for the caller to display.
 */
internal object AutoTranslation {
    private const val TAG = "AirLyricsTranslate"
    private const val CACHE_MIN_COVERAGE = 0.9

    internal var translatorFactory: (String) -> LineTranslator = { GoogleLineTranslator(it) }

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AirLyrics-AutoTranslation").apply { isDaemon = true }
    }

    private class Job(val future: Future<*>) {
        @Volatile var cancelled = false
    }

    @Volatile private var pending: Job? = null

    /** Instant: romanization plus any translation that is already cached. Never uses the network. */
    fun augmentCached(
        context: Context,
        settings: LyricsSettings,
        targetLanguage: String,
        result: LyricsProviderResult,
    ): LyricsProviderResult {
        return try {
            val candidates = candidatesFor(settings, result) ?: return result
            val plan = translationPlan(settings, result, candidates, targetLanguage)
            val cached = plan?.let {
                AutoTranslationCache(context.applicationContext).read(result.lineLrc, targetLanguage, candidates.size)
            }
            compose(settings, result, candidates, cached.orEmpty()) ?: result
        } catch (error: Exception) {
            Log.w(TAG, "auto translation skipped: ${error.javaClass.simpleName}")
            result
        }
    }

    /**
     * Starts fetching the missing translation on a background thread and calls [onDone] with the
     * updated result, only if a translation was actually obtained. A newer call cancels this one.
     */
    fun translateInBackground(
        context: Context,
        settings: LyricsSettings,
        targetLanguage: String,
        result: LyricsProviderResult,
        onDone: (LyricsProviderResult) -> Unit,
    ) {
        cancelPending()
        val appContext = context.applicationContext
        var job: Job? = null
        val future = executor.submit {
            try {
                val updated = translateMissing(appContext, settings, targetLanguage, result) { job?.cancelled == true }
                if (updated != null && job?.cancelled != true) onDone(updated)
            } catch (ignored: CancellationException) {
            } catch (ignored: InterruptedException) {
            } catch (error: Exception) {
                Log.w(TAG, "background translation failed: ${error.javaClass.simpleName}")
            }
        }
        job = Job(future).also { pending = it }
    }

    fun cancelPending() {
        pending?.let {
            it.cancelled = true
            it.future.cancel(true)
        }
        pending = null
    }

    /** Fetches translations that are not cached yet. Returns null when there is nothing new to show. */
    internal fun translateMissing(
        context: Context,
        settings: LyricsSettings,
        targetLanguage: String,
        result: LyricsProviderResult,
        isCancelled: () -> Boolean,
    ): LyricsProviderResult? {
        val candidates = candidatesFor(settings, result) ?: return null
        val plan = translationPlan(settings, result, candidates, targetLanguage) ?: return null
        val cache = AutoTranslationCache(context)
        if (cache.read(result.lineLrc, targetLanguage, candidates.size) != null) return null

        val translated = translatorFactory(targetLanguage)
            .translate(plan.wanted.map { candidates[it].text }, isCancelled)
        if (isCancelled()) return null

        val aligned = arrayOfNulls<String>(candidates.size)
        plan.wanted.forEachIndexed { position, index -> aligned[index] = translated.getOrNull(position) }
        val translations = aligned.toList()
        val obtained = translated.count { !it.isNullOrBlank() }
        if (obtained == 0) return null
        if (obtained.toDouble() / plan.wanted.size >= CACHE_MIN_COVERAGE) {
            cache.write(result.lineLrc, targetLanguage, translations)
        }
        return compose(settings, result, candidates, translations)
    }

    private class Plan(val wanted: List<Int>)

    private fun candidatesFor(settings: LyricsSettings, result: LyricsProviderResult): List<LyricCandidate>? {
        if (result.isUntimed || result.lineLrc.isBlank()) return null
        if (!settings.autoTranslateEnabled && !settings.romanizationEnabled) return null
        return AutoTranslationBuilder.candidates(result.lineLrc).takeIf { it.isNotEmpty() }
    }

    /** Which lines need an online translation; null when the provider already has one or it is off. */
    private fun translationPlan(
        settings: LyricsSettings,
        result: LyricsProviderResult,
        candidates: List<LyricCandidate>,
        targetLanguage: String,
    ): Plan? {
        if (!settings.autoTranslateEnabled) return null
        if (!result.translatedLrc.isNullOrBlank()) return null
        if (AutoTranslationBuilder.looksBilingual(candidates)) return null
        val wanted = candidates.indices.filter {
            AutoTranslationBuilder.shouldTranslate(candidates[it].text, targetLanguage)
        }
        return wanted.takeIf { it.isNotEmpty() }?.let(::Plan)
    }

    private fun compose(
        settings: LyricsSettings,
        result: LyricsProviderResult,
        candidates: List<LyricCandidate>,
        translations: List<String?>,
    ): LyricsProviderResult? {
        val providerTranslation = result.translatedLrc?.takeIf { it.isNotBlank() }
        val generated = AutoTranslationBuilder.build(candidates, translations, settings.romanizationEnabled)
            ?: return null
        // Keep the provider's own translation and put the romanization in front of it.
        val combined = if (providerTranslation == null) generated else generated + "\n" + providerTranslation
        return result.copy(translatedLrc = combined)
    }

    /** Translation language code understood by the translator, derived from the app language. */
    fun targetLanguage(locale: Locale): String {
        if (locale.language != "zh") return locale.language.ifEmpty { "en" }
        val traditional = locale.script.equals("Hant", ignoreCase = true) ||
            locale.country.uppercase(Locale.ROOT) in setOf("TW", "HK", "MO")
        return if (traditional) "zh-TW" else "zh-CN"
    }
}
