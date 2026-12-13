import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val equinoxVersion = rootProject.extra["equinoxVersionName"] as String

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":sharedUi"))
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material3:material3:1.7.3")
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")

    // Swing dispatcher so Compose Desktop coroutines & Main work smoothly on EDT
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    // Coil 3 OkHttp network fetcher for remote artwork on JVM Desktop
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")

    // NewPipeExtractor runtime for StreamResolver fallback on Desktop
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.26.3")

    // JNA for zero-overhead in-process libmpv-2.dll audio engine binding
    implementation("net.java.dev.jna:jna:5.15.0")

    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}

// Generate BuildInfo.kt with the shared version from root build.gradle.kts
val generateDesktopBuildInfo by tasks.registering {
    val outDir = layout.buildDirectory.dir("generated/source/buildinfo/kotlin")
    val versionStr = equinoxVersion
    inputs.property("version", versionStr)
    outputs.dir(outDir)
    doLast {
        val pkgDir = outDir.get().asFile.resolve("com/personal/equinox/desktop")
        pkgDir.mkdirs()
        pkgDir.resolve("DesktopBuildInfo.kt").writeText(
            """
            package com.personal.equinox.desktop

            object DesktopBuildInfo {
                const val VERSION_NAME: String = "$versionStr"
                const val CHANNEL: String = "Alpha"
                const val DISPLAY_VERSION: String = "v$versionStr (Alpha)"
            }
            """.trimIndent() + "\n"
        )
    }
}

sourceSets.named("main") {
    kotlin.srcDir(generateDesktopBuildInfo)
}

compose.desktop {
    application {
        mainClass = "com.personal.equinox.desktop.MainKt"

        jvmArgs += listOf(
            "-Xmx768m",
            "-Dfile.encoding=UTF-8",
            "-Dskiko.renderApi=OPENGL",
        )

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Equinox"
            packageVersion = equinoxVersion
            description = "Equinox Music Desktop (Alpha)"
            vendor = "Equinox"
            copyright = "GNU GPL-3.0"
            licenseFile.set(rootProject.file("LICENSE"))

            // Bundle native DLLs (libmpv-2.dll) from desktop/appResources/<os-arch>/
            appResourcesRootDir.set(project.layout.projectDirectory.dir("appResources"))

            // Include required JDK modules for networking, HTTPS TLS, preferences, desktop AWT, JNA
            modules(
                "java.base",
                "java.desktop",
                "java.logging",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.prefs",
                "java.sql",
                "jdk.crypto.ec",
                "jdk.httpserver",
                "jdk.unsupported",
            )

            windows {
                iconFile.set(project.file("src/main/resources/icons/equinox.ico"))
                menuGroup = "Equinox"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "8d3e4c9a-5b72-4f19-a6d8-31c9e2b40751"
            }
        }
    }
}
