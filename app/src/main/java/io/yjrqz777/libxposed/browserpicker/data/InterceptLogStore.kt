package io.yjrqz777.libxposed.browserpicker.data

import android.content.Context

data class InterceptLogEntry(
    val timestampMs: Long,
    val callingPackage: String,
    val originalTargetPackage: String,
    val selectedBrowser: String,
    val url: String,
    val isCustomTab: Boolean,
    val sourceUserId: Int,
    val note: String
)

object InterceptLogStore {
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 20
    private const val FIELD_SEP = "\t"
    private const val LINE_SEP = "\n"

    fun append(context: Context, entry: InterceptLogEntry) {
        val current = list(context).toMutableList()
        current.add(0, entry)
        val trimmed = current.take(MAX_ENTRIES)
        val encoded = trimmed.joinToString(LINE_SEP) { item ->
            listOf(
                item.timestampMs.toString(),
                clean(item.callingPackage),
                clean(item.originalTargetPackage),
                clean(item.selectedBrowser),
                clean(item.url),
                if (item.isCustomTab) "1" else "0",
                item.sourceUserId.toString(),
                clean(item.note)
            ).joinToString(FIELD_SEP)
        }
        context.applicationContext
            .getSharedPreferences(PrefsKeys.LOCAL_LOG_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, encoded)
            .apply()
    }

    fun list(context: Context): List<InterceptLogEntry> {
        val raw = context.applicationContext
            .getSharedPreferences(PrefsKeys.LOCAL_LOG_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, "")
            .orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = line.split(FIELD_SEP)
                if (parts.size < 8) return@mapNotNull null
                val ts = parts[0].toLongOrNull() ?: return@mapNotNull null
                InterceptLogEntry(
                    timestampMs = ts,
                    callingPackage = parts[1],
                    originalTargetPackage = parts[2],
                    selectedBrowser = parts[3],
                    url = parts[4],
                    isCustomTab = parts[5] == "1",
                    sourceUserId = parts[6].toIntOrNull() ?: 0,
                    note = parts[7]
                )
            }
            .toList()
    }

    fun clear(context: Context) {
        context.applicationContext
            .getSharedPreferences(PrefsKeys.LOCAL_LOG_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ENTRIES)
            .apply()
    }

    private fun clean(text: String): String {
        return text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
    }
}
