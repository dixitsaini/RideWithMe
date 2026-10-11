# ADR-009: AGP 9 Module Structure — Separate Android App Entry Point from Shared KMP Code

- Status: Accepted (owner delegated the migration decision to the technical lead, 2026-10-11)
- Date: 2026-10-11
- Decision owner: Technical lead, delegated by product owner
- Related decision IDs: log D-009, log D-016, log Q-006, ADR-002, blueprint 02 §2–3, blueprint D-012

## Context

Brick 0 shipped the official single-module KMP template: one `:composeApp` module applying
`com.android.application` + `org.jetbrains.kotlin.multiplatform` together. With AGP 9 (pin 9.4.1)
that combination is no longer supported: per the AGP 9.0 release notes, the KMP plugin "is not
compatible with the `com.android.library` and `com.android.application` plugins" under the new DSL,
and the Android Gradle plugin docs state there is "no direct replacement for configuring a Kotlin
Multiplatform module using `com.android.application` — extract your Android application to a
separate Gradle module." Brick 0/1 therefore carried two temporary `gradle.properties` opt-outs
(`android.builtInKotlin=false`, `android.newDsl=false`) that are removed in AGP 10 (mid/late 2026).

## Options

1. Keep the single module + opt-out flags until AGP 10 forces the change — zero churn now, but the
   flags are a dead end, deprecation warnings accumulate, and the migration would land under
   deadline pressure with more feature code to move.
2. Extract `:androidApp` and migrate `:composeApp` to the Android-KMP library plugin
   (`com.android.kotlin.multiplatform.library`) now, while the codebase is still tiny — the layout
   the Kotlin documentation mandates for AGP 9+.
3. Restructure into the full recommended `core:*`/`feature:*` + `sharedLogic`/`sharedUI` module
   graph now — rejected as premature (ADR-002 still applies).

## Decision (Option 2)

- `:androidApp` (`com.android.application`, AGP 9 **built-in Kotlin** — no `kotlin-android`
  plugin): `MainActivity`, `AndroidManifest.xml`, launcher/theme resources, `applicationId`
  (`com.riderapp.dev`), version config, packaging; depends on `:composeApp`.
- `:composeApp` (KMP + `com.android.kotlin.multiplatform.library`): all shared common UI/domain
  code and tests, plus the unchanged iOS framework (`ComposeApp`, static) and desktop target.
  Android config lives in `kotlin { android { … } }` (namespace `com.riderapp.app.shared`,
  distinct from the app namespace `com.riderapp.app` per the migration guide).
- `android.builtInKotlin=false` and `android.newDsl=false` **removed**; no other pins changed
  (AGP 9.4.1 supports this plugin from 8.10+, and `android{}` in it from 8.12+; both < our pin).

## Consequences

- Positive: AGP 9 default configuration (built-in Kotlin + new DSL) with zero opt-outs; AGP 10
  migration pressure gone; entry point / shared code ownership is explicit; iOS framework task and
  `iosApp` Xcode project unchanged.
- Negative/trade-offs: two-module build; Android unit-test task renamed (`:composeApp:testDebugUnitTest`
  → `:composeApp:testAndroidHostTest`); the Android-KMP library plugin is single-variant (no build
  types/flavors in the shared module) and lacks `BuildConfig` — fine for a library, and app-level
  variants live in `:androidApp` anyway.
- Follow-ups: device acceptance on the new APK path; iOS validation still needs a Mac with Xcode;
  a future `:desktopApp` extraction remains optional and unclaimed (desktop target stays in
  `:composeApp` for now, per smallest-safe-migration scope).
