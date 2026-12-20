import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
}

val desktopVersion = System.getenv("APP_VERSION_NAME")
    ?.trim()
    ?.replace(Regex("^(?i)(?:kmp-)?v?"), "")
    ?.takeIf { it.isNotBlank() }
    ?: "1.0.7"
val mpvResourcesDir = layout.buildDirectory.dir("mpv-resources").get().asFile

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":composeApp"))
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.org.json)
}

compose.desktop {
    application {
        mainClass = "com.paregi.animetv.desktop.MainKt"
        jvmArgs += listOf("-Danimetv.version=$desktopVersion")
        nativeDistributions {
            if (mpvResourcesDir.isDirectory) {
                appResourcesRootDir.set(mpvResourcesDir)
            }
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "AnimeTV"
            packageVersion = desktopVersion
            description = "AnimeTV Desktop"
            // Explicit modules keep jlink images working for AWT, HTTP, and HTTPS/TLS.
            // jdk.localedata (~28 MB raw) omitted; app UI is English-only and clock falls back cleanly.
            modules(
                "java.desktop",
                "java.logging",
                "java.naming",
                "java.net.http",
                "java.prefs",
                "jdk.crypto.ec",
                "jdk.unsupported"
            )
            linux {
                packageName = "animetv"
                menuGroup = "AudioVideo"
                shortcut = true
                iconFile.set(project.file("src/main/resources/icon.png"))
            }
            windows {
                menuGroup = "AnimeTV"
                shortcut = true
                dirChooser = true
                upgradeUuid = "39F5442F-30C1-43AD-8133-38A4F9B16609"
                iconFile.set(project.file("packaging/icon.ico"))
            }
            macOS {
                bundleID = "com.paregi.animetv.desktop"
                iconFile.set(project.file("packaging/icon.icns"))
            }
        }
    }
}
