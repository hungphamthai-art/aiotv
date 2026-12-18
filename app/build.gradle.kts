import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "vn.songtv.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    // Google OAuth client (type "TVs and Limited Input devices") for YouTube sign-in. Read from a
    // private file on the build machine, never from the repository; empty = enter it on the TV.
    val google = Properties().apply {
        val f = file(System.getenv("AIO_GOOGLE") ?: "${System.getProperty("user.home")}/.aio-signing/google.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    defaultConfig {
        buildConfigField("String", "GOOGLE_CLIENT_ID", "\"${google.getProperty("clientId", "")}\"")
        buildConfigField("String", "GOOGLE_CLIENT_SECRET", "\"${google.getProperty("clientSecret", "")}\"")
        applicationId = "vn.songtv.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 45
        versionName = "2.8.1"
        // Android TV boxes are ARM; the x86 copies of the on-device ML libraries (translation,
        // artwork labelling) were ~60 MB of the APK for emulators only.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }

    // P1: the signing key lives OUTSIDE the source tree. Path and passwords come from a private
    // properties file named by AIO_SIGNING (or ~/.aio-signing/signing.properties). Same key as 1.0.0,
    // so every new APK installs over the old one and keeps the user's data.
    signingConfigs {
        create("release") {
            val f = file(System.getenv("AIO_SIGNING") ?: "${System.getProperty("user.home")}/.aio-signing/signing.properties")
            if (f.exists()) {
                val p = Properties().apply { f.inputStream().use { load(it) } }
                storeFile = file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
        // Same as release (R8, same signing key) but profileable, for Macrobenchmark on a real TV.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("release")
            matchingFallbacks += listOf("release")
            isDebuggable = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
            it.systemProperty("robolectric.dependency.repo.id", "central")
            System.getenv("AIO_SHOTS")?.let { d -> it.systemProperty("shots", d) }
            System.getenv("AIO_SHOTS_BACKDROP")?.let { d -> it.systemProperty("shotsBackdrop", d) }
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

dependencies {
    // P2 modules
    // On-device EN→VI translation of synopses (Google ML Kit, free, offline after a one-time ~30 MB model).
    implementation("com.google.mlkit:translate:17.0.3")
    // On-device artwork labelling for the music scenes (bundled model, works offline, free).
    implementation("com.google.mlkit:image-labeling:17.0.9")
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":provider:cinemeta"))
    implementation(project(":provider:youtube"))
    implementation(project(":provider:stremio"))
    implementation(project(":provider:jellyfin"))
    implementation(project(":provider:subsonic"))
    implementation(project(":provider:radio"))

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.tv:tv-material:1.1.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.20.0")

    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-ui:$media3")

    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.squareup.okhttp3:okhttp-brotli:5.5.1")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("io.reactivex.rxjava3:rxjava:3.1.12") // RxJavaPlugins error handler in App

    // P0 measurement
    implementation("androidx.metrics:metrics-performance:1.0.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")

    implementation("com.google.zxing:core:3.5.3") // QR code for "đăng nhập bằng điện thoại" (Apache-2.0)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("org.robolectric:robolectric:4.18.1") {
        exclude(group = "org.robolectric", module = "nativeruntime-dist-compat")
    }
    testImplementation("androidx.test:core:1.7.0")
    // Native graphics for the opt-in design screenshots (AIO_SHOTS=dir); not needed for normal tests.
    System.getenv("AIO_SHOTS_RUNTIME")?.let { testImplementation(files(it)) } // org.robolectric:nativeruntime-dist-compat:1.0.20 jar
}
