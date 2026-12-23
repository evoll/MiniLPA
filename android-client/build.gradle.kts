plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0"
}

val releaseKeystorePath = providers.environmentVariable("ANDROID_RELEASE_KEYSTORE_PATH").orNull
val releaseStorePassword = providers.environmentVariable("ANDROID_RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("ANDROID_RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("ANDROID_RELEASE_KEY_PASSWORD").orNull
val releaseSigningValues = listOf(releaseKeystorePath, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
require(releaseSigningValues.all { it.isNullOrBlank() } || releaseSigningValues.all { !it.isNullOrBlank() }) {
    "Set all four ANDROID_RELEASE_* environment variables to sign the Android release APK, or leave all unset to build it unsigned."
}

repositories {
    google()
    mavenCentral()
}

android {
    namespace = "moe.sekiu.minilpa.android"
    compileSdk = 37
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "moe.sekiu.minilpa"
        minSdk = 26
        targetSdk = 36
        versionCode = 10202
        versionName = rootProject.version.toString()
    }

    signingConfigs {
        if (releaseKeystorePath != null) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            if (releaseKeystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

val lpacRuntimeAbis = listOf("arm64-v8a", "x86_64")
val lpacRuntimeFiles = listOf(
    "executables/lpac",
    "licenses/AGPL-3.0-only.txt",
    "licenses/LGPL-2.1-only.txt",
    "licenses/MIT.txt",
    "runtime-manifest.json",
)
val verifyAndroidLpacAssets = tasks.register("verifyAndroidLpacAssets") {
    val requiredAssets = lpacRuntimeAbis.flatMap { abi ->
        lpacRuntimeFiles.map { relativePath -> file("src/main/assets/lpac/$abi/$relativePath") }
    }
    inputs.files(requiredAssets)
    doLast {
        requiredAssets.forEach { asset ->
            check(asset.isFile) {
                "Missing Android LPAC runtime asset: ${asset.relativeTo(projectDir)}. " +
                    "Run scripts/Build-AndroidLpac.ps1 before assembling the Android app."
            }
        }
    }
}
dependencies {
    implementation(project(":remote-protocol"))
    implementation(project(":usb-ccid-android"))
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("io.ktor:ktor-client-core:3.6.3")
    implementation("io.ktor:ktor-client-cio:3.6.3")
    implementation("io.ktor:ktor-client-websockets:3.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
