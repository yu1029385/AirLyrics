package com.andsi.airlyrics.lyrics.translation

import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Translates lyric lines with Google's public web translation endpoint (no API key).
 *
 * The endpoint is unofficial and throttles bursts, so every line is retried with a growing pause
 * and a failed line never stops the others. Only when nothing at all has worked after several
 * lines (offline, or blocked) does the run give up early. Callers keep whatever succeeded.
 */
internal class GoogleLineTranslator(
    private val targetLanguage: String,
    private val concurrency: Int = 3,
    private val totalTimeoutSeconds: Long = 45,
    private val attempts: Int = 3,
    private val backoffMs: Long = 400,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
    private val request: (String) -> String = { httpGet(it) },
) : LineTranslator {
    /**
     * Returns one entry per input line: the translation, an empty string when the service answered
     * but had nothing to say, or null when the line could not be translated (try again later).
     */
    override fun translate(lines: List<String>, isCancelled: () -> Boolean): List<String?> {
        if (lines.isEmpty()) return emptyList()
        val succeeded = AtomicInteger(0)
        val failedInARow = AtomicInteger(0)
        val pool = Executors.newFixedThreadPool(concurrency.coerceIn(1, lines.size))
        try {
            val tasks = lines.map { line ->
                Callable<String?> {
                    var result: String? = null
                    var attempt = 0
                    while (attempt < attempts && result == null && !isCancelled()) {
                        // Nothing has worked after many failures: offline or blocked, stop wasting time.
                        if (succeeded.get() == 0 && failedInARow.get() >= GIVE_UP_AFTER) break
                        if (attempt > 0) sleep(backoffMs * attempt)
                        result = try {
                            translateOne(line)
                        } catch (e: IOException) {
                            null
                        } catch (e: org.json.JSONException) {
                            null
                        }
                        if (result == null) failedInARow.incrementAndGet() else {
                            succeeded.incrementAndGet()
                            failedInARow.set(0)
                        }
                        attempt++
                    }
                    result
                }
            }
            return pool.invokeAll(tasks, totalTimeoutSeconds, TimeUnit.SECONDS).map { future ->
                if (future.isCancelled) null else runCatching { future.get() }.getOrNull()
            }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun translateOne(text: String): String = fillUntranslatedRuns(translateText(text, "auto"))

    private fun translateText(text: String, sourceLanguage: String): String {
        val query = URLEncoder.encode(text, "UTF-8")
        return parseResponse(request("$ENDPOINT?client=gtx&sl=$sourceLanguage&tl=$targetLanguage&dt=t&q=$query"))
    }

    /**
     * A line that mixes languages, such as "Can you be my 새색시", is often translated around the
     * foreign word and leaves it as it was. Every such word left in the result is translated on its
     * own, with its language stated, and put in its place.
     */
    private fun fillUntranslatedRuns(translated: String): String {
        val targetBase = targetLanguage.substringBefore('-').lowercase(Locale.ROOT)
        var result = translated
        val runs = LEFTOVERS.flatMap { (pattern, language, skipWhenTarget) ->
            if (targetBase == skipWhenTarget) emptyList()
            else pattern.findAll(translated).map { it.value to language }.toList()
        }.distinctBy { it.first }.take(MAX_RUNS)
        for ((run, language) in runs) {
            val replacement = translateText(run, language)
            if (replacement.isNotBlank() && replacement != run) result = result.replace(run, replacement)
        }
        return result
    }

    internal companion object {
        private const val ENDPOINT = "https://translate.googleapis.com/translate_a/single"
        private const val TIMEOUT_MS = 6_000
        private const val GIVE_UP_AFTER = 6
        private const val MAX_RUNS = 4

        /** Words that may stay behind in a translation: pattern, their language, and the target that makes them correct. */
        private val LEFTOVERS = listOf(
            Triple(Regex("[\\uAC00-\\uD7A3]+"), "ko", "ko"),
            Triple(Regex("[\\u3040-\\u30FF]+"), "ja", "ja"),
        )

        fun httpGet(url: String): String {
            val connection = URI(url).toURL().openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AirLyrics")
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IOException("HTTP ${connection.responseCode}")
                }
                return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }

        /**
         * Response shape: [[["translated", "original", ...], ...], null, "detected-language", ...].
         * An empty string means the service answered without a translation; a malformed answer throws.
         */
        fun parseResponse(body: String): String {
            val segments = JSONArray(body).optJSONArray(0) ?: return ""
            val translated = StringBuilder()
            for (index in 0 until segments.length()) {
                val segment = segments.optJSONArray(index) ?: continue
                if (!segment.isNull(0)) translated.append(segment.getString(0))
            }
            return translated.toString().trim()
        }
    }
}
