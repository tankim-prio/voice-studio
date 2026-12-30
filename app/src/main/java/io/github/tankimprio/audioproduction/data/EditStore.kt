package io.github.tankimprio.audioproduction.data

import android.content.Context
import io.github.tankimprio.audioproduction.domain.edit.EditCodec
import io.github.tankimprio.audioproduction.domain.edit.EditOps
import io.github.tankimprio.audioproduction.domain.edit.EditProject
import io.github.tankimprio.audioproduction.domain.edit.EditTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** One row of the Edit Studio's recent edits. */
data class EditSummary(val id: String, val name: String, val updatedAt: Long, val durationFrames: Long, val tracks: Int)

/**
 * Edit Studio storage, in the app's private folder (no storage permission):
 *
 *     files/studio/edits/<editId>/edit.json          the edit (plain JSON, saved atomically)
 *     files/studio/edits/<editId>/sources/<id>.wav    imported / recorded audio (never modified)
 *     cache/studio/edits/<editId>/clips/<key>.wav     rendered clips (speed, pitch, effects); rebuilt when missing
 */
class EditStore(context: Context) {
    private val root = File(context.applicationContext.filesDir, "studio/edits")
    private val cacheRoot = File(context.applicationContext.cacheDir, "studio/edits")
    private val _list = MutableStateFlow<List<EditSummary>?>(null)

    /** Recent edits, newest first; null until first loaded. */
    val list: StateFlow<List<EditSummary>?> = _list.asStateFlow()

    fun editDir(id: String) = File(root, id)
    fun sourcesDir(id: String) = File(editDir(id), "sources")
    fun sourceFile(editId: String, fileName: String) = File(sourcesDir(editId), fileName)
    fun clipCacheDir(id: String) = File(cacheRoot, "$id/clips")
    fun clipCache(editId: String, key: String) = File(clipCacheDir(editId), "$key.wav")
    fun tempDir(id: String) = File(cacheRoot, "$id/tmp").also { it.mkdirs() }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val items = root.listFiles()?.filter { it.isDirectory }.orEmpty().mapNotNull { dir ->
            val p = runCatching { EditCodec.decode(File(dir, FILE).readText()) }.getOrNull() ?: return@mapNotNull null
            EditSummary(p.id, p.name, p.updatedAt, p.duration, p.tracks.size)
        }.sortedByDescending { it.updatedAt }
        _list.value = items
    }

    suspend fun create(name: String): EditProject = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val p = EditProject(EditOps.newId(), name, now, now, tracks = listOf(EditTrack(EditOps.newId(), "", 0)))
        sourcesDir(p.id).mkdirs()
        writeProject(p)
        refresh()
        p
    }

    suspend fun load(id: String): EditProject? = withContext(Dispatchers.IO) {
        runCatching { EditCodec.decode(File(editDir(id), FILE).readText()) }.getOrNull()
    }

    /** Saves [project]; the file is replaced only when the new one is completely written. */
    suspend fun save(project: EditProject) = withContext(Dispatchers.IO) {
        writeProject(project)
        val summary = EditSummary(project.id, project.name, project.updatedAt, project.duration, project.tracks.size)
        _list.value = _list.value?.let { list -> (listOf(summary) + list.filter { it.id != project.id }).sortedByDescending { it.updatedAt } }
    }

    private fun writeProject(p: EditProject) {
        val dir = editDir(p.id).also { it.mkdirs() }
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeText(EditCodec.encode(p))
        if (!tmp.renameTo(File(dir, FILE))) {
            File(dir, FILE).delete()
            tmp.renameTo(File(dir, FILE))
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        editDir(id).deleteRecursively()
        File(cacheRoot, id).deleteRecursively()
        _list.value = _list.value?.filter { it.id != id }
    }

    suspend fun rename(id: String, name: String) {
        val p = load(id) ?: return
        save(p.copy(name = name, updatedAt = System.currentTimeMillis()))
    }

    /** A full copy with its own sources, so the two edits never affect each other. */
    suspend fun duplicate(id: String, name: String): EditProject? = withContext(Dispatchers.IO) {
        val p = load(id) ?: return@withContext null
        val now = System.currentTimeMillis()
        val copy = p.copy(id = EditOps.newId(), name = name, createdAt = now, updatedAt = now)
        sourcesDir(p.id).copyRecursively(sourcesDir(copy.id), overwrite = true)
        writeProject(copy)
        refresh()
        copy
    }

    /** Removes source files no clip uses and rendered clips that are no longer needed. */
    suspend fun cleanUp(project: EditProject, keepRenderKeys: Set<String>) = withContext(Dispatchers.IO) {
        val used = project.sources.map { it.fileName }.toSet()
        sourcesDir(project.id).listFiles()?.forEach { if (it.name !in used) it.delete() }
        clipCacheDir(project.id).listFiles()?.forEach { if (it.nameWithoutExtension !in keepRenderKeys) it.delete() }
        File(cacheRoot, "${project.id}/tmp").deleteRecursively()
    }

    private val pending = java.util.concurrent.ConcurrentHashMap<String, List<android.net.Uri>>()

    /** Files picked on the Edit Studio home for a new edit; the editor imports them once it has opened. */
    fun setPendingImport(id: String, uris: List<android.net.Uri>) { pending[id] = uris }
    fun takePendingImport(id: String): List<android.net.Uri>? = pending.remove(id)

    fun freeBytes(): Long = runCatching { root.mkdirs(); android.os.StatFs(root.path).availableBytes }.getOrDefault(Long.MAX_VALUE)

    companion object {
        const val FILE = "edit.json"
    }
}
