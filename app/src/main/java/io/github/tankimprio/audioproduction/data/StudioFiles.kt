package io.github.tankimprio.audioproduction.data

import android.content.Context
import android.os.StatFs
import java.io.File

/**
 * Where audio and pictures live (blueprint Part 17, "logical folder layout"), inside the app's private
 * storage so no storage permission is needed and nothing is visible to other apps:
 *
 *     files/studio/projects/<projectId>/images/…
 *     files/studio/projects/<projectId>/scenes/<sceneId>/takes/<takeId>.wav   (originals, never modified)
 *     files/studio/projects/<projectId>/scenes/<sceneId>/render/scene-<time>.wav (confirmed scene)
 *     files/studio/projects/<projectId>/scenes/<sceneId>/roomtone/room-tone.wav  (the room with nobody speaking)
 *     files/studio/projects/<projectId>/scenes/<sceneId>/clean/<takeId>_<key>.wav (takes with room noise removed;
 *                                                                               a cache, made again when needed)
 *     cache/studio/…                                                           (temporary, safe to clear)
 */
class StudioFiles(context: Context) {
    private val root = File(context.applicationContext.filesDir, "studio/projects")
    val cacheDir: File = File(context.applicationContext.cacheDir, "studio")

    fun projectDir(projectId: String) = File(root, projectId)

    fun imagesDir(projectId: String) = File(projectDir(projectId), "images")

    fun image(projectId: String, fileName: String) = File(imagesDir(projectId), fileName)

    fun sceneDir(projectId: String, sceneId: String) = File(projectDir(projectId), "scenes/$sceneId")

    fun takesDir(projectId: String, sceneId: String) = File(sceneDir(projectId, sceneId), "takes")

    fun take(projectId: String, sceneId: String, fileName: String) = File(takesDir(projectId, sceneId), fileName)

    fun renderDir(projectId: String, sceneId: String) = File(sceneDir(projectId, sceneId), "render")

    fun render(projectId: String, sceneId: String, fileName: String) = File(renderDir(projectId, sceneId), fileName)

    fun roomToneDir(projectId: String, sceneId: String) = File(sceneDir(projectId, sceneId), "roomtone")

    fun cleanDir(projectId: String, sceneId: String) = File(sceneDir(projectId, sceneId), "clean")

    fun allProjectDirs(): List<File> = root.listFiles()?.filter { it.isDirectory }.orEmpty()

    fun tempFile(name: String): File = File(cacheDir, name).also { it.parentFile?.mkdirs() }

    /** Free space where recordings are stored, in bytes. */
    fun freeBytes(): Long = try {
        root.mkdirs()
        StatFs(root.path).availableBytes
    } catch (e: IllegalArgumentException) {
        Long.MAX_VALUE
    }

    companion object {
        /** Recording does not start below this much free space, and stops safely near it. */
        const val MIN_FREE_TO_START = 50L * 1024 * 1024
        const val MIN_FREE_WHILE_RECORDING = 20L * 1024 * 1024

        /** Suffix of a take that is still being recorded (or was interrupted by a crash). */
        const val PARTIAL_SUFFIX = ".part"
        const val META_SUFFIX = ".meta"
    }
}
