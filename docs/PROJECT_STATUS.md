# Project Status

**Status:** Brick 0 implemented — awaiting owner review  
**Current phase:** P0 — Foundation  
**Current brick:** Brick 0 — KMP foundation and app shell  
**Last verified:** 2026-10-09 (local machine: macOS 15.7, arm64)

## Verified environment
- Repository state: starter pack + new KMP project; **not yet a Git repository** (no `.git`; CI workflow added but inert until `git init` + push)
- JDK: builds run with Homebrew **OpenJDK 21.0.12.1** (`JAVA_HOME` override required; system default JDK 26 is not used)
- Android SDK: `~/Library/Android/sdk` — platforms android-36, android-37.0; build-tools 35.0.0/36.0.0
- Gradle: wrapper **9.8.1** (verified)
- Xcode: **not installed** (only Command Line Tools; `xcodebuild` unavailable) — iOS compile/link blocked locally
- Android device: not connected/verified by agent; owner device testing pending

## Toolchain pins (gradle/libs.versions.toml)
- Kotlin 2.4.21, Compose Multiplatform 1.12.1, Material3 (CMP) 1.12.0-alpha03, AGP 9.4.1, Gradle 9.8.1
- JetBrains navigation-compose 2.9.2, androidx activity-compose 1.13.0, ktlint (CLI/tool) 1.8.0

## Completed
- [x] Workspace instructions and agent workflow verified/preserved
- [x] KMP project generated (official-template layout: `composeApp` + `iosApp`, single Gradle module — see ADR-002)
- [x] Android debug build verified (`:composeApp:assembleDebug` → `composeApp-debug.apk`)
- [ ] App launched on physical device (owner step; see manual steps below)
- [x] Shared design tokens and light/dark theme (`core/designsystem`)
- [x] App shell/navigation (`core/navigation`, Home + ShellInfo destinations)
- [x] Tests and test conventions (19 Android unit tests + 20 desktop JVM tests, all passing; includes review-driven privacy fixes in LogSanitizer/AppError)
- [x] CI baseline added (`.github/workflows/ci.yml`; inactive until repo is under Git)
- [x] iOS prerequisites documented (Xcode missing locally; iosApp Xcode project added but **not executed**)

## In progress
- None (stopped at brick boundary per workflow)

## Blockers / open questions
- **Q-001 (owner):** confirm development app IDs. Currently implemented: Android `applicationId com.riderapp.dev`, iOS `PRODUCT_BUNDLE_IDENTIFIER com.riderapp.dev`, display name "Rider App (dev)" (see ADR-008).
- **D-009 (documented, reversible):** AGP 9 + single-module KMP app requires `android.builtInKotlin=false` + `android.newDsl=false` in gradle.properties; flags are deprecated and removed in AGP 10 — plan migration (split `androidApp` module or adopt `com.android.kotlin.multiplatform.library`) before AGP 10. Configuration also emits obsolete-API warnings (`applicationVariants` etc.) that AGP 10 will remove.
- **Xcode:** not installed on the agent machine; iOS framework link fails with `MissingXcodeException` at `xcrun xcodebuild -version`. iosApp Xcode project exists but has never been opened/built; iOS shared code has never been type-checked for iOS targets. Validate on a Mac with full Xcode (iOS deployment target 15.0).
- **Git:** repository is not version-controlled yet; owner should `git init` (or clone into Git hosting) so CI and review history activate.
- Audit existing backend/Firebase auth, rules, and schema before integration work (unchanged from before).
- The React Native reference app is **not present in this folder** (per starter-pack README it stays outside); no RN files were modified.

## Known limitations (accepted for Brick 0)
- No Compose UI tests yet; `testTag`s on shell screens are hooks for the first feature brick. Loading/Empty/Error/Offline primitives exist but are unused by the shell (intentional — no fake triggers).
- `LocalAppLogger` composition-local is provided but no production call site reads it yet; `PrintAppLogger` prints to stdout with no release-build gating (dev-only by design; wire real sinks in a later brick).
- `sanitizeMessage` redacts quoted and single-token bare values; multiple unquoted words after a sensitive key are only partially redacted. `isSensitiveKey` uses substring matching, so safe keys containing sensitive substrings (e.g. "author") over-redact — acceptable direction of error.
- CMP Material3 pin is `1.12.0-alpha03` (the version CMP 1.12.1 is built against).
- `iosX64` target dropped: CMP 1.12.1 publishes klibs only for `iosArm64`/`iosSimulatorArm64` (verified in published module metadata).
- CI has no macOS/iOS job and only builds the debug variant.

## Manual device acceptance steps (Brick 0)
1. Ensure JDK 21 (`export JAVA_HOME=...`), Android SDK path, then `./gradlew :composeApp:installDebug` with a device connected (or install `composeApp/build/outputs/apk/debug/composeApp-debug.apk`).
2. Launch "Rider App (dev)" — verify it installs side-by-side with any existing rider app.
3. Verify Home shows title + foundation copy and NO fake map/riders/ride state.
4. Tap "About this build" (or the "i" top-bar action) — ShellInfo screen opens; Back returns; system back also returns.
5. Toggle system dark mode — theme switches light/dark without clipped text.
6. Enable screen reader — title and button are focusable and labelled.
7. Rotate device — no crash; layout adapts.

## Next approved action
Owner review of Brick 0 evidence, answer Q-001, then approve Brick 1 (Location + Map foundation per blueprint phase P1).
