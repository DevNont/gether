package com.triptogether.core.data.di

/**
 * Where the Firebase SDKs should point. A null [host] means production, which is the default.
 * Only :app decides this (docs/05) — core:data never reads BuildConfig.
 *
 * All three services move together on purpose: storage.rules resolves membership through
 * firestore.get(), so an emulated Storage bucket only authorises anything when Auth and
 * Firestore are emulated too.
 */
data class FirebaseEmulators(
    val host: String? = null,
    val authPort: Int = 9099,
    val firestorePort: Int = 8080,
    val storagePort: Int = 9199,
)
