import org.jlleitschuh.gradle.ktlint.KtlintExtension

plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.ktlint) apply false
    // Firebase config plugin (brick 4): put on the build classpath here so
    // :androidApp can apply it conditionally only when google-services.json exists.
    alias(libs.plugins.google.services) apply false
}

// ktlint tasks (ktlintCheck / ktlintFormat) apply across all subprojects.
allprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")

    extensions.configure<KtlintExtension> {
        // Use the same ktlint version as local CLI checks (editorconfig rules verified against it).
        version.set("1.8.0")
        // Never lint generated sources (Compose resource generators, build output).
        filter {
            exclude { it.file.invariantSeparatorsPath.contains("/build/") }
            exclude { it.file.invariantSeparatorsPath.contains("/generated/") }
        }
    }
}
