package com.stammbaum.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ImageStorageManager(private val context: Context) {
    val portraitsDir: File
        get() = File(context.filesDir, "portraits").apply { mkdirs() }

    fun getPortraitFile(fileName: String?): File? {
        if (fileName.isNullOrBlank()) return null
        val file = File(portraitsDir, fileName)
        return if (file.exists()) file else null
    }

    fun saveImageFromUri(uri: Uri): String? {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return null
            saveCompressedImageBytes(bytes)
        }.getOrNull()
    }

    fun saveCompressedImageBytes(bytes: ByteArray, targetFileName: String? = null): String? {
        return runCatching {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)

            val maxDim = 640
            var sampleSize = 1
            while (options.outWidth / sampleSize > maxDim * 2 ||
                options.outHeight / sampleSize > maxDim * 2
            ) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
                ?: return null

            val scale = minOf(
                1f,
                maxDim.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat()
            )
            val finalBitmap = if (scale < 1f) {
                val matrix = Matrix().apply { postScale(scale, scale) }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                    .also { if (it != bitmap) bitmap.recycle() }
            } else {
                bitmap
            }

            val fileName = targetFileName ?: "${UUID.randomUUID()}.jpg"
            val outFile = File(portraitsDir, fileName)
            FileOutputStream(outFile).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            finalBitmap.recycle()
            fileName
        }.getOrNull()
    }

    fun saveRawImageBytes(bytes: ByteArray, fileName: String): String {
        val safeName = File(fileName).name
        val outFile = File(portraitsDir, safeName)
        outFile.writeBytes(bytes)
        return safeName
    }

    fun deletePortrait(fileName: String?) {
        if (fileName.isNullOrBlank()) return
        val file = File(portraitsDir, fileName)
        if (file.exists()) {
            file.delete()
        }
    }

    fun clearAllPortraits() {
        portraitsDir.listFiles()?.forEach { it.delete() }
    }
}
