plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    application
}

val isLinuxHost = System.getProperty("os.name").lowercase().startsWith("linux")
check(isLinuxHost) { "Nocturn desktop builds on Linux x86_64 only." }

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":local-api"))
    implementation(project(":lyrics-ui"))
    implementation("com.mocharealm.accompanist:lyrics-core:0.5.0")
    implementation("io.ktor:ktor-client-okhttp:3.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    implementation("com.github.hypfvieh:dbus-java-core:5.2.2")
    implementation("com.github.hypfvieh:dbus-java-transport-native-unixsocket:5.2.2")
    implementation("org.jetbrains.compose.desktop:desktop-jvm-linux-x64:1.13.0")
    implementation("org.jetbrains.compose.material3:material3:1.13.0")
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("com.materialkolor:material-color-utilities:6.0.0")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    for (module in listOf("base", "graphics", "media")) {
        implementation("org.openjfx:javafx-$module:21.0.12:linux") { isTransitive = false }
    }
    testImplementation(kotlin("test-junit"))
}

application {
    mainClass.set("dev.nocturn.desktop.MainKt")
    applicationDefaultJvmArgs = listOf(
        "-Xms32m",
        "-Xmx256m",
        "-XX:ActiveProcessorCount=2",
        "-XX:+UseSerialGC",
        "-XX:TieredStopAtLevel=1",
        "-Dskiko.renderApi=OPENGL",
        "-Dprism.order=sw",
    )
}

val nodeDir = rootProject.file("local-api-node/dist")
val installNodeDependencies = tasks.register<Exec>("installNodeDependencies") {
    workingDir(rootProject.file("local-api-node"))
    commandLine("npm", "ci", "--no-audit", "--no-fund")
    inputs.files(rootProject.file("local-api-node/package.json"), rootProject.file("local-api-node/package-lock.json"))
    outputs.file(rootProject.file("local-api-node/node_modules/.package-lock.json"))
}

val buildNodeAssets = tasks.register<Exec>("buildNodeAssets") {
    group = "build"
    description = "Build the standalone LocalAPI Node bundle."
    dependsOn(installNodeDependencies)
    workingDir(rootProject.file("local-api-node"))
    commandLine("npm", "run", "build")
    inputs.dir(rootProject.file("local-api-node/src"))
    inputs.dir(rootProject.file("local-api-node/scripts"))
    inputs.files(rootProject.file("local-api-node/package.json"), rootProject.file("local-api-node/package-lock.json"))
    outputs.dir(nodeDir)
}

tasks.named<JavaExec>("run") {
    dependsOn(buildNodeAssets)
    systemProperty("nocturn.nodeDir", nodeDir.absolutePath)
}

tasks.test {
    dependsOn(buildNodeAssets)
    systemProperty("nocturn.nodeDir", nodeDir.absolutePath)
}

// JetBrains' forwarding artifacts have the same filenames as the actual AndroidX JVM jars.
// Resolve to the implementation directly so neither installDist nor jpackage drops runtime classes.
configurations.configureEach {
    resolutionStrategy.dependencySubstitution {
        for (artifact in listOf("runtime", "runtime-saveable")) {
            substitute(module("org.jetbrains.compose.runtime:$artifact"))
                .using(module("androidx.compose.runtime:$artifact:1.13.0"))
        }
    }
}

tasks.register<JavaExec>("audioSmoke") {
    group = "verification"
    description = "Exercise JavaFX playback with a silent WAV on an audio device."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("dev.nocturn.desktop.AudioSmokeKt")
}

// JavaFX 21's Linux Media backend only understands FFmpeg libavcodec 54-60. Rolling
// distributions such as Arch ship a newer soname, so prepare a compatible runtime when needed.
if (System.getenv("NOCTURN_SKIP_MEDIA_LIBS") != "1") {
    val linuxMediaLibs = layout.buildDirectory.dir("linux-media-libs")
    val prepareLinuxMediaLibs = tasks.register<Exec>("prepareLinuxMediaLibs") {
        group = "verification"
        description = "Prepare JavaFX-Media-compatible FFmpeg libraries for Linux."
        inputs.file(rootProject.file("desktop/linux/prepare-media-libs.sh"))
        outputs.dir(linuxMediaLibs)
        commandLine(
            "bash",
            rootProject.file("desktop/linux/prepare-media-libs.sh").absolutePath,
            linuxMediaLibs.get().asFile.absolutePath,
            layout.buildDirectory.dir("linux-media-cache").get().asFile.absolutePath,
        )
    }
    for (taskName in listOf("run", "audioSmoke")) {
        tasks.named<JavaExec>(taskName) {
            dependsOn(prepareLinuxMediaLibs)
            val inherited = environment["LD_LIBRARY_PATH"] as? String
            environment(
                "LD_LIBRARY_PATH",
                listOfNotNull(
                    linuxMediaLibs.get().asFile.absolutePath,
                    inherited?.takeIf { it.isNotBlank() },
                ).joinToString(":"),
            )
        }
    }
}
