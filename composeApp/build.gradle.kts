plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    android {
        namespace = "com.paregi.animetv.shared"
        compileSdk = 37
        minSdk = 23
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
        androidResources { enable = true }
    }
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(compose.animation)
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.engine.defaults)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)
            implementation(libs.haze)
        }
        val jvmAndroidMain by creating {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.okhttp)
                implementation(libs.okhttp.dnsoverhttps)
                compileOnly(libs.org.json)
            }
        }
        androidMain {
            dependsOn(jvmAndroidMain)
            dependencies {
                implementation(libs.androidx.activity.compose)
                implementation(libs.media3.exoplayer)
                implementation(libs.media3.datasource)
                implementation(libs.media3.database)
                implementation(libs.media3.exoplayer.hls)
                implementation(libs.media3.ui)
                implementation(libs.zxing.core)
            }
        }
        val desktopMain by getting {
            dependsOn(jvmAndroidMain)
            dependencies {
                implementation(compose.desktop.common)
                implementation(libs.zxing.core)
                implementation(libs.org.json)
                implementation(libs.jna)
            }
        }
    }
}

tasks.named<Copy>("desktopProcessResources") {
    from(layout.projectDirectory.dir("src/androidMain/res/drawable-nodpi")) {
        into("drawable")
    }
    from(layout.projectDirectory.dir("src/androidMain/res/font")) {
        into("font")
    }
    from(rootProject.layout.projectDirectory.dir("androidApp/src/main/assets/subtitle-fonts")) {
        into("subtitle-fonts")
    }
}

composeCompiler {
    val buildingRelease = gradle.startParameter.taskNames.any { name ->
        name.contains("Release", ignoreCase = true)
    }
    includeSourceInformation.set(!buildingRelease)
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("compose_compiler_config.conf")
    )
}
