package com.triptogether.core.ui.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Shrinks a slip photo to what docs/02 allows before it goes to Storage: longest edge at most
 * 1600px, JPEG quality 80, hard ceiling 2 MB. Lives in core:ui because feature:settlement needs
 * the same pixel maths and features cannot depend on each other, while core:domain must stay
 * free of android.graphics.
 */
object SlipImageCompressor {
    const val MAX_EDGE_PX = 1600
    const val MAX_BYTES = 2 * 1024 * 1024

    internal const val INITIAL_QUALITY = 80
    internal const val MIN_QUALITY = 40
    private const val QUALITY_STEP = 10

    /** Camera path: [rotationDegrees] comes from ImageProxy.imageInfo; EXIF is ignored. */
    suspend fun fromBytes(
        bytes: ByteArray,
        rotationDegrees: Int,
    ): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching { compress({ ByteArrayInputStream(bytes) }, rotationDegrees) }
        }

    /** Gallery path: rotation comes from the picked image's own EXIF. */
    suspend fun fromUri(
        context: Context,
        uri: Uri,
    ): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                // openInputStream hands back a one-shot stream, so EXIF and the decode each
                // need their own — hence the lambda rather than a plain InputStream.
                val degrees =
                    resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
                compress({ resolver.openInputStream(uri) ?: error("unreadable uri") }, degrees)
            }
        }

    /**
     * Decodes twice on purpose: bounds first, then pixels at a subsampled size. A 12 MP photo
     * at ARGB_8888 is ~48 MB, which OOMs on a low-RAM device without the prepass.
     */
    private fun compress(
        open: () -> InputStream,
        degrees: Int,
    ): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        val options =
            BitmapFactory.Options().apply {
                inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight)
            }
        val decoded = open().use { BitmapFactory.decodeStream(it, null, options) } ?: error("not an image")
        val upright = decoded.orientedAndScaled(degrees)
        val encoded = upright.encodeUnder(MAX_BYTES)
        if (upright !== decoded) decoded.recycle()
        upright.recycle()
        return encoded
    }

    /**
     * Stops at twice the target edge so the exact scale below is always a downscale — text on a
     * receipt stays legible instead of being subsampled to mush.
     */
    internal fun sampleSizeFor(
        width: Int,
        height: Int,
    ): Int {
        var sample = 1
        while (maxOf(width, height) / sample > MAX_EDGE_PX * 2) sample *= 2
        return sample
    }

    /** Rotate and scale in one createBitmap, so there is never a second intermediate bitmap. */
    private fun Bitmap.orientedAndScaled(degrees: Int): Bitmap {
        val longest = maxOf(width, height)
        val scale = if (longest > MAX_EDGE_PX) MAX_EDGE_PX.toFloat() / longest else 1f
        if (scale == 1f && degrees == 0) return this
        val matrix =
            Matrix().apply {
                postRotate(degrees.toFloat())
                postScale(scale, scale)
            }
        return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    }

    /** At 1600px/q80 a receipt lands around 200-500 KB, so this loop almost never runs. */
    private fun Bitmap.encodeUnder(maxBytes: Int): ByteArray {
        var quality = INITIAL_QUALITY
        var encoded = encodeAt(quality)
        while (encoded.size > maxBytes && quality > MIN_QUALITY) {
            quality -= QUALITY_STEP
            encoded = encodeAt(quality)
        }
        return encoded
    }

    private fun Bitmap.encodeAt(quality: Int): ByteArray =
        ByteArrayOutputStream().use { out ->
            compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }
}
