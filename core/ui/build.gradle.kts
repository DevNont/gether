plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.junit5.android)
}

android {
    namespace = "com.triptogether.core.ui"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.bundles.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    // EXIF orientation for gallery-picked slips.
    implementation(libs.androidx.exifinterface)
    api(libs.zxing.core)
    testImplementation(libs.junit5.api)
    testRuntimeOnly(libs.junit5.engine)
    debugImplementation(libs.compose.ui.tooling)
}
