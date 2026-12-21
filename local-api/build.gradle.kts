plugins {
    kotlin("multiplatform")
}

kotlin {
    // Shared by the desktop client and the common contract tests.
    jvm("host")
    sourceSets {
        commonMain.dependencies {
            api("io.ktor:ktor-client-core:3.6.1")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("io.ktor:ktor-client-mock:3.6.1")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
        }
    }
    jvmToolchain(21)
}
