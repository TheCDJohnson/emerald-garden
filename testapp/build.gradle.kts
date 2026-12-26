plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// -Pabis=x86_64 builds for the Android emulator instead of the handhelds.
val abis = (findProperty("abis") as String? ?: "arm64-v8a").split(",")

android {
    namespace = "app.emeraldgarden.phase0"
    compileSdk = 35
    ndkVersion = "28.2.13676358"
    defaultConfig {
        applicationId = "app.emeraldgarden.phase0"
        minSdk = 29
        targetSdk = 35
        versionCode = 3
        versionName = "0.3"
        ndk { abiFilters += abis }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.6" } }
    // The game profiles are the ones in /profiles, not a copy.
    sourceSets["main"].assets.srcDir(rootProject.file("profiles"))
    // The cores are opened by path with dlopen, so they must be real files on the device.
    packaging { jniLibs { useLegacyPackaging = true } }
    // Timing has to be measured on optimized code. The debug key is enough for a test app.
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs["debug"] } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
