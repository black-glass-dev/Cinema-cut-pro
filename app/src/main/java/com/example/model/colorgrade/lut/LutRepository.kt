package com.example.model.colorgrade.lut

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

data class LutEntry(
    val id: String,
    val name: String,
    val path: String, // Internal storage path
    val size: Int,
    val category: String = "Imported",
    val is1D: Boolean = false
)

object LutRepository {
    private val luts = mutableMapOf<String, LutEntry>()
    private val lutDataCache = mutableMapOf<String, LutData>()
    private var isInitialized = false

    suspend fun getLuts(): List<LutEntry> = withContext(Dispatchers.IO) {
        luts.values.toList()
    }
    
    fun getCachedData(id: String): LutData? {
        return lutDataCache[id]
    }

    /**
     * Re-registers LUT files that were persisted to internal storage by earlier sessions. The
     * in-memory registry is otherwise empty after an app restart, which made previously imported
     * LUTs disappear from the picker even though their files still exist.
     */
    suspend fun initialize(context: Context): Unit = withContext(Dispatchers.IO) {
        if (isInitialized) return@withContext
        val directory = File(context.filesDir, "luts")
        val files = directory.listFiles { file -> file.isFile && file.name.endsWith(".cube") }
        files?.forEach { file ->
            val id = file.name.removePrefix("lut_").removeSuffix(".cube")
            if (id.isNotEmpty()) {
                // Re-read the persisted .cube metadata instead of exposing the storage UUID or
                // a placeholder 0³ size after process restart.
                val data = runCatching { file.bufferedReader().use(CubeLutParser::parse) }.getOrNull()?.getOrNull()
                val existing = luts[id]
                luts[id] = LutEntry(
                    id = id,
                    name = data?.title?.takeIf(String::isNotBlank) ?: existing?.name
                        ?: file.nameWithoutExtension.removePrefix("lut_"),
                    path = file.absolutePath,
                    size = data?.size ?: existing?.size ?: 0,
                    category = existing?.category ?: "Imported",
                    is1D = data?.is1D ?: existing?.is1D ?: false
                )
                // Warm persisted LUT payloads after process restart so the render-thread cache
                // lookup succeeds immediately when a previously selected LUT is restored.
                if (data != null) lutDataCache[id] = data
            }
        }
        isInitialized = true
    }

    /**
     * Clears the in-memory registry and cache. Tests call this to simulate an app restart;
     * Robolectric reuses one classloader per configuration, so static state would otherwise
     * leak across test methods.
     */
    internal fun resetForTests() {
        luts.clear()
        lutDataCache.clear()
        isInitialized = false
    }

    /**
     * Deletes a LUT's registry entry, cached data, and persisted file. Returns false when the
     * id is unknown; callers refresh their lists afterwards.
     */
    suspend fun deleteLut(id: String): Boolean = withContext(Dispatchers.IO) {
        val entry = luts.remove(id) ?: return@withContext false
        lutDataCache.remove(id)
        val file = File(entry.path)
        if (!file.exists()) {
            true
        } else {
            file.delete()
        }
    }

    suspend fun importLut(context: Context, uri: Uri): Result<LutEntry> = withContext(Dispatchers.IO) {
        try {
            val parseResult = CubeLutParser.parseFromUri(context, uri)
            val lutData = parseResult.getOrThrow()

            val id = java.util.UUID.randomUUID().toString()
            val fileName = "lut_$id.cube"
            val file = File(context.filesDir, "luts")
            if (!file.exists()) file.mkdirs()
            
            val destFile = File(file, fileName)
            
            // Just copy the original file content to internal storage
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            
            val entry = LutEntry(
                id = id,
                name = lutData.title.ifEmpty { "Custom LUT" },
                path = destFile.absolutePath,
                size = lutData.size,
                category = "Imported",
                is1D = lutData.is1D
            )
            
            luts[id] = entry
            lutDataCache[id] = lutData
            Result.success(entry)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    
    suspend fun ensureLoaded(context: Context, id: String): LutData? {
        initialize(context)
        return loadLutData(id)
    }

    suspend fun loadLutData(id: String): LutData? = withContext(Dispatchers.IO) {
        lutDataCache[id]?.let { return@withContext it }
        val entry = luts[id] ?: return@withContext null
        val file = File(entry.path)
        if (!file.exists()) return@withContext null
        val reader = file.bufferedReader()
        val data = CubeLutParser.parse(reader).getOrNull()
        if (data != null) {
            lutDataCache[id] = data
        }
        data
    }
}
