plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI passes the run number so every build installs as an update over the last one.
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.lordxhobo.retube"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lordxhobo.retube"
        minSdk = 25
        targetSdk = 34
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
        // Fire TV devices are ARM; this also keeps the V8 and Cronet libraries smaller.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }

    signingConfigs {
        // One fixed key (kept in the repo) so new builds install over old ones without
        // uninstalling, which would sign you out.
        create("retube") {
            storeFile = file("retube.keystore")
            storePassword = "retube"
            keyAlias = "retube"
            keyPassword = "retube"
        }
    }

    buildTypes {
        release {
            // R8 optimises the app's and Compose's code, which makes the UI start and run much
            // faster on the Fire TV's CPU. Libraries that rely on reflection are kept whole.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("retube")
        }
        debug {
            signingConfig = signingConfigs.getByName("retube")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        // Don't let lint warnings stop CI from producing an APK.
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += setOf(
                "META-INF/README.md",
                "META-INF/CHANGES",
                "META-INF/COPYRIGHT",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module"
            )
        }
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    // YouTube extraction
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Same engines SmartTube uses: V8 for YouTube's JavaScript challenges, Cronet (QUIC) for video
    implementation(project(":j2v8"))
    implementation("org.chromium.net:cronet-api:105.5195.68")
    implementation("org.chromium.net:cronet-embedded:105.5195.68")
    implementation("com.google.net.cronet:cronet-okhttp:0.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Player
    val media3 = "1.8.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-ui:$media3")

    // UI
    implementation(platform("androidx.compose:compose-bom:2025.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
