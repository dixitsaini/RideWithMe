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

// Force kotlinx-datetime to 0.6.1 to avoid breaking API changes in 0.7.1+.
// 0.7.1 removed Clock.System and changed Instant class structure.
configurations.all {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlinx" && requested.name == "kotlinx-datetime") {
            useVersion("0.6.1")
            because("0.7.1+ has breaking API changes: Clock.System removed, Instant class structure changed")
        }
    }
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
        withHostTestBuilder {}.configure {
            // Firestore's FirebaseFirestoreException.Code enum static-init calls
            // android.util.SparseArray.get, an android.jar stub that otherwise throws
            // "not mocked" on the JVM. Default values let the enum initialize so the
            // brick-5 error-mapping tests can construct real SDK exceptions.
            isReturnDefaultValues = true
        }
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
            // kotlinx-datetime for multiplatform Instant/Clock (brick 4).
            implementation(libs.kotlinx.datetime)
            // kotlinx-serialization JSON runtime (bricks 8 + 9). Runtime
            // parsing only (Json.parseToJsonElement / buildJsonObject) — no
            // serialization compiler plugin is applied to this project. Lives
            // in commonMain because the local trip store (brick 9) is common
            // code that needs it on every target.
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.datetime)
        }
        getByName("androidMain").dependencies {
            // Fused location provider for the Android LocationProvider adapter (D-018).
            implementation(libs.play.services.location)
            // Activity Result API for the foreground permission-request bridge.
            implementation(libs.androidx.activity.compose)
            // Google Maps Compose renderer (brick 3, D-020). Android-only source set:
            // this library must never leak into commonMain.
            implementation(libs.maps.compose)
            // Firebase Auth + Firestore (brick 4): Android-only, versions come from
            // the Firebase BoM applied below (see the `dependencies` block).
            // KTX artifacts removed in BoM v34.0.0; use main module artifacts.
            implementation(libs.firebase.auth)
            implementation(libs.firebase.firestore)
            // Google Places SDK for Android (brick 8): destination autocomplete +
            // place details. Android-only source set; the SDK types must never
            // leak into commonMain.
            implementation(libs.places.android)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            // Real JSON parser for the Routes response decoding tests (the
            // mockable android.jar would otherwise stub out any JVM JSON API).
            implementation(libs.kotlinx.serialization.json)
        }
        getByName("desktopMain").dependencies {
            implementation(libs.compose.desktop)
            // kotlinx-datetime for desktop test runtime (brick 4).
            implementation(libs.kotlinx.datetime)
        }
        getByName("desktopTest").dependencies {
            implementation(libs.kotlinx.datetime)
        }
    }
}

// Firebase BoM (brick 4): applied as a platform dependency so the BoM is the single
// source of truth for firebase-auth / firebase-firestore versions
// (https://firebase.google.com/docs/android/setup). Declared here rather than inside
// `sourceSets { ... .dependencies { } }` because the Kotlin source-set dependency DSL
// does not expose `platform(...)`.
dependencies {
    "androidMainImplementation"(platform(libs.firebase.bom))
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
