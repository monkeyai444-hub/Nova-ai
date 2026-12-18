package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.example.data.model.PendingAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

object MediaUtils {
    private const val MAX_IMAGE_DIM = 1600
    private const val MAX_PDF_BYTES = 12 * 1024 * 1024 // 12 MB, safely under 20 MB inline limit
    private const val MAX_TEXT_CHARS = 80_000

    suspend fun loadAttachmentFromUri(context: Context, uri: Uri): PendingAttachment? =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            var displayName = "attachment"
            var sizeBytes = 0L

            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                        if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }

            val id = UUID.randomUUID().toString()
            when {
                mimeType.startsWith("image/") -> {
                    val bitmap = decodeScaledBitmap(context, uri, MAX_IMAGE_DIM) ?: return@withContext null
                    PendingAttachment(
                        id = id,
                        name = displayName,
                        mimeType = mimeType,
                        sizeBytes = sizeBytes,
                        bitmap = bitmap
                    )
                }
                mimeType == "application/pdf" -> {
                    val bytes = resolver.openInputStream(uri)?.use { stream ->
                        val buffer = stream.readBytes()
                        if (buffer.size > MAX_PDF_BYTES) null else buffer
                    } ?: return@withContext null
                    PendingAttachment(
                        id = id,
                        name = displayName,
                        mimeType = mimeType,
                        sizeBytes = bytes.size.toLong(),
                        rawBytes = bytes
                    )
                }
                else -> {
                    val text = resolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                        val content = reader.readText()
                        if (content.length > MAX_TEXT_CHARS) {
                            content.take(MAX_TEXT_CHARS) + "\n...[truncated]"
                        } else {
                            content
                        }
                    } ?: return@withContext null
                    PendingAttachment(
                        id = id,
                        name = displayName,
                        mimeType = mimeType,
                        sizeBytes = sizeBytes,
                        textContent = text
                    )
                }
            }
        }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sampleSize = 1
        while (max(srcW / sampleSize, srcH / sampleSize) > maxDim * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val rawBitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val currentMax = max(rawBitmap.width, rawBitmap.height)
        return if (currentMax > maxDim) {
            val scale = maxDim.toFloat() / currentMax.toFloat()
            val targetW = (rawBitmap.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (rawBitmap.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true)
        } else {
            rawBitmap
        }
    }

    fun compressBitmapToBase64(bitmap: Bitmap, maxDim: Int = 768, maxBase64Chars: Int = 450_000): String {
        val currentMax = max(bitmap.width, bitmap.height)
        val scaled = if (currentMax > maxDim) {
            val scale = maxDim.toFloat() / currentMax.toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }

        var quality = 82
        var encoded: String
        do {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            quality -= 12
        } while (encoded.length > maxBase64Chars && quality >= 30)

        return encoded
    }

    fun decodeBase64ToBitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }
}
