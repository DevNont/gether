package com.triptogether.core.data.di

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import com.google.firebase.storage.FirebaseStorage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {
    @Provides
    @Singleton
    fun provideFirebaseAuth(emulators: FirebaseEmulators): FirebaseAuth =
        FirebaseAuth.getInstance().apply {
            emulators.host?.let { useEmulator(it, emulators.authPort) }
        }

    @Provides
    @Singleton
    fun provideFirebaseStorage(emulators: FirebaseEmulators): FirebaseStorage =
        FirebaseStorage.getInstance().apply {
            emulators.host?.let { useEmulator(it, emulators.storagePort) }
            // Storage has no offline queue and retries for ten minutes by default, which
            // would pin the save spinner with no feedback. Fail fast instead.
            maxUploadRetryTimeMillis = UPLOAD_RETRY_MILLIS
            maxOperationRetryTimeMillis = OPERATION_RETRY_MILLIS
        }

    @Provides
    @Singleton
    fun provideFirestore(emulators: FirebaseEmulators): FirebaseFirestore =
        FirebaseFirestore.getInstance().apply {
            // useEmulator must run before firestoreSettings is assigned and before first use.
            emulators.host?.let { useEmulator(it, emulators.firestorePort) }
            // Offline persistence per docs/05 — optimistic writes, no extra cache layer.
            firestoreSettings =
                firestoreSettings {
                    setLocalCacheSettings(persistentCacheSettings {})
                }
        }

    private const val UPLOAD_RETRY_MILLIS = 30_000L
    private const val OPERATION_RETRY_MILLIS = 15_000L
}
