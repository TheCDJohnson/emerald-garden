import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// -PoldId builds the app as it was called up to version 0.36, for players who still have to back up from it.
val oldId = hasProperty("oldId")
// The permanent key is kept outside the repository. Without it a build is signed with this computer's debug key.
val signing = Properties().apply {
    val file = file(System.getenv("EMERALD_GARDEN_SIGNING") ?: "${System.getProperty("user.home")}/.emerald-garden/signing.properties")
    if (!oldId && file.isFile) file.inputStream().use(::load)
}

// -Pabis=x86_64 builds for the Android emulator instead of the handhelds.
val abis = (findProperty("abis") as String? ?: "arm64-v8a").split(",")

android {
    namespace = "app.emeraldgarden"
    compileSdk = 35
    ndkVersion = "28.2.13676358"
    defaultConfig {
        // Never change it again: Android would take it for another app.
        applicationId = if (oldId) "app.emeraldgarden.phase0" else "app.emeraldgarden"
        manifestPlaceholders["label"] = if (oldId) "Emerald Garden (old)" else "Emerald Garden"
        minSdk = 29
        targetSdk = 35
        versionCode = 93
        versionName = "0.9.3"
        ndk { abiFilters += abis }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.6" } }
    // The game profiles and tuning numbers are the ones in /profiles and /config, not copies.
    sourceSets["main"].assets.srcDirs(rootProject.file("profiles"), rootProject.file("config"))
    // The cores are opened by path with dlopen, so they must be real files on the device.
    packaging { jniLibs { useLegacyPackaging = true } }
    if (!signing.isEmpty) signingConfigs.create("permanent") {
        storeFile = file(signing.getProperty("file"))
        storePassword = signing.getProperty("password")
        keyAlias = signing.getProperty("alias")
        keyPassword = signing.getProperty("password")
    }
    // Timing has to be measured on optimized code.
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs[if (signing.isEmpty) "debug" else "permanent"] } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "1g" } } }
}

dependencies {
    implementation(project(":haul"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // Draws the app's screens on the computer, for ScreensTest.
    testImplementation("org.robolectric:robolectric:4.16.1")
}
