package io.github.tankimprio.audioproduction.data

import android.content.Context
import android.net.Uri
import io.github.tankimprio.audioproduction.BuildConfig
import io.github.tankimprio.audioproduction.data.db.StudioDatabase
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup and restore of everything the user made (Project Studio and Edit Studio) as one ZIP file that the user
 * saves wherever they like (phone, SD card, Google Drive through the system file picker). Nothing is uploaded by
 * the app itself: it has no internet access.
 *
 * Backup file layout:
 *
 *     voicenest-backup.json      what this is (format, app, database version, date)
 *     database/voice_studio.db    the project database
 *     studio/…                    every recording, picture and edit (files/studio), without rebuildable caches
 *
 * Restore never overwrites anything while the app is using it: the backup is checked and unpacked into a
 * staging folder first, then swapped in at the next start, before the database opens ([applyPendingRestore]).
 * A broken or foreign file is rejected and the current projects stay untouched.
 */
class BackupManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val database: () -> StudioDatabase,
) {
    sealed interface Status {
        data class Working(val fraction: Float) : Status
        data object BackupDone : Status
        /** The backup is unpacked; it replaces the current projects when the app starts again. */
        data object RestoreReady : Status
        data object Failed : Status
        data object NotABackup : Status
        data object TooNew : Status
        data object NoSpace : Status
    }

    private val _status = MutableStateFlow<Status?>(null)
    val status: StateFlow<Status?> = _status.asStateFlow()
    val busy: Boolean get() = _status.value is Status.Working
    private var job: Job? = null

    fun clear() {
        if (!busy) _status.value = null
    }

    fun cancel() {
        job?.cancel()
    }

    // ---------------------------------------------------------------- backup

    fun backup(target: Uri) {
        if (busy) return
        _status.value = Status.Working(0f)
        job = scope.launch {
            try {
                _status.value = withContext(Dispatchers.IO) {
                    try {
                        val out = context.contentResolver.openOutputStream(target, "wt") ?: return@withContext Status.Failed
                        out.use { writeBackup(it) }
                        Status.BackupDone
                    } catch (e: IOException) {
                        Status.Failed
                    } catch (e: SecurityException) {
                        Status.Failed
                    }
                }
            } catch (e: CancellationException) {
                // Cancelled: an unfinished backup file is useless, so it is removed.
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
                }
                _status.value = null
                throw e
            }
        }
    }

    private suspend fun writeBackup(out: OutputStream) {
        // Everything the database still holds in its write-ahead log goes into the main file first.
        database().openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        val dbFile = context.getDatabasePath(DB_NAME)
        val files = studioRoot().walkTopDown().filter { it.isFile && !isCache(it) }.toList()
        val total = (files.sumOf { it.length() } + dbFile.length()).coerceAtLeast(1)
        var done = 0L
        val buffer = ByteArray(BUFFER)

        ZipOutputStream(out.buffered(BUFFER)).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest().toString(2).toByteArray())
            zip.closeEntry()

            suspend fun add(file: File, name: String) {
                zip.putNextEntry(ZipEntry(name).apply { time = file.lastModified() })
                file.inputStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        zip.write(buffer, 0, n)
                        done += n
                        _status.value = Status.Working((done.toFloat() / total).coerceIn(0f, 0.99f))
                    }
                }
                zip.closeEntry()
            }

            if (dbFile.isFile) add(dbFile, "$DB_DIR/$DB_NAME")
            files.forEach { add(it, "$STUDIO_DIR/" + it.relativeTo(studioRoot()).invariantSeparatorsPath) }
        }
    }

    private fun manifest() = JSONObject()
        .put("format", FORMAT)
        .put("app", BuildConfig.APPLICATION_ID)
        .put("appVersion", BuildConfig.VERSION_NAME)
        .put("databaseVersion", DB_VERSION)
        .put("created", System.currentTimeMillis())

    // ---------------------------------------------------------------- restore

    fun restore(source: Uri) {
        if (busy) return
        _status.value = Status.Working(0f)
        job = scope.launch {
          try {
            _status.value = withContext(Dispatchers.IO) {
                val staging = stagingDir().apply { deleteRecursively() }
                try {
                    val size = runCatching {
                        context.contentResolver.openAssetFileDescriptor(source, "r")?.use { it.length }
                    }.getOrNull()?.takeIf { it > 0 } ?: -1L
                    val input = context.contentResolver.openInputStream(source) ?: return@withContext Status.Failed
                    val outcome = input.use { unpack(it, staging, size) }
                    if (outcome != Status.RestoreReady) {
                        staging.deleteRecursively()
                        return@withContext outcome
                    }
                    // Ready: the swap happens at the next start, before anything opens the database.
                    val pending = pendingDir(context)
                    pending.deleteRecursively()
                    if (!staging.renameTo(pending)) {
                        staging.deleteRecursively()
                        return@withContext Status.Failed
                    }
                    Status.RestoreReady
                } catch (e: IOException) {
                    staging.deleteRecursively()
                    if (StudioFiles(context).freeBytes() < MIN_FREE) Status.NoSpace else Status.NotABackup
                } catch (e: SecurityException) {
                    staging.deleteRecursively()
                    Status.Failed
                }
            }
          } catch (e: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { stagingDir().deleteRecursively() }
            _status.value = null
            throw e
          }
        }
    }

    /** Unpacks a backup into [staging], checking every entry. Returns [Status.RestoreReady] when it is complete. */
    private suspend fun unpack(input: InputStream, staging: File, size: Long): Status {
        var sawManifest = false
        var sawDatabase = false
        var read = 0L
        val buffer = ByteArray(BUFFER)
        val root = staging.canonicalFile
        val files = StudioFiles(context)
        ZipInputStream(input.buffered(BUFFER)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (entry.isDirectory) continue
                if (name == MANIFEST) {
                    val json = runCatching { JSONObject(zip.readBytes().decodeToString()) }.getOrNull() ?: return Status.NotABackup
                    if (json.optInt("format") != FORMAT || json.optString("app") != BuildConfig.APPLICATION_ID) return Status.NotABackup
                    if (json.optInt("databaseVersion") > DB_VERSION) return Status.TooNew
                    sawManifest = true
                    continue
                }
                // Only our own two folders are accepted, and nothing may point outside the staging folder.
                val allowed = name == "$DB_DIR/$DB_NAME" || name.startsWith("$STUDIO_DIR/")
                if (!allowed) return Status.NotABackup
                val target = File(root, name).canonicalFile
                if (!target.path.startsWith(root.path + File.separator)) return Status.NotABackup
                // Never fill the phone: stop while there is still room (a broken or huge file is rejected).
                if (files.freeBytes() < MIN_FREE) throw IOException("no space")
                target.parentFile?.mkdirs()
                target.outputStream().buffered(BUFFER).use { out ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = zip.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        read += n
                        if (size > 0) _status.value = Status.Working((read.toFloat() / size).coerceIn(0f, 0.99f))
                    }
                }
                if (name == "$DB_DIR/$DB_NAME") sawDatabase = true
            }
        }
        return if (sawManifest && sawDatabase) Status.RestoreReady else Status.NotABackup
    }

    private fun studioRoot() = File(context.filesDir, "studio")

    private fun stagingDir() = File(context.filesDir, "restore-staging")

    /** Cleaned copies of takes are a cache, made again when needed: they stay out of the backup. */
    private fun isCache(file: File) = file.parentFile?.name == "clean" || file.name.endsWith(".tmp")

    companion object {
        private const val FORMAT = 1
        private const val MANIFEST = "voicenest-backup.json"
        private const val DB_DIR = "database"
        private const val STUDIO_DIR = "studio"
        private const val DB_NAME = "voice_studio.db"
        private const val BUFFER = 64 * 1024
        private const val MIN_FREE = 50L * 1024 * 1024

        /** Must match [StudioDatabase]'s version. */
        const val DB_VERSION = 2

        /** The backup file's suggested name, e.g. VoiceNest-backup-2026-12-30.zip. */
        fun fileName(): String =
            "VoiceNest-backup-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".zip"

        private fun pendingDir(context: Context) = File(context.filesDir, "restore-pending")

        /**
         * Called once at start-up, before the database opens: swaps in a backup that [restore] prepared.
         * The old projects are moved aside first and only removed once the new ones are in place.
         */
        fun applyPendingRestore(context: Context) {
            val pending = pendingDir(context)
            if (!pending.isDirectory) return
            val newDb = File(pending, "$DB_DIR/$DB_NAME")
            if (!newDb.isFile) {
                pending.deleteRecursively()
                return
            }
            val dbFile = context.getDatabasePath(DB_NAME)
            val studio = File(context.filesDir, "studio")
            val old = File(context.filesDir, "restore-old").apply { deleteRecursively(); mkdirs() }
            val moved = (!studio.exists() || studio.renameTo(File(old, "studio"))) &&
                (!dbFile.exists() || dbFile.renameTo(File(old, DB_NAME)))
            if (!moved) {
                // Put back whatever moved and keep the current projects.
                File(old, "studio").takeIf { it.exists() }?.renameTo(studio)
                File(old, DB_NAME).takeIf { it.exists() }?.renameTo(dbFile)
                pending.deleteRecursively()
                return
            }
            listOf("-wal", "-shm", "-journal").forEach { File(dbFile.path + it).delete() }
            dbFile.parentFile?.mkdirs()
            val ok = newDb.renameTo(dbFile) &&
                (File(pending, STUDIO_DIR).let { !it.exists() || it.renameTo(studio) })
            if (ok) {
                old.deleteRecursively()
            } else {
                // Something failed half way: return to the projects as they were.
                dbFile.delete()
                studio.deleteRecursively()
                File(old, "studio").takeIf { it.exists() }?.renameTo(studio)
                File(old, DB_NAME).takeIf { it.exists() }?.renameTo(dbFile)
            }
            pending.deleteRecursively()
        }
    }
}
