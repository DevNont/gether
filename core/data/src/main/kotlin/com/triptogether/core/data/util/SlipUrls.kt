package com.triptogether.core.data.util

import java.net.URLDecoder

/**
 * Extracts the Storage object path from a download URL — the URL-decoded segment between
 * `/o/` and the query string.
 *
 * Written by hand rather than via FirebaseStorage.getReferenceFromUrl because that helper
 * validates the URL against the production host and throws on the Storage emulator's
 * `http://10.0.2.2:9199/v0/b/...` URLs, and the emulator is where this runs until the
 * Blaze bucket exists.
 *
 * Returns null for anything that is not a recognisable trip download URL, so a corrupt
 * entry in slipUrls detaches from the bill without taking the call down with it.
 */
fun slipObjectPath(downloadUrl: String): String? {
    val afterMarker = downloadUrl.substringAfter("/o/", missingDelimiterValue = "")
    if (afterMarker.isEmpty()) return null
    val encoded = afterMarker.substringBefore('?')
    return runCatching { URLDecoder.decode(encoded, Charsets.UTF_8.name()) }
        .getOrNull()
        ?.takeIf { it.startsWith("trips/") }
}
