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

// Google Maps / Places / Routes secrets (D-021, brick 8): read from an untracked
// local `secrets.properties` at the repo root (see .gitignore +
// secrets.properties.example). Values are passed to the manifest as placeholders
// and never printed, stored in source, or committed. The build stays
// deterministic when the file is absent — every value is then empty (and the
// verification flag `false`), so the app reports an explicit "setup required"
// state at runtime instead of calling an unconfigured provider.
val secretProperties: Properties =
    runCatching {
        val secretsFile = rootProject.file("secrets.properties")
        if (!secretsFile.exists()) {
            Properties()
        } else {
            Properties().apply {
                secretsFile.inputStream().use { load(it) }
            }
        }
    }.getOrElse { Properties() }

fun secretProperty(name: String): String = secretProperties.getProperty(name, "").trim()

// Placeholder substitution happens per-entry; values are never logged here.
val placeholderValues =
    mapOf(
        "MAPS_API_KEY" to secretProperty("MAPS_API_KEY"),
        "PLACES_API_KEY" to secretProperty("PLACES_API_KEY"),
        "ROUTES_API_KEY" to secretProperty("ROUTES_API_KEY"),
        // Explicit owner acknowledgement (brick 8 / D-043): the Routes key may
        // only be embedded once Android-application restriction enforcement has
        // been verified against the endpoint (see docs/VERIFICATION_RESULTS_BRICK8.md).
        "ROUTES_MOBILE_RESTRICTION_VERIFIED" to
            secretProperty("ROUTES_MOBILE_RESTRICTION_VERIFIED").ifBlank { "false" },
    )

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
        placeholderValues.forEach { (key, value) -> manifestPlaceholders[key] = value }
        // Compose UI tests (brick 12) run through the standard AndroidX
        // JUnit runner; explicit so the connectedDebugAndroidTest task target
        // does not depend on the AGP default.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

// Android instrumentation / Compose UI tests (brick 12). They live in the
// `src/androidTest` source set of the APPLICATION module so they can drive the
// real `MainActivity` (full app: DI graph, navigation, theme) rather than a
// synthetic activity. Dependencies stay on the androidx line the shared UI
// resolves to — see gradle/libs.versions.toml (brick 12 comment).
dependencies {
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    // ui-test-junit4's own espresso pin (3.5.0) crashes on modern emulators: its
    // input-injection strategy reflectively calls the removed hidden API
    // InputManager.getInstance(). 3.7.0 fixed this in androidx.test, so we
    // override the transitive version for instrumentation tests only.
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
