import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Shared KMP/Compose module (ADR-009). The Android application entry point lives
// in :androidApp; this module only produces shared code + the iOS framework and
// the desktop application. The Android target uses the official Android-KMP
// library plugin (com.android.kotlin.multiplatform.library) required by AGP 9+.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "com.riderapp.app.shared"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        androidResources {
            enable = true
        }
        // Host-side (JVM) unit tests are disabled by default in this plugin.
        withHostTestBuilder {}.configure {}
    }

    // iosX64 (x86_64 simulator) is intentionally absent: CMP 1.12.1 publishes klibs only
    // for iosArm64 and iosSimulatorArm64 (verified against the published Gradle module metadata).
    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.ui.tooling.preview)
            implementation(libs.jetbrains.navigation.compose)
            // DI (D-017): koin-compose / koin-compose-viewmodel transitively bring
            // koin-core-viewmodel + the JetBrains multiplatform lifecycle ViewModel.
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidMain").dependencies {
            // Fused location provider for the Android LocationProvider adapter (D-018).
            implementation(libs.play.services.location)
            // Activity Result API for the foreground permission-request bridge.
            implementation(libs.androidx.activity.compose)
            // Google Maps Compose renderer (brick 3, D-020). Android-only source set:
            // this library must never leak into commonMain.
            implementation(libs.maps.compose)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
        }
        getByName("desktopMain").dependencies {
            implementation(libs.compose.desktop)
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.riderapp.app.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "RiderAppDev"
            packageVersion = "0.0.1"
        }
    }
}
