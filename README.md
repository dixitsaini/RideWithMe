# Rider App (KMP)

Map-first riding client, reimplemented in Kotlin Multiplatform with Compose Multiplatform. The existing React Native app remains outside this folder as a behavioral reference and must not be modified from here.

Current status: **Brick 3 — foundation + design system + Koin DI + location foundation + map provider boundary (Google Maps on Android).** Auth, groups, rides, navigation, trips, chat, SOS, and subscriptions do not exist yet. The map is real on Android only — iOS/desktop show honest unavailable states. See `docs/PROJECT_STATUS.md`.

## Project layout

```text
RiderAppKMP/
  androidApp/                 # Android application entry point (AGP com.android.application)
    src/main/kotlin/…/MainActivity.kt, RiderAppApplication.kt   # Koin composition root
    src/main/AndroidManifest.xml, res/   # launcher icon, launch theme, foreground location perms
  composeApp/                 # shared KMP module: Compose UI + domain packages + iOS/desktop entry points
    src/commonMain/kotlin/com/riderapp/app/
      core/common/            # AppError model, AppClock
      core/designsystem/      # semantic tokens, theme, loading/empty/error/offline primitives
      core/logging/           # AppLogger + LogSanitizer (privacy-safe by default)
      core/navigation/        # destinations + app shell NavHost
      di/                     # Koin composition roots (shared modules + startKoinIfAbsent)
      feature/home, shell/    # shell screens (no fake product data)
      feature/location/       # provider-independent location contract + ViewModel + status UI
      feature/map/            # provider-free map contract (D-020): camera/marker/polyline models,
                              # MapPlatformSupport, MapCameraController, MapViewModel, MapSection UI
    src/androidMain/          # fused-location adapter, permission bridge, settings opener, initKoinAndroid;
                              # Google Maps renderer (maps-compose), mappers, dark style res/raw/map_style_dark.json
    src/iosMain/              # MainViewController factory + ComposeApp framework output (unavailable location + map bindings)
    src/desktopMain/          # desktop window entry (dev convenience; unavailable location + map bindings)
    src/commonTest/, androidHostTest/, desktopTest/
  iosApp/                     # Xcode project wrapping the ComposeApp framework (untested until Xcode available)
  docs/                       # blueprint, status, decision log, ADRs (source of truth)
  gradle/libs.versions.toml   # pinned toolchain + dependencies
  secrets.properties.example  # template for the local, git-ignored secrets.properties (Maps API key)
  .github/workflows/ci.yml    # Android build + unit tests + ktlint (activates once Git hosting exists)
```

Module split: `:androidApp` (application entry point) + `:composeApp` (shared KMP code) — the AGP 9+ supported layout (ADR-002, ADR-009). Further `core:*`/`feature:*` splits remain gated on real boundary pressure (ADR-002).

DI: Koin **4.2.2** (plain DSL — no compiler plugin/annotations), one container per platform
started at `RiderAppApplication.onCreate` / desktop `main()` / `MainViewController()` — see
ADR-004 and DECISION_LOG D-017. Location: `feature/location` contract + Android fused adapter
(`play-services-location 21.4.0`), iOS/desktop intentionally unavailable for now (ADR-004).
Map: `feature/map` contract + `mapViewModelModule()` with a per-platform `MapPlatformSupport`
binding (Android reports renderer/key presence; iOS/desktop bind explicit unavailable reasons)
— ADR-010 / D-020.

## Toolchain (pinned)

- JDK **21** (set `JAVA_HOME` to a JDK 21 install; the Compose/KMP toolchain is not validated on newer JDKs)
- Gradle wrapper **9.8.1**
- Kotlin **2.4.21**, Compose Multiplatform **1.12.1**, AGP **9.4.1**
- Android SDK with platform **37** (compileSdk 37, targetSdk 36, minSdk 26)

## Build and verify

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=$HOME/Library/Android/sdk   # or your SDK path

./gradlew :androidApp:assembleDebug            # Android debug APK (androidApp/build/outputs/apk/debug/androidApp-debug.apk)
./gradlew :composeApp:testAndroidHostTest      # Android host-side (JVM) unit tests, incl. commonTest
./gradlew :composeApp:desktopTest              # desktop JVM unit tests
./gradlew ktlintCheck                          # formatting/static style gate
./gradlew :composeApp:run                       # launch the desktop app (dev convenience)
./gradlew :androidApp:installDebug             # install on connected device/emulator
```

iOS: open `iosApp/iosApp.xcodeproj` on a Mac with full Xcode; the Xcode build phase runs
`./gradlew :composeApp:embedAndSignAppleFrameworkForXcode`. iOS has **not** been build-validated yet
(no Xcode on the agent machine that produced Brick 0).

## Google Maps setup (brick 3 — Android)

The Android map is **Google Maps** (`maps-compose 9.0.1`, androidMain only) behind the
provider-free `feature/map` contract (ADR-010, DECISION_LOG D-020/D-021).

- **Without a key everything still builds and tests pass**; the app shows an explicit
  *"Map setup required"* state — never a blank or fake map.
- To see real tiles: copy `secrets.properties.example` → `secrets.properties` (already
  git-ignored), set `MAPS_API_KEY=…`, rebuild. Create the key in Google Cloud Console
  (billing + *Maps SDK for Android* enabled) restricted to Android apps:
  package `com.riderapp.dev` + your debug SHA-1, API restriction *Maps SDK for Android* only.
- **Never commit a key, print it, or log it.** The build passes it only through a manifest
  placeholder; runtime reads presence/non-blankness only. Setup, restrictions, billing notes,
  and troubleshooting: `docs/adr/ADR-010_GOOGLE_MAPS_PROVIDER.md` §4.
- Platform status: Android = real renderer; **iOS** = not wired yet (needs Xcode + the SPM
  GoogleMaps iOS SDK 11.x — ADR-010 §5, unvalidated); **desktop** = honest "not available in
  this build" notice (Google ships no desktop Maps SDK — no substitute provider was added).

## Development identity

Development-only IDs pending owner confirmation (Q-001, ADR-008):
- Android `applicationId`: `com.riderapp.dev`
- iOS `PRODUCT_BUNDLE_IDENTIFIER`: `com.riderapp.dev`
- Display name: "Rider App (dev)" (installs side-by-side with any production app)

No production identity, signing, or store configuration exists yet.

## Privacy rules (enforced in code and review)

Never log raw GPS coordinates, message bodies, access tokens, or secrets.
`core/logging/LogSanitizer` redacts sensitive keys as a last line of defense; call sites must
avoid collecting sensitive values at all. Coordinate-bearing models (`GeoPoint`, `LocationFix`)
redact their own `toString()` (D-019), coordinate ranges are validated at the `GeoPoint`
boundary with static (non-leaking) messages (D-020), and the location/map UIs never render
coordinates — only accuracy, age, and source metadata. The Maps API key is handled per D-021:
untracked `secrets.properties` → manifest placeholder, never printed or persisted.

## Starter-pack provenance

This folder began as the agent starter pack (instructions + blueprint, no generated app).
`CLAUDE.md`/`AGENTS.md` and `docs/blueprint/` remain the authoritative instructions and product
specification; this README now also describes the generated project. The `.claude/` copies of
agents/skills are compatibility material; OpenCode uses `.opencode/`.
