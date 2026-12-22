package com.andsi.airlyrics.lyrics.translation

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Remembers machine translations so a song is only sent to the translator once. */
internal class AutoTranslationCache(context: Context) {
    private val directory = File(context.applicationContext.filesDir, DIRECTORY)

    /** [scope] names the set of lines that were translated, so full and gap-only results never mix. */
    fun read(lineLrc: String, targetLanguage: String, scope: String, expectedSize: Int): List<String?>? {
        val file = fileFor(lineLrc, targetLanguage, scope)
        if (!file.isFile) return null
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val items = root.getJSONArray("t")
            if (root.getInt("v") != VERSION || items.length() != expectedSize) return null
            List(items.length()) { index -> if (items.isNull(index)) null else items.getString(index) }
        }.getOrNull()
    }

    fun write(lineLrc: String, targetLanguage: String, scope: String, translations: List<String?>) {
        runCatching {
            directory.mkdirs()
            val items = JSONArray()
            translations.forEach { items.put(it ?: JSONObject.NULL) }
            val json = JSONObject().put("v", VERSION).put("lang", targetLanguage).put("t", items)
            val target = fileFor(lineLrc, targetLanguage, scope)
            val temp = File(directory, target.name + ".tmp")
            temp.writeText(json.toString(), Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
        }
    }

    private fun fileFor(lineLrc: String, targetLanguage: String, scope: String): File {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("$targetLanguage\u0000$scope\u0000$lineLrc".toByteArray(Charsets.UTF_8))
        return File(directory, digest.joinToString("") { "%02x".format(it) } + ".json")
    }

    private companion object {
        const val DIRECTORY = "auto_translation"
        // Raised when a fix makes earlier saved translations outdated; they are then fetched again.
        const val VERSION = 2
    }
}
