# Rider App (KMP)

Map-first riding client, reimplemented in Kotlin Multiplatform with Compose Multiplatform. The existing React Native app remains outside this folder as a behavioral reference and must not be modified from here.

Current status: **Brick 0 — foundation shell only.** No maps, auth, groups, rides, navigation, trips, chat, SOS, or subscriptions exist yet. See `docs/PROJECT_STATUS.md`.

## Project layout

```text
RiderAppKMP/
  composeApp/                 # single KMP module: shared UI + domain packages + Android/iOS/desktop entry points
    src/commonMain/kotlin/com/riderapp/app/
      core/common/            # AppError model
      core/designsystem/      # semantic tokens, theme, loading/empty/error/offline primitives
      core/logging/           # AppLogger + LogSanitizer (privacy-safe by default)
      core/navigation/        # destinations + app shell NavHost
      feature/home, shell/    # placeholder shell screens (no fake product data)
    src/androidMain/          # MainActivity, manifest, launcher/theme resources
    src/iosMain/              # MainViewController factory
    src/desktopMain/          # desktop window entry (dev convenience)
    src/commonTest/, desktopTest/
  iosApp/                     # Xcode project wrapping the ComposeApp framework (untested until Xcode available)
  docs/                       # blueprint, status, decision log, ADRs (source of truth)
  gradle/libs.versions.toml   # pinned toolchain + dependencies
  .github/workflows/ci.yml    # Android build + unit tests + ktlint (activates once Git hosting exists)
```

Module split policy: one Gradle module until a boundary pressure justifies more (ADR-002).

## Toolchain (pinned)

- JDK **21** (set `JAVA_HOME` to a JDK 21 install; the Compose/KMP toolchain is not validated on newer JDKs)
- Gradle wrapper **9.8.1**
- Kotlin **2.4.21**, Compose Multiplatform **1.12.1**, AGP **9.4.1**
- Android SDK with platform **37** (compileSdk 37, targetSdk 36, minSdk 26)

## Build and verify

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=$HOME/Library/Android/sdk   # or your SDK path

./gradlew :composeApp:assembleDebug            # Android debug APK
./gradlew :composeApp:testDebugUnitTest        # Android unit tests
./gradlew :composeApp:desktopTest              # desktop JVM unit tests
./gradlew ktlintCheck                          # formatting/static style gate
./gradlew :composeApp:installDebug             # install on connected device/emulator
```

iOS: open `iosApp/iosApp.xcodeproj` on a Mac with full Xcode; the Xcode build phase runs
`./gradlew :composeApp:embedAndSignAppleFrameworkForXcode`. iOS has **not** been build-validated yet
(no Xcode on the agent machine that produced Brick 0).

## Development identity

Development-only IDs pending owner confirmation (Q-001, ADR-008):
- Android `applicationId`: `com.riderapp.dev`
- iOS `PRODUCT_BUNDLE_IDENTIFIER`: `com.riderapp.dev`
- Display name: "Rider App (dev)" (installs side-by-side with any production app)

No production identity, signing, or store configuration exists yet.

## Privacy rules (enforced in code and review)

Never log raw GPS coordinates, message bodies, access tokens, or secrets.
`core/logging/LogSanitizer` redacts sensitive keys as a last line of defense; call sites must
avoid collecting sensitive values at all.

## Starter-pack provenance

This folder began as the agent starter pack (instructions + blueprint, no generated app).
`CLAUDE.md`/`AGENTS.md` and `docs/blueprint/` remain the authoritative instructions and product
specification; this README now also describes the generated project. The `.claude/` copies of
agents/skills are compatibility material; OpenCode uses `.opencode/`.
