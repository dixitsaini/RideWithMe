# Project Status

**Status:** Brick 5 (Groups & Membership Foundation) — build + all test suites verified; **security-rules emulator matrix executed 2026-10-14 (11/11 PASS, 2 rule defects fixed)**; awaiting owner review  
**Current phase:** P0 — Foundation  
**Current brick:** Brick 5 — groups, memberships, single-use invitations, security rules (ADR-012)  
**Last verified:** 2026-10-14 (Firestore security rules emulator matrix **11/11 PASS** via `npm test`; Gradle suite re-run green: ktlint, `:androidApp:assembleDebug`, Android host tests **213**, desktop tests **185**; iOS klib compile 2026-10-13)

## Verified environment (Brick 1 session)
- Repository: Git branch `new-changes`, clean tree at `25c3e14` (Brick 0) before Brick 1 edits
- Machine: **Windows 11 x64** (different from the Brick 0 macOS machine; the app and repo are unchanged, only the agent machine differs)
- JDK: **Temurin OpenJDK 17.0.20.1** (`JAVA_HOME` default on this machine; D-009's JDK 21 pin remains the CI target — Android toolchain targets JVM 17, so 17 works locally)
- Android SDK: `%LOCALAPPDATA%\Android\Sdk` — platforms android-29…android-36 (+android-37 auto-provisioned by AGP for `compileSdk 37`); build-tools 30.0.3/34/35/36
- Gradle wrapper 9.8.1: distribution was **not cached** on this machine and the wrapper's 10 s connect timeout failed on this network; downloaded manually into the wrapper cache and **SHA-256 verified** against `services.gradle.org`'s published checksum. Subsequent builds work normally.
- Xcode/iOS: **not possible on Windows** — iOS targets were not compiled in this session
- Android device: not connected/agent-tested; owner device testing pending

## Toolchain pins (gradle/libs.versions.toml)
- Kotlin 2.4.21, Compose Multiplatform 1.12.1, Material3 (CMP) 1.12.0-alpha03, AGP 9.4.1, Gradle 9.8.1
- JetBrains navigation-compose 2.9.2, androidx activity-compose 1.13.0, ktlint (CLI/tool) 1.8.0
- Brick 2 additions: **Koin 4.2.2** (koin-core / koin-compose / koin-compose-viewmodel — D-017), **play-services-location 21.4.0** (Android only — D-018), kotlinx-coroutines-test 1.10.2 (**commonTest only**, drives suspend state-machine tests)
- Brick 3 additions: **maps-compose 9.0.1** (`com.google.maps.android:maps-compose`, androidMain only — D-020; transitively Maps SDK for Android + maps-utils, no separate `play-services-maps` pin)
- Brick 4 additions (hardened): **Firebase BOM 34.18.0**, **firebase-auth**, **firebase-firestore** (main module artifacts, androidMain only — KTX removed in BoM v34.0.0), **kotlinx-datetime 0.6.1** (pinned via resolution strategy; 0.7.1+ breaks API), **google-services plugin 4.5.0** (conditional apply)

## Brick 1 — what it implements
- **Complete semantic design system** (blueprint 01 §4, 07 §7.2):
  - Colors: added success, live/stale/unavailable freshness roles, elevated surface, outline-variant — light + dark, WCAG-checked (see tests)
  - Extended roles exposed via `LocalAppColorExtras` / `appColorExtras()` (Material3 has no slots for them) — D-013
  - Typography: full role coverage (display, headline, screen/section titles, body, supporting, labels, caption, button) — all in Sp so font scaling is respected
  - Spacing: blueprint scale exactly 4/8/12/16/24/32 dp named by value (`Spacing.S4`…`S32`) + hairline `S2` — D-012
  - Shapes: small/medium/large/pill roles wired into MaterialTheme `Shapes`
- **App shell**:
  - Top bar contract: Home shows title + About action; non-home screens show a real back arrow (plus system Back and an in-content Back on ShellInfo)
  - In-repo `AppIcons` (Info, ArrowBack ImageVectors) — no icon dependency added (D-014)
- **Responsive/accessible layouts**: Home and ShellInfo are scrollable, width-capped (`Size.ContentMaxWidth` 480dp) content columns; UI state primitives likewise (no clipping at large fonts/short windows); `liveRegion` semantics on loading/error announcements
- **Tests**: design-token invariants (exact blueprint scale, touch-target floor, shape ordering); WCAG AA contrast of every text/status pair in **both** themes computed from real token values; light/dark distinctness; destination contracts; (existing logging/error tests untouched)

## Verification evidence (Brick 1, 2026-10-10)
> Task names below are historical: `:composeApp:assembleDebug`/`testDebugUnitTest` ceased to exist after the ADR-009 module split (2026-10-11). Current commands are in the migration evidence section.

Single PowerShell invocation, exit code **0**, `BUILD SUCCESSFUL in 5s`:
```
.\gradlew.bat :composeApp:assembleDebug :composeApp:testDebugUnitTest :composeApp:desktopTest ktlintCheck
```
- `:composeApp:assembleDebug` → `composeApp-debug.apk` built
- `:composeApp:testDebugUnitTest` → **27 tests, 0 failures, 0 errors, 0 skipped** (AppError 4, ThemeContrast 6, DesignTokens 5, LogSanitizer 9, Destinations 3)
- `:composeApp:desktopTest` → **28 tests, 0 failures, 0 errors, 0 skipped** (same 27 + PrintAppLogger 1)
- `ktlintCheck` → passed (all source sets; iOS/native source sets report NO-SOURCE on Windows)
- Not run: iOS compilation (no Xcode), device/emulator rendering

## Verification evidence (logging hardening review, 2026-10-11, same machine/JDK 17)
> Task names below are pre-ADR-009 (recorded as run at the time); see the migration section for current equivalents.

Single PowerShell invocation, exit code **0**, `BUILD SUCCESSFUL`:
```
.\gradlew.bat :composeApp:assembleDebug :composeApp:testDebugUnitTest :composeApp:desktopTest ktlintCheck
```
- `:composeApp:testDebugUnitTest` → **37 tests, 0 failures/errors/skips** (AppError 4, ThemeContrast 6, DesignTokens 5, LogSanitizer **19**, Destinations 3)
- `:composeApp:desktopTest` → **39 tests, 0 failures/errors/skips** (same + PrintAppLogger 2)
- `:composeApp:assembleDebug` → `composeApp-debug.apk` rebuilt (12.7 MB)
- `ktlintCheck` → passed; commonMain/commonTest source sets additionally force-re-run (`--rerun`), exit 0
- Reproduction evidence: before the fix, 5 of the 6 new sanitizer regression tests failed on the unmodified `LogSanitizer` (partial redaction of `Bearer <credential>`, unquoted comma/space coordinate lists, and secrets embedded in param values); all pass after the fix
- Not run: iOS compilation, device/emulator, CI (no CI run performed by the agent)

## Module structure (ADR-009, log D-016, 2026-10-11)
- `:androidApp` — Android application entry point (`com.android.application`, AGP 9 **built-in Kotlin**, no `kotlin-android` plugin): `MainActivity`, manifest, launcher/theme res, `applicationId com.riderapp.dev`, version/packaging config; depends on `:composeApp`.
- `:composeApp` — shared KMP module (KMP plugin + `com.android.kotlin.multiplatform.library`): common UI/domain/tests, iOS framework `ComposeApp` (static, unchanged), desktop target. Android config in `kotlin { android { … } }`, namespace `com.riderapp.app.shared`.
- Removed: `android.builtInKotlin=false` + `android.newDsl=false` from `gradle.properties` (they existed only for the single-module layout). No version pins changed.

## Verification evidence (AGP 9 module migration, 2026-10-11, same machine/JDK 17)
- `.\gradlew.bat projects` → exit **0**; projects `:androidApp`, `:composeApp`
- `.\gradlew.bat :composeApp:tasks --all` → exit **0**; discovered real tasks (old `testDebugUnitTest` no longer exists)
- `.\gradlew.bat :androidApp:assembleDebug` → exit **0**, `BUILD SUCCESSFUL in 1m 24s`; APK `androidApp/build/outputs/apk/debug/androidApp-debug.apk` (12.7 MB); merged manifest verified: package `com.riderapp.dev`, label "Rider App (dev)", `com.riderapp.app.MainActivity` launcher
- `.\gradlew.bat :composeApp:testAndroidHostTest :composeApp:desktopTest ktlintCheck` → exit **0**:
  - `testAndroidHostTest` → **37 tests, 0 failures/errors/skips** (commonTest on the Android host target: AppError 4, ThemeContrast 6, DesignTokens 5, LogSanitizer 19, Destinations 3)
  - `desktopTest` → **39 tests, 0 failures/errors/skips** (37 + PrintAppLogger 2)
  - `ktlintCheck` → passed (now also covers `androidApp` + `composeApp` kotlin-script source sets)
- `.\\gradlew.bat clean` → exit **0**; then `.\\gradlew.bat :androidApp:assembleDebug :composeApp:testAndroidHostTest :composeApp:desktopTest ktlintCheck` from clean state → exit **0**, `BUILD SUCCESSFUL` (no stale-state dependence; build cache active)
- `.\\gradlew.bat :composeApp:testAndroidHostTest :composeApp:desktopTest --rerun` → exit **0**, fresh test execution: **76 tests total** (37 Android host + 39 desktop), 0 failures/errors/skips; `test-results/` contains only `testAndroidHostTest` + `desktopTest` (stale `testDebugUnitTest` results removed by clean)
- Not run: iOS compilation (no Xcode), device/emulator, CI
- Note: pre-migration `composeApp/build` outputs were removed by `clean`; the live APK path is under `androidApp/`

## Brick 2 — what it implements (ADR-004, log D-017/D-018/D-019)
- **Koin 4.2.2 DI (D-017):** single container per platform started at documented composition roots — `androidApp`'s `RiderAppApplication.onCreate` (new `Application` class, registered in the manifest), desktop `main()`, iOS `MainViewController()` (all guarded by `startKoinIfAbsent`). Shared modules `commonAppModule(logger)` + `locationViewModelModule()` in commonMain; platform modules bind `LocationProvider`/`SettingsOpener`/`AppClock`. Constructor injection; `LocationViewModel` via `viewModelOf`/`koinViewModel()` (factory, navigation-scoped); plain DSL only — no Koin compiler plugin, annotations, or `koin-android`. `App()` now resolves the logger from Koin (`koinInject`), replacing the old parameter.
- **Location contract (commonMain, `feature/location`):** `LocationProvider` (permission status, explicit foreground request, services status, current fix, last-known fix) + models with **separated states** — `PermissionStatus` (incl. Precise/Approximate and `NotSupported`), `LocationServicesStatus`, `LocationResult`/`LocationError`, `LocationFix` (accuracy, timestamp, source, `FixRecency`). `SettingsOpener` for Settings recovery. `UnavailableLocationProvider`/`UnavailableSettingsOpener` give iOS and desktop an honest "not implemented" binding — no fake coordinates or grants.
- **Android adapter (`androidMain`):** fused location provider (`play-services-location 21.4.0`) — on-demand single fixes, 10 s current-fix timeout (distinguishes timeout vs completed-no-fix), last-known only as `LastKnown` with original timestamp, permission re-checked inside every fix path (revocation-safe), Play-services failures → `ProviderFailure(exception class name)`. `AndroidPermissionRequester` owns the Activity-Result permission bridge (attached from `MainActivity.onCreate`, `WeakReference` to the activity; denial → `Denied`, repeat denial without rationale → `DeniedForever`). `AndroidSettingsOpener` opens app/location settings and returns `false` on failure. Pure decision logic extracted to `AndroidLocationMappers` and unit-tested on the host.
- **UI (`LocationStatusSection` on Home):** all brick-2 §5 states as explicit `LocationUiState` values — checking, education (before any prompt), requesting, denied (ask-again), blocked (open app settings), services disabled (open location settings + check again), ready (precise/approximate label), retrieving, current (accuracy + age + source, **no coordinates**), stale last-known (labeled), unavailable, recoverable error (retry), platform-not-implemented. Status text is a polite live region; actions are labeled buttons at the design-system touch floor; layout is scrollable/width-capped. Opening Home reads permission/services status only — **no acquisition, tracking, ride, or navigation state starts implicitly**.
- **Privacy (D-019):** `GeoPoint.toString()` renders `GeoPoint(<redacted>)` and `LocationFix` inherits it; UI shows metadata only; no coordinates in any log path (only typed errors + exception class names). Manifest declares foreground `ACCESS_COARSE_LOCATION` + `ACCESS_FINE_LOCATION` only — **no `ACCESS_BACKGROUND_LOCATION`**, no background service, no location history/storage.
- **Lifecycle/background investigation:** recorded in ADR-004 §6 (foreground/background, revocation, services toggling, process death, battery/sampling implications, what future background recording would need) — nothing activated; policy deferred to Q-007.

## Verification evidence (Brick 2, 2026-10-11, same machine/JDK 17)
- `.\gradlew.bat :androidApp:assembleDebug` → exit **0**, `BUILD SUCCESSFUL in 47s`; APK `androidApp/build/outputs/apk/debug/androidApp-debug.apk` (**14,664,354 bytes**; larger than brick 1's 12.7 MB because Play services + Koin are now linked)
- `.\gradlew.bat :composeApp:testAndroidHostTest :composeApp:desktopTest` → exit **0** (first full run after the feature landed)
- `.\gradlew.bat ktlintCheck` → exit **1** initially (import-ordering + when-entry-bracing violations in the new androidMain files; one dangling-KDoc in commonMain), `ktlintFormat` applied to the affected files, then **exit 0**
- `.\gradlew.bat :androidApp:assembleDebug :composeApp:testAndroidHostTest :composeApp:desktopTest --rerun` → exit **0**, fresh execution: **Android host 73 tests / 0 failures** (AppError 4, ThemeContrast 6, DesignTokens 5, LogSanitizer 19, Destinations 3, **AppModules 2, FixAgeFormat 4, LocationPrivacy 4, LocationViewModel 19, AndroidLocationMappers 7**) and **desktop 68 tests / 0 failures** (same, minus AndroidLocationMappers 7, plus PrintAppLogger 2)
- Merged manifest verified: `package="com.riderapp.dev"`, label `"Rider App (dev)"`, `android:name="com.riderapp.app.RiderAppApplication"`, `MainActivity` launcher intact, only `ACCESS_COARSE_LOCATION`/`ACCESS_FINE_LOCATION` (+ the framework's own `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`)
- Not run: iOS compilation (no Xcode), device/emulator (permission dialog and real fixes unverified — owner steps below), CI (workflow not executed by the agent)

## Brick 3 — what it implements (ADR-010, log D-020/D-021, Q-002 update)
- **Google Maps as owner-selected initial provider (D-020):** `maps-compose 9.0.1` pinned in the catalog, wired into `:composeApp` **androidMain only** (it can never enter commonMain/desktop/iOS compilations). No new Gradle module — the boundary is the `com.riderapp.app.feature.map` package inside `:composeApp` (D-010 preserved).
- **Provider-free shared contract (commonMain `feature/map`):** `MapCameraPosition` (target + zoom + bearing + tilt, range-validated, `toString()` redacts the target, `NEUTRAL_WORLD` void default), `MapMarker`/`MapPolyline` (typed render inputs, non-blank ids, non-empty geometry, redacted `toString()`), `MapStyle` + single `mapStyleFor(isDarkTheme)` mapping, `MapCameraMoveReason`, `MapCapabilities`, `MapPlatformSupport` (renderer availability + **presence-only** configuration check), `MapCameraController` (`suspend moveTo`, buffered pre-load, inert after disposal). No Google SDK type (`LatLng`, `CameraPositionState`, `GoogleMap`, `GMSMapView`) appears in shared code — enforced by compilation.
- **Coordinate validation added at the one boundary (D-019/D-020):** `GeoPoint` now `require`s finite lat ∈ [-90,90], lon ∈ [-180,180] with **static messages** (an exception string can never carry coordinate values). Verified asymmetry: Google's `LatLng` clamps out-of-range latitude instead of throwing — our contract stays stricter so bad data fails fast before the SDK silently renders elsewhere.
- **`MapViewModel` (all decision logic, unit-tested):** startup reads only `MapPlatformSupport` → `CheckingSetup` / `SetupRequired` (missing/placeholder API key, explicit setup copy) / `PlatformUnavailable(reason)` / `Ready(capabilities)` — **opening the map never reads permission, requests a fix, starts tracking, or creates ride/navigation state**. Recenter state machine reuses the Brick 2 `LocationProvider`/`SettingsOpener` (services → inline permission education → system prompt → one-shot fix): current fix → `Centered(accuracy, age, Current)`; timeout/no-fix → stale last-known fallback labeled `LastKnown`; both failing → typed `NoFix` with retry and **camera untouched**. User gesture during an in-flight recenter suppresses the pending camera move (manual control wins) and clears any "centered" claim; gestures alone never touch the location provider. One-shot only — no continuous follow claims.
- **Android renderer (`expect PlatformMapRenderer` android actual):** genuine `GoogleMap` with full-bleed pan/zoom/rotate/tilt gestures, camera commands mapped 1:1 through `AndroidMapMappers`, `onMapLoaded` readiness with buffered-command flush, markers/polylines keyed from typed inputs (**zero fabricated demo content** — this brick ships none), neutral-world initial camera, **SDK location layer and my-location button disabled**, zoom-controls/map-toolbar overlays off, camera-move reasons edge-triggered from `CameraPositionState` state (maps-compose 9.x has no `GoogleMap` callback). Dark theme applies bundled `res/raw/map_style_dark.json` (subdued night style, label contrast checked); light keeps provider default; style-load failure degrades to default style — never a fake map.
- **API keys (D-021):** untracked root `secrets.properties` (git-ignored since Brick 0) → `manifestPlaceholders["MAPS_API_KEY"]` → `com.google.android.geo.API_KEY` meta-data; empty default = deterministic build/tests with no key. Runtime check reads presence/non-blankness only (blank or untouched `YOUR_…` template → explicit "Map setup required" state, never a blank/fake map); the value is never hardcoded, printed, logged, or persisted. Tracked `secrets.properties.example` documents setup + Android key restriction (`com.riderapp.dev` + SHA-1, Maps SDK for Android only). No Google Cloud/billing changes made on the owner's behalf.
- **Home integration (blueprint 04 §7.2):** map-first split layout — `MapSection` fills the primary area (weight 1.4 vs 1), 48dp recenter control bottom-end with content description, fixed-height status strip **below** the map (polite live region; never obscures the map); title/location card/About remain in the width-capped scrollable info column. Explicit non-goals held: no destination search, no group/ride markers, no route polylines, no inert buttons, no misleading live/offline states.
- **Platform honesty:** iOS actual + Koin binding = explicit "not implemented" state (SPM GoogleMaps iOS 11.x plan + Xcode blocker + smallest follow-up in ADR-010 §5); desktop binds `UnavailableMapPlatformSupport` ("Google Maps isn't available for the desktop target") — neither claims rendering, neither substitutes another provider.

## Verification evidence (Brick 3, 2026-10-11, same machine/JDK 17)
- `.\gradlew :androidApp:assembleDebug` → exit **0**, `BUILD SUCCESSFUL`; APK `androidApp/build/outputs/apk/debug/androidApp-debug.apk` (**15,108,591 bytes**; +444 KB vs brick 2 — maps-compose + Maps SDK)
- Merged manifest verified: `package="com.riderapp.dev"`, label `"Rider App (dev)"`, `RiderAppApplication` intact, `com.google.android.geo.API_KEY` present with **empty value** (no local `secrets.properties`), only `INTERNET`/`ACCESS_NETWORK_STATE` added by the Maps SDK (required), **no** `ACCESS_BACKGROUND_LOCATION`, no other permission changes
- `.\gradlew :composeApp:testAndroidHostTest :composeApp:desktopTest` → exit **0**
- `.\gradlew ktlintFormat` then `ktlintCheck` → exit **0** (initial failures: one dangling KDoc in the new `MapModels.kt`, chained-call newline in `AndroidMapMappers.kt`, Kotlin-DSL `java.util.Properties` shadowing in `:androidApp` — all fixed; format touched only Brick 3 files)
- `.\gradlew :composeApp:run --dry-run` → exit **0**
- Fresh combined run `.\gradlew :androidApp:assembleDebug :composeApp:testAndroidHostTest :composeApp:desktopTest ktlintCheck --rerun-tasks` → exit **0**, `BUILD SUCCESSFUL in 50s` with all four tasks re-executed: **Android host 117 tests / 0 failures** (pre-Brick-3 73 + AppModules **3**, AndroidMapMappers **6**, MapModels **10**, MapViewModel **21**, RecenterStatusFormat **6**) and **desktop 106 tests / 0 failures** (pre-Brick-3 68 + AppModules 3, MapModels 10, MapViewModel 21, RecenterStatusFormat 6). No existing test was weakened; all Brick 0–2 suites unchanged in count.
- Test content: fakes only — no live GPS, no API key, no network. Covers coordinate validation + redaction, setup gating (no location touch on start), recenter success/stale-fallback/typed-failures/permission-education ordering, camera buffering until renderer-ready, gesture ownership, in-flight guard, DI bindings, provider-boundary mapping (Android host).
- Not run: iOS compilation (no Xcode), device/emulator (real tiles, gestures, recenter unverified — owner steps below), CI (workflow not executed by the agent), Google Cloud/billing (owner's action).

## Brick 4 — what it implements (ADR-011, log D-022/D-023/D-024, hardened 2026-10-12, Android verification 2026-10-13)
- **Firebase Authentication (Email/Password) + Firestore User Profiles**: `firebase-auth` + `firebase-firestore` (main module artifacts) via BOM 34.18.0 in androidMain only. Domain contracts (`AuthRepository`, `UserProfileRepository`) in commonMain with platform implementations.
- **Domain models**: `User` (uid, email, displayName, emailVerified, timestamps), `AuthState` (SignedOut/Restoring/SignedIn/Loading/Error), `AuthError` (sealed Exception hierarchy with user-safe messages), `UserProfile` (uid, displayName, createdAt/updatedAt).
- **Authentication use cases**: `AuthUseCases` (register, signIn, signOut, sendPasswordResetEmail, sendEmailVerification, reloadCurrentUser, updateDisplayName) + `ProfileUseCases` (observe/create/get/update profile) with input validation (email regex, password ≥6 chars, displayName 1-50 chars).
- **AuthViewModel**: StateFlow-based UI state (`authState`, `formError`, `isLoading`, `loadingMessage`) with suspend action methods; prevents duplicate submissions; maps `AuthError`/`AppError` to user-safe messages.
- **Authentication screens (expect/actual)**: `SignInScreen`, `RegisterScreen`, `ResetPasswordScreen`, `EmailVerificationScreen` with Material3 UI, inline validation, loading states, error handling, Material Design icons via text fallbacks (no icon dependency).
- **Navigation integration**: Destinations `SignIn`, `Register`, `ResetPassword`, `EmailVerification` added to `Destinations.kt`; `RiderAppNavHost` routes auth screens with `popUpTo(Home)` on successful sign-in/register to clear back stack.
- **Koin DI bindings**: `authModule(logger)` provides `AuthUseCases`, `ProfileUseCases`, `AuthViewModel`; android platform module binds `FirebaseAuthRepository`, `FirebaseUserProfileRepository`; desktop/ios bind honest unavailable implementations.
- **Firebase configuration strategy**: `google-services.json` (Android, git-ignored) + `GoogleService-Info.plist` (iOS, git-ignored) with tracked example templates; build succeeds without config showing honest unavailable state; google-services plugin applied conditionally only when `google-services.json` exists.
- **Firestore security rules**: Default deny; user profiles allow create/read/update own document only with field validation; delete denied; all other paths denied.
- **Platform honesty**: Android = full Firebase implementation; Desktop/iOS = honest unavailable state with placeholder UI explaining Firebase not available on this platform.
- **Dependencies (hardened)**: Firebase BOM 34.18.0 applied as a `platform(...)` dependency — **firebase-auth**/**firebase-firestore** carry **no explicit versions** (BoM resolves 24.2.0 / 26.6.0; main module artifacts only, androidMain only — KTX removed in BoM v34.0.0), **kotlinx-datetime 0.6.1** (pinned via resolution strategy; 0.7.1+ breaks API), **google-services plugin 4.5.0** (conditional apply, plugin now on the root build classpath).

## Verification evidence (Brick 4 hardened, 2026-10-12, same machine/JDK 17)
- `.\gradlew :composeApp:compileKotlinDesktop` → exit **0**, `BUILD SUCCESSFUL`; desktop compilation succeeds with honest unavailable auth implementations.
- `.\gradlew :composeApp:desktopTest` → exit **0**, `BUILD SUCCESSFUL`; **132/132 tests pass** (1 pre-existing email validation test fixed; email regex now requires dot in domain).
- `.\gradlew :composeApp:ktlintCheck` → exit **0**; all source sets pass ktlint formatting (after auto-format).
- `.\gradlew :composeApp:compileKotlinDesktop :composeApp:desktopTest :composeApp:ktlintCheck` → exit **0**; full verification suite passes.
- **Dependency hardening verified**: Firebase BoM 34.18.0, firebase-auth/firestore main modules, kotlinx-datetime pinned to 0.6.1 via resolution strategy, google-services plugin 4.5.0 conditional apply.
- Not run: Android host tests (no Android SDK on this machine), iOS compilation (no Xcode), device/emulator.

## Android Verification (2026-10-13, macOS, Gradle 9.8.1, JDK 26, Android SDK 37, AGP 9.4.1, CMP 1.12.1)

Full report: `docs/VERIFICATION_RESULTS_BRICK4.md`.

| Check | Command | Result |
|---|---|---|
| Android debug assembly | `./gradlew :androidApp:assembleDebug` | ✅ `BUILD SUCCESSFUL` → `androidApp-debug.apk` (20,780,920 bytes) |
| Android KMP compile | `./gradlew :composeApp:compileAndroidMain` | ✅ `BUILD SUCCESSFUL` |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest` | ✅ **143 tests, 0 failures** (19 classes) |
| Desktop compile + tests | `./gradlew :composeApp:compileKotlinDesktop :composeApp:desktopTest` | ✅ **132 tests, 0 failures** (18 classes) |
| iOS klib compile | `./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64` | ✅ `BUILD SUCCESSFUL` |
| Formatting | `./gradlew ktlintCheck` | ✅ all source sets (ktlint 1.8.0, `ktlint_official`) |

### Proven root cause (previous "Compose Multiplatform API conflict" report was wrong)
The failure was a **source-level defect**: the auth screens passed a named argument `isEnabled` to `androidx.compose.material3.OutlinedTextField` (7 call sites across `SignInScreen`/`RegisterScreen`/`ResetPasswordScreen`). The parameter is `enabled`. Overload resolution failed with `NONE_APPLICABLE`, and Kotlin printed the `TextFieldValue` candidate as collateral — which was misread as an API mismatch.

Dependency evidence: `org.jetbrains.compose.material3:material3-android:1.12.0-alpha03` ships an **empty** `classes.jar` (24 bytes, metadata only) and delegates entirely to `androidx.compose.material3:material3:1.5.0-alpha22`, whose `OutlinedTextFieldKt` exposes `String`, `TextFieldValue` **and** `TextFieldState` overloads — all with `enabled`. No duplicate classes, no version conflict, no shadowing, no toolchain change needed.

### Fix applied
- `isEnabled` → `enabled` (7 call sites); removed a duplicate `isPasswordVisible` declaration in `SignInScreen.android.kt`.
- **Restored functionality** that had been stripped while chasing the misdiagnosis: `PasswordVisualTransformation()` masking, the password visibility toggle (48dp `IconButton` with `contentDescription`, text-fallback glyph per brick 4's no-icon-dependency convention), `KeyboardOptions`/`KeyboardActions` with `FocusRequester` field progression and IME submission guarded by `canSubmit`, `Modifier.size(20.dp)` in-button progress indicator.
- Moved `UnavailableAuthRepository`/`UnavailableUserProfileRepository` from duplicated `desktopMain`+`iosMain` files into `commonMain` (matches the existing `UnavailableLocationProvider`/`UnavailableMapPlatformSupport` pattern) so `commonTest` compiles on every target — this was a second, independent failure that only appeared once Android host tests could run.
- Fixed `AuthScreens.ios.kt`: illegal default arguments on `actual` functions, missing `fillMaxWidth` import.
- Firebase BoM applied as `platform(...)`; explicit `firebase-auth`/`firebase-firestore` versions removed (BoM 34.18.0 manages 24.2.0 / 26.6.0 — the old 23.1.0 / 25.1.0 pins were stale). Unused `androidx-compose-*` catalog entries from the earlier workaround removed.
- Google-services plugin alias added to the root build classpath so Scenario B's conditional `apply` can resolve (it previously would have failed on first use).

### Scenarios
- **Scenario A (no Firebase config)**: ✅ build succeeds without `google-services.json`; honest unavailable state; no fabricated credentials.
- **Scenario B (valid Firebase config)**: ⚠️ compile path verified only; needs an owner-provided `google-services.json` for `com.riderapp.dev`. Not runtime-verified.
- **Live Firebase Auth/Firestore**: ❌ not tested (requires Scenario B + device/emulator).
- **Firestore security rules**: ✅ present in `firestore.rules`, not deployed.

## Brick 5 — what it implements (ADR-012, log D-031…D-037)
- **Domain (commonMain):** `feature/groups/domain` — models + `GroupError.toUserMessage()`, `GroupRepository`/`InvitationRepository` contracts, pure `GroupPolicy` (invite/leave/redemption decisions), `InvitationCodes` (normalize / derive / generate with injected randomness), `GroupUseCases` (9 operations: signed-in gate → policy pre-check → repository → privacy-safe logging; **codes are never logged**).
- **Schema + rules:** `groups` (immutable), `members` (write-once; existence == membership; owner delete denied), `invitations` (code = document ID, `PENDING/ACCEPTED/REVOKED` persisted, `EXPIRED` derived, 7-day TTL). `firestore.rules` keeps default-deny + Brick 4's `users` block untouched; member-create has branch A (founding owner) and branch B (invited member, coupled to the invitation flip via `get()`/`getAfter()` for single-use redemption). **Rules are written and statically budget-checked (≤10/20 access calls) but not executed** — emulator gap, D-035 / VERIFICATION §4.
- **Android data layer:** explicit map encoding (`GroupFirestoreMaps` — primitives + `Timestamp` only, no POJO/reflection), `FirebaseGroupRepository` (one-batch create, membership queries, counts derived — never stored), `FirebaseInvitationRepository` (redeem/revoke transactions with pre-check outside the tx), `SecureRandomSource`.
- **Shared UI:** `GroupsScreen`, `CreateOrJoinGroupScreen`, `GroupDetailsScreen` + `GroupsViewModel`/`CreateOrJoinViewModel`/`GroupDetailsViewModel` — shared commonMain (deliberate deviation from brick 4's expect/actual, D-034); the platform gap renders as `GroupError.PlatformUnavailable(reason)`; sign-in from a group screen returns to its origin; Home gains a Groups button.
- **Navigation/DI:** routes `groups`, `create-or-join-group`, `group-details/{groupId}`; one `groupsModule(logger)` added to all three existing Koin containers; desktop/iOS bind honest `Unavailable*` repositories with per-platform reason constants. **No new dependencies.**
- **Tests:** +53 shared (`GroupModelsTest` 17, `GroupUseCasesTest` 24, `InvitationCodesTest` 9, `AppModulesTest` +1, `DestinationsTest` +2), +17 Android host (`GroupFirestoreMapsTest` incl. D-015 privacy regression).

## Verification evidence (Brick 5, 2026-10-13, macOS, Gradle 9.8.1, JDK 26, Android SDK 37, AGP 9.4.1)

Full report: `docs/VERIFICATION_RESULTS_BRICK5.md`.

| Check | Command | Result |
|---|---|---|
| Formatting | `./gradlew ktlintFormat` then `./gradlew ktlintCheck` | ✅ `BUILD SUCCESSFUL` (13 files reformatted, then suite re-run green) |
| Android debug assembly | `./gradlew :androidApp:assembleDebug` | ✅ `BUILD SUCCESSFUL` |
| Android KMP compile | `./gradlew :composeApp:compileAndroidMain` | ✅ `BUILD SUCCESSFUL` |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest` | ✅ **213 tests, 0 failures** (23 classes; brick 4 baseline 143 → +70) |
| Desktop compile + tests | `./gradlew :composeApp:desktopTest` | ✅ **185 tests, 0 failures** (21 classes; brick 4 baseline 132 → +53) |
| iOS klib compile | `./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64` | ✅ `BUILD SUCCESSFUL` |
| Firestore security rules (emulator) | `npm test` (→ `firebase emulators:exec --only firestore --project demo-rider-rules-test "node --test firestore-rules-tests/rules.test.js"`) | ✅ **11/11 cases PASS, exit 0** (2026-10-14) — two rule defects found & fixed first (non-compiling path syntax; missing `joinedViaCode == code` redeem check); matrix + evidence in `docs/VERIFICATION_RESULTS_BRICK5.md` §4 |
| Live Firebase (Scenario B) / iOS run | — | ⚠️ Unchanged: needs owner `google-services.json` / Xcode |

Test-config change: `composeApp` now sets `isReturnDefaultValues = true` for Android host tests (D-036) — Firestore's `FirebaseFirestoreException$Code` static-init calls `android.util.SparseArray.get`, which the JVM android.jar stub otherwise rejects.

## Reused from Brick 0/1 (unchanged behavior)
- `App.kt` root + `LocalAppLogger`; `Main.kt`/`MainViewController` entry points; `MainActivity` (edge-to-edge, now in `:androidApp`)
- Navigation structure (`Destination`, NavHost wiring, testTag hooks), Home + ShellInfo flows, `AppError`, `AppLogger`/`LogSanitizer`; iOS framework wiring in `iosApp` (unchanged task/paths)

## Completed
- [x] Workspace instructions and agent workflow verified/preserved
- [x] KMP project (official-template layout: `composeApp` + `iosApp`; ADR-002)
- [x] Android debug build verified on Windows (`:androidApp:assembleDebug` → `androidApp-debug.apk`)
- [x] AGP 9 module migration (ADR-009): `:androidApp` + `:composeApp`, compatibility flags removed
- [ ] App launched on physical device (owner step; see manual steps below)
- [x] Brick 1: complete semantic design tokens, full typography, shapes, extended colors
- [x] Brick 1: shell top-bar/back contract, responsive + accessible Home/ShellInfo
- [x] Brick 1: token/theme contrast tests (WCAG AA), updated design-token tests
- [x] Brick 2: Koin 4.2.2 DI with single containers per platform + registration/resolution tests
- [x] Brick 2: provider-independent location contract (permission/services/current/last-known separated)
- [x] Brick 2: Android fused-location adapter with timeout, denial/blocked/services/error states, Settings recovery
- [x] Brick 2: location education + status UI on Home (13 explicit states, no coordinates shown)
- [x] Brick 2: coordinate-redaction privacy tests; lifecycle/background investigation documented (ADR-004 §6)
- [x] Brick 3: map provider boundary — provider-free `feature/map` contract, `MapPlatformSupport`/`MapCameraController`/`MapViewModel`, coordinate range validation + redaction tests
- [x] Brick 3: Google Maps Android renderer (maps-compose 9.0.1) — real map, gestures, camera commands, typed marker/polyline capability with zero demo data, dark-style JSON, honest setup-required state (D-020/D-021, ADR-010)
- [x] Brick 3: map-first Home layout + explicit recenter reusing the Brick 2 location contract (stale labeled, gestures never acquire location, no continuous follow)
- [x] Brick 3: API-key pipeline via untracked `secrets.properties` + tracked example (deterministic keyless build; no key printed anywhere)
- [ ] iOS build (no Xcode on any agent machine so far)
- [ ] Location flow accepted on a physical device (owner step; see manual steps below)
- [ ] Map accepted on a physical device (owner step; see Brick 3 manual steps below)
- [ ] Google Maps API key configured by the owner (see `secrets.properties.example` + ADR-010 §4)
- [x] Brick 4: Firebase dependency config (BoM 34.18.0 as platform dependency; no explicit library versions)
- [x] Brick 4: Auth domain contracts, use cases, ViewModel, navigation
- [x] Brick 4: Desktop compilation, tests (132 pass), ktlint
- [x] Brick 4: FirebaseAuthRepository compilation fixes, ktlint compliance
- [x] Brick 4: Android debug build (`:androidApp:assembleDebug` → `androidApp-debug.apk`)
- [x] Brick 4: Android KMP compilation (`:composeApp:compileAndroidMain`)
- [x] Brick 4: Android host tests (143 pass)
- [x] Brick 4: iOS klib compilation (`compileKotlinIosArm64` + `compileKotlinIosSimulatorArm64`)
- [ ] Brick 4: iOS app link/run (no Xcode — CommandLineTools only)
- [ ] Brick 4: Scenario B runtime verification (owner must supply `google-services.json`)
- [ ] Brick 4: Live Firebase Auth/Firestore integration test
- [ ] iOS build (no Xcode on any agent machine so far)
- [ ] Location flow accepted on a physical device (owner step; see manual steps below)
- [ ] Map accepted on a physical device (owner step; see Brick 3 manual steps below)
- [ ] Google Maps API key configured by the owner (see `secrets.properties.example` + ADR-010 §4)
- [x] Brick 5: group/membership/invitation domain, policy, use cases, ViewModels, shared screens, navigation, DI
- [x] Brick 5: Android Firestore repositories (batch/transaction), explicit map encoding, SecureRandom code minting
- [x] Brick 5: security rules for groups/members/invitations written (default-deny preserved; Brick 4 rules untouched)
- [x] Brick 5: tests — 185 desktop / 213 Android host, 0 failures; ktlint green; iOS klib compiles; D-015 privacy audit
- [x] Brick 5: security-rules emulator matrix — **executed 2026-10-14, 11/11 PASS** (`npm test`; harness in `firestore-rules-tests/`, demo-only project id, nothing deployed; 2 defects found & fixed, regression-pinned)
- [ ] Brick 5: Scenario B live create/join/leave (needs owner `google-services.json`)
- [ ] Brick 5: device acceptance (manual steps below)
- [ ] Brick 5: iOS runtime (no Xcode)

## In progress
- None (stopped at brick boundary per workflow)

## Blockers / open questions
- **Q-001 (owner):** confirm development app IDs (`com.riderapp.dev`, "Rider App (dev)") per ADR-008.
- **Q-002 → partially resolved (brick 3):** Google Maps selected as the initial provider per the owner's Brick 3 prompt (ADR-010, D-020/D-021). **Still owner/open:** iOS renderer integration (Xcode + SPM wiring + device verification, Q-004 blocker), and configuring the actual Maps API key + key restrictions + billing (`secrets.properties`, ADR-010 §4).
- **D-009 → Q-006:** ~~AGP 9 compatibility flags~~ **Resolved 2026-10-11** — module migration executed per ADR-009/log D-016; `android.builtInKotlin=false` and `android.newDsl=false` removed from `gradle.properties`. No AGP 10 deadline pressure remains.
- **Q-007 (owner, new):** background location execution policy (background permission vs foreground service, sampling, buffering) — deliberately deferred at brick 2; investigation in ADR-004 §6. Required before any background recording work (brick 5/7).
- ~~**Brick 4 Android build blocker**~~ **Resolved 2026-10-13** — it was a wrong named argument (`isEnabled` instead of `enabled`) in the Android auth screens, not a Compose Multiplatform/AndroidX API conflict. Android build, Android host tests (143), desktop tests (132), iOS klib compile and ktlint all pass. Evidence: `docs/VERIFICATION_RESULTS_BRICK4.md`.
- **Brick 4 remaining limitations:** Scenario B (real `google-services.json`) and live Firebase are unverified pending an owner-supplied config; iOS cannot be linked/run without Xcode; `ResetPasswordScreen.onResetSent` is never invoked (pre-existing — no "reset sent" confirmation state exists yet).
- **Brick 5 remaining limitations:** ~~`firestore.rules` groups block reviewed but never executed~~ **executed on the emulator 2026-10-14 (11/11 PASS)** — remaining gaps are live Firebase (`google-services.json`-blocked Scenario B) and device/iOS runs; deliberate scope cuts unchanged — owner cannot leave own group, no rename/dissolve, open-code invites only, no invitation cleanup; the 7-day TTL is client policy (rules enforce `expiresAt > createdAt` and `request.time ≤ expiresAt`).
- **JDK note:** D-009 pins JDK 21 (CI uses 21); this session verified with JDK 17 (JVM target is 17). Both are expected to work; CI remains the JDK 21 gate.
- **Xcode:** iOS **klib compilation now verified** (2026-10-13, `compileKotlinIosArm64` + `compileKotlinIosSimulatorArm64`), but the iOS app cannot be linked or run — this machine has Apple CommandLineTools only, no Xcode (deployment target 15.0).
- **Gradle on new machines:** if the wrapper distribution is not cached and the network is slow, increase the wrapper `networkTimeout` or pre-seed `~/.gradle/wrapper/dists` (documented in the Brick 1 report).
- Audit existing backend/Firebase auth, rules, and schema before integration work (unchanged).
- The React Native reference app is **not present in this folder**; no RN files were modified.

## Known limitations (accepted for bricks 1–2)
- No Compose UI tests yet: `ui-test` infrastructure is not in the dependency graph; adding it is a dependency decision for the owner (state-primitive, navigation, and location state-machine behavior are covered by unit/contract tests instead).
- `OfflineNotice` remains intentionally inert (no connectivity source exists; no fake offline triggers).
- `LocalAppLogger` composition-local still has no production reader. `PrintAppLogger` prints to stdout (→ logcat on Android) ungated; acceptable only because everything it prints is sanitized (DECISION_LOG D-015) and the build is dev-only (`com.riderapp.dev`). **No release-gated logger exists** — the owner must approve a release logging policy (no-op or non-sensitive remote sink) before any release build; never reuse `PrintAppLogger` there.
- `sanitizeMessage` partial-redaction caveats from Brick 0 were **fixed in the 2026-10-11 hardening review** (`Bearer <credential>`, unquoted coordinate lists, secrets smuggled into param values); remaining accepted limitations of the heuristic sanitizer are documented in DECISION_LOG **D-015** — it cannot detect secrets that are not preceded by a sensitive key, which is why structured params and "never interpolate secrets into messages" are the binding rules.
- No feature code calls `AppLogger` yet, so an on-device logcat check currently shows no app log lines at all (no fake logging was added for the review).
- CMP Material3 pin remains `1.12.0-alpha03`; `iosX64` target intentionally absent (CMP 1.12.1 publishes klibs only for `iosArm64`/`iosSimulatorArm64`).
- CI has no macOS/iOS job and only builds the debug variant.
- Window-size/font-scale checks were done by code construction + unit tests, not by rendering at multiple emulator sizes (no device/emulator available to the agent).
- `:composeApp` (shared) is single-variant under the Android-KMP library plugin: no build types/product flavors and no `BuildConfig` inside the shared module (ADR-009). App-level variants still live in `:androidApp`.
- **Brick 2:** iOS and desktop location are honest `UnavailableLocationProvider` bindings ("not implemented" state in the card) — the iOS Core Location plan is documented (ADR-004 §5) but **not compiled or tested**; nothing about iOS location behavior has been validated.
- **Brick 2:** the real permission dialog, fix acquisition, timeout, denial/blocked transitions, and Settings recovery have **not been exercised on a device/emulator** by the agent — only the adapter's pure decision logic (`AndroidLocationMappers`) and the state machine are covered by automated tests.
- **Brick 2:** `AndroidPermissionRequester` "requested before" is in-memory only — after process death the next denial is re-classified through the rationale check on the following request (self-correcting, but education may reappear after a reboot); persisting it needs storage (out of scope, brick 2).
- **Brick 2:** a second permission request launched while one is pending resolves the pending one as `Denied` (single-continuation bridge) rather than queueing; acceptable because the UI drives one request at a time.
- **Brick 2:** `RecoverableError.reason` shows exception class names (e.g. `ApiException`) — diagnostic-but-jargon copy; revisit wording with the owner before release.
- **Brick 2:** no location update *stream* exists (`getCurrentLocation` one-shots only) — continuous updates arrive with the realtime bricks, gated on Q-007 background policy.
- **Brick 3:** iOS map rendering is **not implemented and not validated** — the Google Maps iOS SDK (SPM, 11.x) wiring needs Xcode (ADR-010 §5); nothing about iOS map behavior may be claimed. Desktop is honestly unavailable (Google ships no desktop Maps JVM SDK) — no substitute provider was silently introduced.
- **Brick 3:** the real map (tiles, gestures, camera animation, dark style, markers) has **not been exercised on a device/emulator** by the agent — coverage is the shared state machine + boundary mappers (117/106 automated tests, fakes only). Without a configured API key the device shows the explicit "Map setup required" state (this is by design, not a defect).
- **Brick 3:** runtime key check detects **missing/placeholder** keys only. An *invalid* (wrong/restricted/rotated) key cannot be detected by us — the Maps SDK renders its own error and logs "The provided API key is not valid" in logcat; troubleshooting table in ADR-010 §4.
- **Brick 3:** no continuous camera follow / group member markers / route polylines exist yet (blueprint follow-mode and bricks 5/6) — `MapCameraMoveReason` and marker/polyline inputs are the seams; the strip/status logic deliberately makes no live-location claims.
- **Brick 3:** dark map style follows `isSystemInDarkTheme()` (the app theme follows the system; there is no in-app theme toggle yet). A future in-app toggle must read the same shared `mapStyleFor` mapping — do not duplicate the rule per screen.
- **Brick 3:** the location card on Home and the map recenter are separate ViewModels over the same provider — after granting permission from the map-side recenter, the location card may need one extra tap to re-evaluate (accepted; documented in ADR-010 §7 context; merging the flows is a later UX decision).
- **Brick 3:** marker positions are applied per composition (`rememberMarkerState` keyed by id) — marker *upserts* (moving an existing marker's position without recreation) will need explicit state handling when real marker data arrives.

- **Brick 5:** ~~the rules coupling that makes redemption single-use has never been executed~~ **executed 2026-10-14 on the Firestore emulator** — 11/11 documented cases PASS, including replay denial, partial-write denial, expiry/revocation, and the Brick 4 `users` regression (`docs/VERIFICATION_RESULTS_BRICK5.md` §4). Two defects were caught by execution: the rules file did not compile (two `$(...)` interpolations in one path segment), and the redeem rule was missing `joinedViaCode == code` (cross-code burn). Both fixed in `firestore.rules` with regression tests.
- **Brick 5:** offline Firestore writes may keep the create/join spinner up until the write acks (honest, no local-ack illusion); a double-tapped "Show invite code" can mint two simultaneously valid codes (both work until expiry — accepted); `members.displayName` is a join-time snapshot that can go stale.
- **Brick 5:** no cleanup of expired/accepted invitation documents; no per-user invites; no group rename/dissolve/ownership transfer — all deliberate scope cuts recorded in ADR-012.
- **Brick 5:** `GroupError.PlatformUnavailable.reason` strings are compile-time constants per composition root (desktop/iOS) — changing the wording needs a rebuild, not a config change.

## Manual device acceptance steps (Brick 1; post-ADR-009 task names)
1. Install: `./gradlew :androidApp:installDebug` (JDK 17+, Android SDK present) or install `androidApp/build/outputs/apk/debug/androidApp-debug.apk`.
2. Launch "Rider App (dev)" — Home shows title + honest "planned for later milestones" copy; **no fake map/riders/ride state**.
3. Tap "About this build" (button or the top-bar "i" icon) — ShellInfo opens; verify **toolbar back arrow**, the in-content "Back" button, and system Back all return to Home.
4. On Home, system Back exits the app (standard launcher behavior).
5. Toggle system dark mode — theme switches light/dark; text stays readable (contrast is unit-tested); no clipped text.
6. Enable screen reader (TalkBack/VoiceOver) — title and buttons are focusable, labelled ("About this build", "Back"); loading/error announcements are polite live regions (state primitives, when used by later bricks).
7. Increase font size to maximum (accessibility settings) — Home/ShellInfo remain readable and scroll; nothing is cut off.
8. Rotate to landscape and try a small window (or desktop resize) — content stays centered, capped at readable width, scrollable; no horizontal overflow.
9. Re-tap About rapidly — `launchSingleTop` prevents duplicate ShellInfo destinations.

## Manual device acceptance steps (logging hardening review addendum)
10. With the app installed and freshly used, run `adb logcat -d` (PowerShell: `adb logcat -d | Select-String "riderapp|System.out"`). Expected: **no app log lines containing coordinates, tokens, or credentials** — in fact no app log output at all today, because no feature calls `AppLogger` yet (nothing fake was added). Repeat after each future brick that starts logging.
11. Confirm the build under review is the sanitized one: the APK (`androidApp/build/outputs/apk/debug/androidApp-debug.apk`) must be newer than the 2026-10-11 fix + module migration, or rebuild with `./gradlew :androidApp:installDebug`. The app icon, label ("Rider App (dev)"), and launcher behavior must be identical to the pre-migration build — the entry point only changed modules, not identity or behavior.

## Manual device acceptance steps (Brick 2 — location flow; run on a device with Google Play services)
12. Reinstall (`./gradlew :androidApp:installDebug`). Home now shows the location card. On first run it must show the **education copy with "Continue"** — the system prompt must NOT appear until Continue is tapped, and opening the app/switching screens must never trigger a prompt or a fix.
13. Tap "Continue" → system permission dialog appears. Choose **"Precise"** → card shows "Location access granted / Precise location" then automatically retrieves a fix → "Current location … accurate to about X m · updated just now" — **no coordinates anywhere on screen**. Tap "Refresh" → age/accuracy update.
14. Repeat from Settings → revoke precise but keep approximate (or deny once): first **deny** → "Location permission denied" with "Ask for location again" (prompt may reappear). Choose **"Don't allow" twice** → "Location access is turned off" with "Open app settings" → lands on this app's system settings page; grant manually and "Check again"/return → card recovers.
15. Turn **device location off** (quick-settings tile) → "Device location is turned off" with "Open location settings" → opens the location settings page; re-enable → "Check again" → card recovers to granted/ready.
16. Indoors/with GPS off after granting: "Get current location" → card shows retrieval, then either **"Last known location … may be out of date"** (honest stale label with age) or **"Couldn't get your location"** with retry after ~10 s — never a fake coordinate and never an indefinite spinner.
17. Deny-forever path: revoke permission from system Settings while the app is killed, relaunch → education appears again (in-memory history); after a system-denied request, the card must route to the Settings-recovery state rather than re-prompting forever.
18. **Revocation mid-use:** from Settings, revoke permission while the app is backgrounded, return, tap "Get current location" → denied/blocked state, no crash.
19. **Rotation/foreground-background:** rotate and background/foreground the app — state persists (ViewModel survives rotation) and re-derives on relaunch; no duplicate Koin containers, no double prompts.
20. **TalkBack:** walk the card — status announcements are polite; every button has a spoken label; touch targets are comfortable at large font.
21. **Privacy/logcat:** `adb logcat -d | Select-String "riderapp|System.out"` → **no coordinates, no `lat/lon`, no accuracy+timestamp spam in log lines** (models render `<redacted>`; nothing should print at all today).
22. **No implicit state:** verify launching the app, opening About, and Back never create ride/navigation state and never start tracking (there is no ride UI yet — nothing new may appear).
23. **Desktop (optional):** `./gradlew :composeApp:run` → card shows the honest "Location isn't set up in this build" state with no actions.
24. iOS: **not testable until a Mac with Xcode** — card is expected to show the same honest not-implemented state, but this is unvalidated (see ADR-004 §5).

## Manual device acceptance steps (Brick 3 — map renderer + recenter; owner to run)
25. **Configure the key (once):** copy `secrets.properties.example` → `secrets.properties` (git-ignored), set `MAPS_API_KEY` to an Android key restricted to package `com.riderapp.dev` + debug SHA-1 and *Maps SDK for Android* only (billing + SDK enabled — owner's Google Cloud action), then reinstall (`./gradlew :androidApp:installDebug`). **Without a key the build still works** and Home must show the explicit **"Map setup required"** notice (with the `MAPS_API_KEY`/`secrets.properties.example` hint) — never a blank or fake map.
26. **Map-first Home:** the map occupies the primary screen area with a real Google map (tiles load, neutral world view initially — no fabricated "you are here" marker), title/location card/About below; the location card still works as in brick 2.
27. **Gestures:** pan, pinch-zoom, two-finger rotate, and tilt on the map — all responsive; zoom controls/toolbar overlays absent; the 48dp recenter button sits bottom-end with a visible focus indicator under TalkBack (label: "Recenter map on my location").
28. **Recenter (explicit action only):** tap recenter with permission already granted → status strip below the map shows "Finding your location…" then **"Centered on your location · accurate to about X m · updated just now"**; the camera animates to street level (zoom 16). Camera must not move on app open, on map gestures alone, or when merely backgrounding/foregrounding.
29. **Recenter permission education:** with permission not granted, tap recenter → strip shows "Allow location to recenter the map" + "Allow location" — the system prompt appears **only** after that tap. Deny → education/denied state returns; deny twice → "…blocked" with "Open app settings" + "Try again".
30. **Recenter services/fix failures:** turn device location off → recenter → "Device location is turned off" + "Open location settings" + "Try again" (same recovery as the location card). Indoors/GPS off → either the **"Centered on your last known location · updated Xm ago · may be out of date"** stale label (color + text) or "Couldn't get a location fix… " with retry — the camera must never jump to a made-up position.
31. **Gesture ownership:** tap recenter and immediately pan the map — once the fix arrives the camera must **not** yank back (manual control wins) and no "Centered" claim may remain. After a successful recenter, pan away manually → the "Centered…" status clears.
32. **Theme/dark style:** toggle system dark mode → map switches to the bundled night style (muted dark roads/water), labels stay readable; light mode shows the provider default. Card text/contrast unchanged.
33. **Privacy/logcat:** `adb logcat -d | Select-String "riderapp|System.out"` → **no coordinates, no API key values, no `MAPS_API_KEY`** in any line; the SDK may log its own lines (including an invalid-key warning if misconfigured) — the app itself must print nothing sensitive. Home open + About + Back must never start tracking, a fix, or ride/navigation state.
34. **Unavailable platforms:** desktop `./gradlew :composeApp:run` → explicit "Map isn't available in this build" notice (no fake map, no recenter control in the renderer area). iOS: **not testable until a Mac with Xcode** — expected to show the same honest unavailable state (ADR-010 §5), unvalidated.

## Manual device acceptance steps (Brick 5 — groups; owner to run, needs Scenario B config)
35. **Prerequisite:** place `google-services.json` (owner) and reinstall (`./gradlew :androidApp:installDebug`). Without it, verify the honest fallback first: group screens show the sign-in/unavailable states — **never fabricated groups**.
36. Sign in → Home → **Groups** → empty state ("no groups yet") with create/join actions; loading/error/offline states behave (error has Retry).
37. Create a group: name validation is 1–50 chars — try empty and 51 chars (blocked inline, no write), then a valid name → details screen opens.
38. Group details as owner: your role reads **Owner**, member count **1**, member list shows you; **no Leave button** (owner copy explains why); **Show invite code** is present.
39. Show invite code → a 12-character code appears (and a Revoke action). Privacy check: `adb logcat -d | grep -i riderapp` must show **no code anywhere in app logs** (the code on screen is by design; in logs it never is).
40. On a second account/device: sign in → Groups → **Join with code** → paste/enter the code → preview shows the **group name** → join → details with 2 members; first account's list refresh shows count **2**.
41. Redeem the **same code again** (second account, already joined): expect the honest "already used / you're already in this group" message — single-use must hold.
42. As the member: **Leave** appears with a confirm dialog → leave → back to the list with count 1; the owner's list also shows 1 after refresh. Rejoining with the still-active code works.
43. As the owner: Leave is absent/guarded (ownership-transfer copy shown, no dead-end crash).
44. Revoke the invite → the code reads as cancelled; redeeming the old code on the other account → "invitation was cancelled" message.
45. Standard checks on all three group screens: system Back + in-content Back, rotation, TalkBack focus/labels, dark mode, large font — nothing clipped.
46. **Desktop:** `./gradlew :composeApp:run` → Groups shows the honest desktop-unavailable reason (shared UI, no fake data). **iOS** (when Xcode exists): expected to show the same pattern — unvalidated.

## Next proposed brick
Brick 6 — active ride lifecycle (remainder of blueprint 04 "Brick 4"): active ride authority, start-once, continue-existing-ride, membership-aware ride authorization; tests for all transitions, duplicate requests, back/cancel, membership changes; UI reflects authoritative state. Prerequisites for review: owner approval of Brick 5; the security-rules matrix is now executed (`docs/VERIFICATION_RESULTS_BRICK5.md` §4 — 11/11 PASS, `npm test`); Scenario B config is still needed so ride rules can be validated live rather than only on the emulator. **Awaiting owner approval.**
