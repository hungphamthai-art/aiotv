plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

/** AIO TV design system: tokens (colour, type, shape), brand, cards, buttons, states. */
android {
    namespace = "vn.aio.core.designsystem"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    api(project(":core:model"))
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    api(composeBom)
    api("androidx.compose.foundation:foundation")
    api("androidx.compose.ui:ui")
    api("androidx.compose.material:material-icons-extended")
    api("androidx.tv:tv-material:1.1.0")
    api("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
