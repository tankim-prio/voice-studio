package io.github.tankimprio.audioproduction.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Optional project cover and character photos (blueprint Parts 05–06), picked with the system Photo Picker,
 * so no storage permission is needed. A small copy is stored in the project folder; the original is untouched.
 */
class ImageStore(private val context: Context, private val files: StudioFiles) {

    /** Copies the picked image into [projectId]'s folder at most [MAX_SIZE] px wide. Returns the file name, or null. */
    suspend fun importImage(projectId: String, uri: Uri): String? = withContext(Dispatchers.IO) {
        val bitmap = decode(uri) ?: return@withContext null
        val name = "${UUID.randomUUID()}.jpg"
        val file = files.image(projectId, name)
        file.parentFile?.mkdirs()
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            name
        } catch (e: java.io.IOException) {
            file.delete()
            null
        } finally {
            bitmap.recycle()
        }
    }

    private fun decode(uri: Uri): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder also applies the photo's rotation.
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = minOf(1f, MAX_SIZE.toFloat() / maxOf(w, h))
                decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIZE) sample *= 2
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
    } catch (e: Exception) {
        null
    }

    companion object {
        const val MAX_SIZE = 512

        /** Loads a stored image for display (call off the main thread). */
        fun load(file: File): Bitmap? = if (file.isFile) BitmapFactory.decodeFile(file.path) else null
    }
}
