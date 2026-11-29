plugins {
    id("com.android.library")
}

// Sources and prebuilt native libraries come from SmartTube's SharedModules (fetched by CI).
val upstream = rootProject.file("external/SharedModules/j2v8/src/main")

android {
    namespace = "com.eclipsesource.v8"
    compileSdk = 36

    defaultConfig {
        minSdk = 25
    }

    sourceSets {
        getByName("main") {
            java.srcDir(File(upstream, "java"))
            jniLibs.srcDir(File(upstream, "jniLibs"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}
