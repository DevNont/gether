package com.triptogether.core.ui.image

import android.content.Context
import android.net.Uri

/**
 * Turns a captured or picked photo into upload-ready JPEG bytes. An interface so a ViewModel
 * that stages slips stays constructible — and testable — without an Android Context.
 */
interface SlipCompressor {
    /** Camera path: [rotationDegrees] comes from ImageProxy.imageInfo; EXIF is ignored. */
    suspend fun fromBytes(
        bytes: ByteArray,
        rotationDegrees: Int,
    ): Result<ByteArray>

    /** Gallery path: rotation comes from the picked image's own EXIF. */
    suspend fun fromUri(uri: Uri): Result<ByteArray>
}

/** The real thing: [SlipImageCompressor] plus the Context needed to read a picked Uri. */
class AndroidSlipCompressor(
    private val context: Context,
) : SlipCompressor {
    override suspend fun fromBytes(
        bytes: ByteArray,
        rotationDegrees: Int,
    ): Result<ByteArray> = SlipImageCompressor.fromBytes(bytes, rotationDegrees)

    override suspend fun fromUri(uri: Uri): Result<ByteArray> = SlipImageCompressor.fromUri(context, uri)
}
