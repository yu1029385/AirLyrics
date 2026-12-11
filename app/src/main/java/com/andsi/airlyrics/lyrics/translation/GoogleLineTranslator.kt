package com.andsi.airlyrics.lyrics.translation

import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Translates lyric lines with Google's public web translation endpoint (no API key).
 *
 * The endpoint is unofficial and can throttle heavy use, so lines are sent a few at a time, the
 * run stops early after repeated failures, and callers cache whatever succeeds.
 */
internal class GoogleLineTranslator(
    private val targetLanguage: String,
    private val concurrency: Int = 4,
    private val totalTimeoutSeconds: Long = 25,
) {
    /** Returns one entry per input line; null where the line could not be translated. */
    fun translate(lines: List<String>, isCancelled: () -> Boolean): List<String?> {
        if (lines.isEmpty()) return emptyList()
        val failures = AtomicInteger(0)
        val pool = Executors.newFixedThreadPool(concurrency.coerceIn(1, lines.size))
        try {
            val tasks = lines.map { line ->
                Callable<String?> {
                    if (isCancelled() || failures.get() >= MAX_FAILURES) return@Callable null
                    try {
                        translateOne(line)
                    } catch (e: IOException) {
                        failures.incrementAndGet()
                        null
                    } catch (e: org.json.JSONException) {
                        failures.incrementAndGet()
                        null
                    }
                }
            }
            return pool.invokeAll(tasks, totalTimeoutSeconds, TimeUnit.SECONDS).map { future ->
                if (future.isCancelled) null else runCatching { future.get() }.getOrNull()
            }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun translateOne(text: String): String? {
        val query = URLEncoder.encode(text, "UTF-8")
        val url = URI("$ENDPOINT?client=gtx&sl=auto&tl=$targetLanguage&dt=t&q=$query").toURL()
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AirLyrics")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseResponse(body)
        } finally {
            connection.disconnect()
        }
    }

    internal companion object {
        private const val ENDPOINT = "https://translate.googleapis.com/translate_a/single"
        private const val TIMEOUT_MS = 6_000
        private const val MAX_FAILURES = 3

        /** Response shape: [[["translated", "original", ...], ...], null, "detected-language", ...]. */
        fun parseResponse(body: String): String? {
            val segments = JSONArray(body).optJSONArray(0) ?: return null
            val translated = StringBuilder()
            for (index in 0 until segments.length()) {
                val segment = segments.optJSONArray(index) ?: continue
                if (!segment.isNull(0)) translated.append(segment.getString(0))
            }
            return translated.toString().trim().takeIf { it.isNotEmpty() }
        }
    }
}
