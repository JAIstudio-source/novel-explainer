package jai.novel.explainer.data.crawler

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class CustomSourceEntry(
    val id: String,
    val name: String,
    val baseUrl: String,
    val addedAt: Long = System.currentTimeMillis()
)

/**
 * Persists user-added crawler sources to `filesDir/custom_sources.json`.
 */
class CustomSourceStore(context: Context) {
    private val file = File(context.filesDir, "custom_sources.json")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<CustomSourceEntry>> = _entries.asStateFlow()

    private fun load(): List<CustomSourceEntry> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<CustomSourceEntry>>(file.readText())
        }.getOrDefault(emptyList())
    }

    private fun save(list: List<CustomSourceEntry>) {
        _entries.value = list
        runCatching {
            file.writeText(json.encodeToString(list))
        }
    }

    fun addOrUpdate(entry: CustomSourceEntry) {
        val current = _entries.value.filterNot { it.id == entry.id || it.baseUrl.equals(entry.baseUrl, ignoreCase = true) }
        save(current + entry)
    }

    fun remove(id: String) {
        save(_entries.value.filterNot { it.id == id })
    }
}
