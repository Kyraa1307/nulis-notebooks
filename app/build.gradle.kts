import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "id.nulis"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "id.nulis"
        minSdk = 29
        targetSdk = 36
        versionCode = 4
        versionName = "1.2.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Kunci tanda tangan tetap (opsional); tanpa keystore.properties: build debug pakai kunci debug bawaan, build release tidak ditandatangani.
    val keystoreFile = rootProject.file("keystore.properties")
    if (keystoreFile.isFile) {
        val keys = Properties().apply { keystoreFile.inputStream().use(::load) }
        fun key(name: String) = keys.getProperty(name) ?: error("keystore.properties: $name kosong")
        val nulis = signingConfigs.create("nulis") {
            storeFile = rootProject.file(key("storeFile"))
            storePassword = key("storePassword")
            keyAlias = key("keyAlias")
            keyPassword = key("keyPassword")
        }
        buildTypes.configureEach { signingConfig = nulis }
    }

    buildFeatures {
        compose = true
    }
}

// Schema JSON per versi ikut di repo: dasar untuk menulis dan menguji migrasi.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)

    implementation(libs.ink.authoring.compose)
    implementation(libs.ink.brush)
    implementation(libs.ink.geometry)
    implementation(libs.ink.rendering)
    implementation(libs.ink.strokes)
    implementation(libs.ink.storage)

    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
