package com.andsi.airlyrics.lyrics.translation

import android.content.Context
import android.util.Log
import com.andsi.airlyrics.core.model.LyricsScriptPreference
import com.andsi.airlyrics.core.model.LyricsSettings
import com.andsi.airlyrics.lyrics.LyricsProviderResult
import com.andsi.airlyrics.lyrics.parser.LrcParser
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Translates lyric lines; implemented by [GoogleLineTranslator] and replaceable in tests. */
internal fun interface LineTranslator {
    /**
     * Returns one entry per input line: the translation, an empty string when the service had
     * nothing to say, or null where the line could not be translated and should be tried again.
     */
    fun translate(lines: List<String>, isCancelled: () -> Boolean): List<String?>
}

/**
 * Adds a romanization and/or machine translation track to a lyrics result.
 *
 * The output goes into [LyricsProviderResult.translatedLrc], which the floating window already
 * renders according to the existing "original / translation" display setting. Nothing is written
 * to the saved lyrics; translations live in [AutoTranslationCache].
 *
 * Showing lyrics never waits for the network: [augmentCached] is instant (romanization is local and
 * translations come from the cache), and [translateInBackground] fetches missing translations
 * afterwards, retrying the lines that failed, and hands back an updated result each time more
 * lines are translated.
 */
internal object AutoTranslation {
    private const val TAG = "AirLyricsTranslate"
    private const val PASSES = 4
    private const val PASS_PAUSE_MS = 2_500L

    internal var translatorFactory: (String) -> LineTranslator = { GoogleLineTranslator(it) }
    internal var pause: (Long) -> Unit = { Thread.sleep(it) }

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AirLyrics-AutoTranslation").apply { isDaemon = true }
    }

    private class Job(val future: Future<*>) {
        @Volatile var cancelled = false
    }

    @Volatile private var pending: Job? = null

    /** What one round of fetching achieved. */
    internal class Outcome(val result: LyricsProviderResult?, val remaining: Int)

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
                AutoTranslationCache(context.applicationContext).read(result.lineLrc, targetLanguage, it.scope, candidates.size)
            }
            compose(settings, result, candidates, cached.orEmpty()) ?: result
        } catch (error: Exception) {
            Log.w(TAG, "auto translation skipped: ${error.javaClass.simpleName}")
            result
        }
    }

    /**
     * Starts fetching the missing translations on a background thread. Lines that fail are tried
     * again in later rounds; [onDone] is called with the updated result after every round that
     * translated something. A newer call cancels this one.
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
                for (round in 0 until PASSES) {
                    if (job?.cancelled == true) return@submit
                    val outcome = translateMissing(appContext, settings, targetLanguage, result) { job?.cancelled == true }
                    if (job?.cancelled == true) return@submit
                    outcome.result?.let(onDone)
                    if (outcome.remaining == 0) return@submit
                    if (round < PASSES - 1) pause(PASS_PAUSE_MS * (round + 1))
                }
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

    /** Fetches the translations that are not cached yet and stores whatever succeeded. */
    internal fun translateMissing(
        context: Context,
        settings: LyricsSettings,
        targetLanguage: String,
        result: LyricsProviderResult,
        isCancelled: () -> Boolean,
    ): Outcome {
        val candidates = candidatesFor(settings, result) ?: return Outcome(null, 0)
        val plan = translationPlan(settings, result, candidates, targetLanguage) ?: return Outcome(null, 0)
        val cache = AutoTranslationCache(context)
        val known = cache.read(result.lineLrc, targetLanguage, plan.scope, candidates.size)
            ?: List<String?>(candidates.size) { null }

        // A null entry has not been translated yet; an empty one was answered and needs nothing.
        val missing = plan.wanted.filter { known[it] == null }
        if (missing.isEmpty()) return Outcome(null, 0)

        val translated = translatorFactory(targetLanguage).translate(missing.map { candidates[it].text }, isCancelled)
        if (isCancelled()) return Outcome(null, missing.size)

        val merged = known.toMutableList()
        missing.forEachIndexed { position, index -> merged[index] = translated.getOrNull(position) ?: merged[index] }
        val obtained = missing.count { merged[it] != null }
        if (obtained == 0) return Outcome(null, missing.size)

        cache.write(result.lineLrc, targetLanguage, plan.scope, merged)
        return Outcome(compose(settings, result, candidates, merged), missing.size - obtained)
    }

    private class Plan(val wanted: List<Int>) {
        /** Identifies exactly which lines are translated, so a full and a gap-only result never share a cache entry. */
        val scope: String = wanted.joinToString(",")
    }

    private fun candidatesFor(settings: LyricsSettings, result: LyricsProviderResult): List<LyricCandidate>? {
        if (result.isUntimed || result.lineLrc.isBlank()) return null
        if (!settings.autoTranslateEnabled && !settings.romanizationEnabled) return null
        return AutoTranslationBuilder.candidates(result.lineLrc).takeIf { it.isNotEmpty() }
    }

    /**
     * Which lines need an online translation. Without a provider translation that is every line;
     * with one, only the lines the provider left out. Lines that share a timestamp with a line that
     * is already in the target language are left out too. Null when there is nothing to fetch.
     */
    private fun translationPlan(
        settings: LyricsSettings,
        result: LyricsProviderResult,
        candidates: List<LyricCandidate>,
        targetLanguage: String,
    ): Plan? {
        if (!settings.autoTranslateEnabled) return null
        val provider = result.translatedLrc?.takeIf { it.isNotBlank() }
        val covered = if (provider == null) emptySet() else coveredByProvider(result.lineLrc, provider, candidates, targetLanguage)
            ?: return null
        val wanted = candidates.indices.filter {
            it !in covered &&
                AutoTranslationBuilder.shouldTranslate(candidates[it].text, targetLanguage) &&
                !AutoTranslationBuilder.partnerAlreadyTranslated(candidates, it, targetLanguage)
        }
        return wanted.takeIf { it.isNotEmpty() }?.let(::Plan)
    }

    /**
     * Lines of the lyrics that already show a provider translation, found with the same matching the
     * display uses. Null when the provider's translation cannot be lined up with the lyrics, or when it
     * is in another language family than ours, so that the two are never mixed.
     */
    private fun coveredByProvider(
        lineLrc: String,
        provider: String,
        candidates: List<LyricCandidate>,
        targetLanguage: String,
    ): Set<Int>? {
        val texts = providerTextsByLine(lineLrc, provider, candidates.size) ?: return null
        // Judge the language from the lines the provider really translated; a line it returned
        // unchanged (typically English in a Korean song) counts as missing, not as English.
        val translated = texts.filterNot { it.isNullOrBlank() }.map { it.orEmpty() }
        if (translated.isNotEmpty() && ProviderTranslationScript.isChineseText(translated) != targetLanguage.startsWith("zh")) {
            return null
        }
        return texts.indices.filter { !texts[it].isNullOrBlank() }.toSet()
    }

    /** The provider's translation for each lyric line, found with the same matching the display uses. */
    private fun providerTextsByLine(lineLrc: String, provider: String, lineCount: Int): List<String?>? {
        val lines = LrcParser.parseWithTranslation(lineLrc, provider).filter { !it.isMetadata && it.text.isNotBlank() }
        return if (lines.size == lineCount) lines.map { it.translation } else null
    }

    private fun compose(
        settings: LyricsSettings,
        result: LyricsProviderResult,
        candidates: List<LyricCandidate>,
        translations: List<String?>,
    ): LyricsProviderResult? {
        val provider = result.translatedLrc?.takeIf { it.isNotBlank() }
        val existing = provider?.let { providerTextsByLine(result.lineLrc, it, candidates.size) ?: return null }
        val track = AutoTranslationBuilder.build(candidates, translations, settings.romanizationEnabled, existing.orEmpty())
            ?: return null
        return result.copy(translatedLrc = track)
    }

    /** Translation language code understood by the translator, derived from the app language. */
    fun targetLanguage(locale: Locale, preference: LyricsScriptPreference = LyricsScriptPreference.NONE): String {
        if (locale.language != "zh") return locale.language.ifEmpty { "en" }
        return when (preference) {
            LyricsScriptPreference.TRADITIONAL -> "zh-TW"
            LyricsScriptPreference.SIMPLIFIED -> "zh-CN"
            LyricsScriptPreference.NONE -> {
                val traditional = locale.script.equals("Hant", ignoreCase = true) ||
                    locale.country.uppercase(Locale.ROOT) in setOf("TW", "HK", "MO")
                if (traditional) "zh-TW" else "zh-CN"
            }
        }
    }
}
