plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.ishar.scrolling"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ishar.scrolling"
        minSdk = 23
        targetSdk = 35
        versionCode = 19
        versionName = "1.0.18"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Fase 3 (1.0.17): flavor perangkat. Phone = perilaku lama; TV =
    // pintu masuk Leanback + abiFilters armeabi-v7a (penegakan/
    // antisipasi — repo tidak punya native lib, jadi ini belum
    // menghemat ukuran hari ini). ID paket tetap com.ishar.scrolling.
    flavorDimensions += "device"
    productFlavors {
        create("phone") {
            dimension = "device"
        }
        create("tv") {
            dimension = "device"
            ndk {
                abiFilters += "armeabi-v7a"
            }
        }
    }

    // Signing comes from the environment (GitHub Actions secrets), so no
    // keystore lives in the repository. Without those variables the build
    // still works: debug uses Android's default debug key, release is unsigned.
    val ciKeystorePath = System.getenv("KEYSTORE_PATH")
    val hasCiKeystore = !ciKeystorePath.isNullOrBlank() && file(ciKeystorePath).exists()

    signingConfigs {
        if (hasCiKeystore) {
            create("ci") {
                storeFile = file(ciKeystorePath!!)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (hasCiKeystore) signingConfig = signingConfigs.getByName("ci")
        }
        release {
            if (hasCiKeystore) signingConfig = signingConfigs.getByName("ci")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    debugImplementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.webkit:webkit:1.13.0")
    // Native video (1.0.16): one ExoPlayer (Media3) reused across feed
    // items. HLS included for live/segmented sources; mpv is not used.
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")

    androidTestImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
