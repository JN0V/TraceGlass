package io.github.jn0v.traceglass.feature.tracing

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import java.io.File

object ImageFileHelper {
    private const val TAG = "ImageFileHelper"

    /** The longest side, in pixels, a picture is decoded at to check it reads. */
    private const val CHECK_SIZE = 512

    /**
     * Stores a copy of the picture at [sourceUri] in the app's files, and answers its address.
     * Answers `null`, and keeps the copy stored before, when the picture cannot be opened,
     * copied or renamed, or when its copy fails [isPicture] (a file that copies but is no
     * readable picture: a JPEG cut short, random bytes, an empty file). The tracing screen
     * passes [isDecodablePicture].
     */
    fun copyImageToInternal(
        context: Context,
        sourceUri: Uri,
        isPicture: (File) -> Boolean = { true }
    ): Uri? {
        return try {
            val stream = context.contentResolver.openInputStream(sourceUri)
            if (stream == null) {
                Log.w(TAG, "openInputStream returned null for $sourceUri")
                return null
            }
            stream.use { input ->
                val mimeType = context.contentResolver.getType(sourceUri)
                val extension = when {
                    mimeType?.contains("png") == true -> ".png"
                    mimeType?.contains("webp") == true -> ".webp"
                    else -> ".jpg"
                }
                // A name never used before, so every stored picture gets an address of its
                // own: the screen state changes and the image loader's path-keyed cache misses.
                var n = System.currentTimeMillis()
                while (File(context.filesDir, "reference_image_$n$extension").exists()) n++
                val file = File(context.filesDir, "reference_image_$n$extension")
                val tempFile = File(context.filesDir, "reference_image_tmp$extension")
                tempFile.outputStream().use { output -> input.copyTo(output) }
                // Checked before it replaces the earlier copy, which stays when it is no picture.
                if (!isPicture(tempFile)) {
                    Log.w(TAG, "$sourceUri copied but is no readable picture")
                    tempFile.delete()
                    return@use null
                }
                // Rename first (atomic on same filesystem), then clean up stale files
                if (!tempFile.renameTo(file)) {
                    tempFile.delete()
                    return@use null
                }
                context.filesDir.listFiles { f ->
                    f.name.startsWith("reference_image") && f != file
                }?.forEach { it.delete() }
                Uri.fromFile(file)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to copy image to internal storage", e)
            null
        }
    }

    /**
     * Whether [file] decodes whole as a picture. An incomplete picture (a JPEG cut short)
     * fails: with no partial-image listener, [ImageDecoder] throws on it. It is decoded small,
     * so a large photo costs little memory.
     */
    fun isDecodablePicture(file: File): Boolean = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            var sample = 1
            while (longest / (sample * 2) >= CHECK_SIZE) sample *= 2
            decoder.setTargetSampleSize(sample)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }.recycle()
        true
    } catch (e: Exception) {
        Log.w(TAG, "Not a readable picture: ${file.name}", e)
        false
    }
}
