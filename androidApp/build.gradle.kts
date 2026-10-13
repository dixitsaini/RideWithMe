import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

// Android application entry point (ADR-009). Shared code lives in :composeApp.
// Kotlin compilation uses AGP 9 built-in Kotlin — do NOT apply
// org.jetbrains.kotlin.android here (it is incompatible with the AGP 9 new DSL).
// The google-services plugin is applied conditionally: only when google-services.json
// exists (i.e., when a real Firebase configuration is provided). This allows the
// project to build and test without Firebase credentials.
plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Apply google-services plugin conditionally when google-services.json exists.
// This allows the project to build and test without Firebase credentials.
val googleServicesFile = project.rootProject.file("androidApp/google-services.json")
if (googleServicesFile.exists()) {
    apply(plugin = "com.google.gms.google-services")
}

kotlin {
    target {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    dependencies {
        implementation(project(":composeApp"))
        implementation(libs.androidx.activity.compose)
    }
}

// Google Maps API key (D-021): read from an untracked local `secrets.properties`
// at the repo root (see .gitignore + secrets.properties.example). The key is
// passed to the manifest as a placeholder and never printed, stored in source,
// or committed. Build stays deterministic when the file is absent — the value is
// then empty and the app reports "map setup required" at runtime.
val mapsApiKey: String =
    runCatching {
        val secretsFile = rootProject.file("secrets.properties")
        if (!secretsFile.exists()) {
            ""
        } else {
            Properties()
                .apply {
                    secretsFile.inputStream().use { load(it) }
                }.getProperty("MAPS_API_KEY", "")
                .trim()
        }
    }.getOrElse { "" }

android {
    namespace = "com.riderapp.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.riderapp.dev"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.1-dev"
        // Satisfied from `secrets.properties` when present; empty otherwise.
        manifestPlaceholders["MAPS_API_KEY"] = mapsApiKey
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
