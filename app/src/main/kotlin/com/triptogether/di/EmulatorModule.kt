package com.triptogether.di

import com.triptogether.BuildConfig
import com.triptogether.core.data.di.FirebaseEmulators
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * :app owns the production-vs-emulator decision (docs/05). Opt-in only:
 * `./gradlew :app:installDebug -PuseFirebaseEmulator=true` alongside `firebase emulators:start`.
 * A plain debug build still talks to the real project.
 */
@Module
@InstallIn(SingletonComponent::class)
object EmulatorModule {
    @Provides
    @Singleton
    fun provideFirebaseEmulators(): FirebaseEmulators =
        if (BuildConfig.DEBUG && BuildConfig.USE_FIREBASE_EMULATOR) {
            // 10.0.2.2 is the host loopback as seen from the Android emulator.
            FirebaseEmulators(host = EMULATOR_HOST)
        } else {
            FirebaseEmulators()
        }

    private const val EMULATOR_HOST = "10.0.2.2"
}
