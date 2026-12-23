plugins {
    id("com.android.library")
}

group = "io.ustun"
version = "0.1.0"

repositories {
    google()
    mavenCentral()
}

android {
    namespace = "io.ustun.ccid"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
}
