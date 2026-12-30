// The app for a computer with Windows. It is the same Kotlin as on Android (app/src/main/kotlin), compiled against the small
// android.* layer in src/main/java, which draws with Skia into a window. tools/build-windows.sh makes the finished folder.
plugins { id("org.jetbrains.kotlin.jvm") }

java { sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }
kotlin {
    compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21 }
    sourceSets["main"].kotlin.srcDir(rootProject.file("app/src/main/kotlin"))
    sourceSets["main"].kotlin.exclude { it.file.path.replace(File.separatorChar, '/').endsWith("app/src/main/kotlin/app/emeraldgarden/Platform.kt") }
}

val skija = "0.145.0"
val lwjgl = "3.4.3"

sourceSets["main"].resources.srcDir(rootProject.file("app/src/main/resources"))

dependencies {
    implementation(project(":haul"))
    implementation("org.json:json:20240303")
    implementation("io.github.humbleui:skija-shared:$skija")
    implementation("io.github.humbleui:types:0.2.0")
    for (part in listOf("lwjgl", "lwjgl-glfw", "lwjgl-opengl", "lwjgl-nfd")) implementation("org.lwjgl:$part:$lwjgl")
    // Windows for the players, Linux for trying it here.
    for (os in listOf("windows", "linux")) {
        runtimeOnly("io.github.humbleui:skija-$os-x64:$skija")
        for (part in listOf("lwjgl", "lwjgl-glfw", "lwjgl-opengl", "lwjgl-nfd")) runtimeOnly("org.lwjgl:$part:$lwjgl:natives-$os")
    }
}

/** Everything that java needs, in build/jars. */
tasks.register<Sync>("jars") {
    from(tasks.jar, configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("jars"))
}

val ANDROID = setOf("libadrenotools", "Vulkan Headers", "Vulkan Memory Allocator")

/** What the program reads: the same assets and pictures as in the APK. In build/data. */
tasks.register<Sync>("data") {
    val version = Regex("versionName = \"(.*)\"").find(rootProject.file("app/build.gradle.kts").readText())!!.groupValues[1]
    inputs.property("version", version)
    into(layout.buildDirectory.dir("data"))
    for (folder in listOf("app/src/main/assets", "profiles", "config")) from(rootProject.file(folder)) { into("assets") }
    from(rootProject.file("app/src/main/res")) { include("drawable/*", "raw/*"); into("res") }
    from("fonts") { into("fonts") }
    from("licenses") { into("assets/licenses") }
    doLast {
        destinationDir.resolve("version.txt").writeText(version)
        // The credits page shows these after those of the Android app.
        val index = destinationDir.resolve("assets/licenses/index.json"); val more = destinationDir.resolve("assets/licenses/more.json")
        @Suppress("UNCHECKED_CAST") fun list(f: File) = groovy.json.JsonSlurper().parse(f) as List<Map<String, String>>
        index.writeText(groovy.json.JsonOutput.toJson(list(index).filter { it["name"] !in ANDROID } + list(more)))
        more.delete()
    }
}
