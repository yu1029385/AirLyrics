package com.andsi.airlyrics.core.text

import android.content.Context
import java.io.File
import java.io.InputStream

/**
 * Simplified Chinese to Traditional Chinese (Taiwan standard) for short lyric lines.
 *
 * Reproduces OpenCC's `s2tw` chain with the bundled dictionaries and a longest-match lookup:
 *
 *  1. `STPhrases`, then `STCharacters`: phrases settle ambiguous characters, for example
 *     后来 -> 後來 and 皇后 -> 皇后, and the first listed variant is used for the rest.
 *  2. `TWVariants`: Taiwan standard forms, for example 裏 -> 裡 and 着 -> 著.
 *
 * [ChineseText] covers the opposite direction.
 */
object ChineseToTraditional {
    private const val ASSET_DIR = "opencc"

    private class Tables(
        val phrases: Map<String, String> = emptyMap(),
        val chars: Map<Char, String> = emptyMap(),
        val variants: Map<Char, String> = emptyMap(),
    ) {
        val maxPhrase: Int = phrases.keys.maxOfOrNull { it.length } ?: 0
    }

    @Volatile
    private var tables = Tables()

    @Volatile
    private var loaded = false

    /** Reads the dictionaries once. Loading takes a moment, so call it from a background thread. */
    fun ensureLoaded(context: Context) {
        if (loaded) return
        load { name -> context.assets.open("$ASSET_DIR/$name") }
    }

    internal fun loadFromDirectory(directory: File) {
        load { name -> File(directory, name).inputStream() }
    }

    internal fun resetForTest() {
        synchronized(this) {
            loaded = false
            tables = Tables()
        }
    }

    private fun load(open: (String) -> InputStream) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val phrases = runCatching { readPairs(open("STPhrases.txt")) }.getOrDefault(emptyList()).toMap()
            val chars = runCatching { readPairs(open("STCharacters.txt")) }.getOrDefault(emptyList())
                .filter { it.first.length == 1 }
                .associate { it.first[0] to it.second }
            val variants = runCatching { readPairs(open("TWVariants.txt")) }.getOrDefault(emptyList())
                .filter { it.first.length == 1 }
                .associate { it.first[0] to it.second }
            tables = Tables(phrases, chars, variants)
            loaded = phrases.isNotEmpty() && chars.isNotEmpty()
        }
    }

    fun isLoaded(): Boolean = loaded

    /** Returns [text] unchanged until the dictionaries are loaded. */
    fun toTraditional(text: String): String {
        val current = tables
        if (text.isEmpty() || !loaded) return text
        val converted = convertStage(text, current)
        if (current.variants.isEmpty()) return converted
        val out = StringBuilder(converted.length)
        for (character in converted) out.append(current.variants[character] ?: character.toString())
        return out.toString()
    }

    private fun convertStage(text: String, tables: Tables): String {
        val out = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            var matched = false
            var length = minOf(tables.maxPhrase, text.length - index)
            while (length >= 2) {
                val replacement = tables.phrases[text.substring(index, index + length)]
                if (replacement != null) {
                    out.append(replacement)
                    index += length
                    matched = true
                    break
                }
                length--
            }
            if (matched) continue
            val character = text[index]
            out.append(tables.chars[character] ?: character.toString())
            index++
        }
        return out.toString()
    }

    /** Lines are `key<TAB>value [value...]`; the first value is the preferred conversion. */
    private fun readPairs(input: InputStream): List<Pair<String, String>> =
        input.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith("#") }
                .mapNotNull { line ->
                    val columns = line.split('\t')
                    val value = columns.getOrNull(1)?.trim()?.substringBefore(' ').orEmpty()
                    if (columns[0].isEmpty() || value.isEmpty()) null else columns[0] to value
                }
                .toList()
        }
}
