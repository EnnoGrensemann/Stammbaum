package com.stammbaum.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayInputStream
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

    fun loadOrientedBitmapFromUri(uri: Uri, maxDim: Int = 2048): Bitmap? {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return null
            decodeOrientedBitmap(bytes, maxDim)
        }.getOrNull()
    }

    fun saveBitmapAsPortrait(bitmap: Bitmap, targetFileName: String? = null): String? {
        return runCatching {
            val fileName = targetFileName ?: "${UUID.randomUUID()}.jpg"
            val outFile = File(portraitsDir, fileName)
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            fileName
        }.getOrNull()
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
            val bitmap = decodeOrientedBitmap(bytes, maxDim = 640) ?: return null
            val fileName = targetFileName ?: "${UUID.randomUUID()}.jpg"
            val outFile = File(portraitsDir, fileName)
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bitmap.recycle()
            fileName
        }.getOrNull()
    }

    private fun decodeOrientedBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)

        var sampleSize = 1
        while (options.outWidth / sampleSize > maxDim * 2 ||
            options.outHeight / sampleSize > maxDim * 2
        ) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
            ?: return null

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }

        val maxCurrent = maxOf(rawBitmap.width, rawBitmap.height).toFloat()
        if (maxCurrent > maxDim) {
            val scale = maxDim.toFloat() / maxCurrent
            matrix.postScale(scale, scale)
        }

        val transformed = Bitmap.createBitmap(
            rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true
        )
        if (transformed != rawBitmap) {
            rawBitmap.recycle()
        }
        return transformed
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
