# ADR-004: Location Permission, Provider Contract, and Execution Policy

- Status: Accepted for Brick 2 scope; background execution policy **deferred** (log Q-007)
- Date: 2026-10-11
- Decision owner: Technical lead, delegated by product owner (Brick 2 prompt)
- Related decision IDs: log D-017, D-018, D-019, Q-007; blueprint D-011 (privacy), blueprint
  02 §5/§7 (location provider, state separation), blueprint 05 §5 (this ADR's planned slot),
  ADR-002 (module ownership), ADR-008 (dev identity)

## Context

Brick 2 establishes the provider-independent location foundation the whole map journey
depends on. Constraints from the blueprint and owner prompt: privacy by default (no raw
coordinates in logs/UI), permission education before any system prompt, explicit user action
before any location access, honest states instead of Boolean collapse, Android first with an
honest iOS story, and **no** background tracking, ride state, or storage in this brick.

## Decision

### 1. Dependency injection — Koin 4.2.2 (log D-017)

- Version `4.2.2` (current stable line, built with Kotlin 2.3.20 — forward-compatible with our
  Kotlin 2.4.21). One version for all `io.insert-koin` artifacts.
- Artifacts: `koin-core`, `koin-compose`, `koin-compose-viewmodel` (commonMain, `:composeApp`).
  **No** Koin compiler plugin, annotations, `koin-android`, or `koin-test` — the plain DSL is
  sufficient; `koin-android` adds nothing we need (the `Application` instance is passed directly
  to the platform module), and test registration/resolution is covered with koin-core itself.
- Module arrangement (composition roots, one per platform, started **exactly once** per process
  via `startKoinIfAbsent`):
  - `:androidApp` `RiderAppApplication.onCreate()` → `initKoinAndroid(app, logger)`
  - `:composeApp` desktop `main()` → `initKoinDesktop()`
  - `:composeApp` iOS `MainViewController()` factory → `initKoinIos()`
- Shared modules in commonMain: `commonAppModule(logger)` (logger binding) and
  `locationViewModelModule()` (`viewModelOf(::LocationViewModel)`). Platform modules
  (`androidPlatformModule` / `iosPlatformModule` / `desktopPlatformModule`) bind the platform
  implementations: `LocationProvider`, `SettingsOpener`, `AppClock`.
- Scopes: `AppLogger`, `LocationProvider`, `SettingsOpener`, `AppClock`, and
  `AndroidPermissionRequester` are process singletons; `LocationViewModel` is a factory scoped
  to the navigation entry via `koinViewModel()` (cleared when Home leaves the back stack).
  Not everything is a singleton — future features choose factory unless process state is needed.
- Constructor injection throughout; domain interfaces import nothing from Koin/Android/Compose.
- Future features register: a common module in commonMain + platform bindings in the platform
  module, assembled by the existing `initKoinX` roots — never a second container.

### 2. Location contract (log D-018)

`feature/location` commonMain models + `LocationProvider` interface:

- **Separate states, never one Boolean:** `PermissionStatus`
  (`NotRequested` / `Granted(Precise|Approximate)` / `Denied` / `DeniedForever` /
  `NotSupported`), `LocationServicesStatus` (`Enabled` / `Disabled` / `Unknown`),
  current-fix availability (`LocationResult`), and last-known freshness
  (`FixRecency.Current` vs `LastKnown` on `LocationFix`).
- `LocationFix` carries accuracy (m), timestamp, source (`FixSource`), recency — no
  provider/vendor types in common code.
- `LocationError` covers denied/denied-forever, services disabled, timeout, no-fix,
  recoverable `ProviderFailure`, and `PlatformUnavailable`.
- `SettingsOpener` (`openAppSettings` / `openLocationSettings`, returns `Boolean`) is the
  recovery bridge; `false` means "could not open" and is never masked as success.
- Contract rules: foreground permission only, fix acquisition on-demand only, no continuous
  listeners, no fabricated fixes, stale never passed off as current.

### 3. Android adapter (log D-018)

- **Google Play services fused location** (`play-services-location` **21.4.0**, latest on
  maven.google.com 2026-06-25): verified candidate per official docs — battery-smart priority
  selection vs raw `LocationManager`. Failure behavior is explicit: Play-services errors map to
  `ProviderFailure(exception class name only)`; missing/unavailable Play services surfaces as a
  recoverable error with retry, never a fake fix.
- `AndroidPermissionRequester` owns the Activity Result launcher (`attach` from
  `MainActivity.onCreate`, held via `WeakReference`); denial mapping: first denial stays
  askable, `requestedBefore && !shouldShowRequestPermissionRationale` → `DeniedForever`.
  "Requested before" is in-memory only (self-corrects after process death) — documented.
- `AndroidLocationProvider`: `getCurrentLocation` with a 10 s hard timeout (distinguishes
  timeout vs completed-with-no-fix via `task.isComplete`), `lastLocation` returned only as
  `FixRecency.LastKnown` with its original timestamp; services state from `isLocationEnabled`
  (API 28+) with provider fallback below; permission re-checked inside every fix path
  (revocation-safe).
- Foreground permissions only in the manifest (`ACCESS_COARSE` + `ACCESS_FINE`);
  **`ACCESS_BACKGROUND_LOCATION` deliberately absent**.

### 4. Permission UX (brick 2 §4–5)

Education card → explicit "Continue" → system prompt → granted paths auto-acquire only
because the user just asked; denial, denial-forever (Settings recovery), services-disabled
(location-settings recovery + re-check), retrieving, current, stale-last-known, unavailable,
recoverable error, and platform-not-implemented are distinct `LocationUiState` states rendered
by `LocationStatusSection` on Home. Startup reads status only — **no acquisition on open**, no
ride/navigation state, no tracking listeners.

### 5. iOS and desktop honesty (brick 2 §6)

Neither platform has an adapter in this brick (iOS cannot even be compiled on this Windows
machine). Both platforms bind `UnavailableLocationProvider(reason)` + `UnavailableSettingsOpener`
so the shared UI shows the explicit "not set up in this build" state — never fake coordinates
or a fake grant. **iOS plan** (for a Mac + Xcode session): implement `LocationProvider` over
`CLLocationManager`; add `NSLocationWhenInUseUsageDescription` (and
`NSLocationWhenInUseUsageDescription`-family keys as needed) to `iosApp/Info.plist`; map
`CLAuthorizationStatus` (incl. `.authorizedWhenInUse` vs reduced-accuracy) to
`PermissionStatus`; map `accuracyAuthorization` to Precise/Approximate; use
`requestLocation`/`locationManager(_:didUpdateLocations:)` for one-shot fixes with a timeout,
`locationServicesEnabled()` for services state; handle `didFailWithError` retryable vs fatal;
test cases: education → allow, deny, deny-then-Settings, services off, app backgrounded,
stale last-known label. Deferred until an Xcode environment exists (Q-004).

### 6. Lifecycle/background investigation (brick 2 §7 — investigation only, nothing activated)

- **Foreground/background:** app suspension pauses nothing — permission and services state are
  re-read on every user-initiated acquisition, so backgrounding has no hidden state to
  recover. On return, `LocationViewModel.start()` (idempotent) re-derives state.
- **Permission revocation while running:** every fix path re-checks permission
  (`permissionGuard`), so revocation surfaces as `Denied`/`DeniedForever` instead of a crash or
  silent empty result.
- **Services disabled then re-enabled:** each acquisition re-reads services; the
  services-disabled card has an explicit "Check again" recovery (no background watcher).
- **Process death/relaunch:** container restarts at `Application.onCreate`; permission prompt
  history is in-memory, so a relaunch may show education again — honest and self-correcting.
  No location state needs persistence (none is stored in this brick).
- **Battery/sampling (future active rides):** on-demand single fixes have negligible cost;
  continuous tracking at ride-grade rates (1–5 s) is a real battery policy that must be
  designed with the ride lifecycle, bounded batches, and change-based filtering before any
  sampling loop exists.
- **Future background recording** would need `ACCESS_BACKGROUND_LOCATION` (or the
  foreground-service location type on newer Android), a user-visible notification, and iOS
  background modes (`allowsBackgroundLocationUpdates`) — **all deferred; no background
  permission, service, or listener is added in this brick.** Policy decision recorded as
  Q-007.

## Consequences

- Positive: one testable location contract with honest per-state UI; Android uses a real,
  currently-supported fused provider with explicit failure mapping; DI is centralized,
  replaceable with fakes, and single-container on every platform; privacy enforced by redacted
  model `toString` + no-coordinate UI, regression-tested.
- Negative/trade-offs: +3 runtime dependencies (koin-core/compose/compose-viewmodel) and
  +1 Android dependency (play-services-location, requires Play services — degrades to a
  recoverable error where absent); denied-forever detection relies on the standard rationale
  heuristic; `AndroidPermissionRequester` prompt history is process-scoped; iOS/desktop show
  "not implemented" until their adapters land.
- Follow-ups: iOS Core Location adapter (Q-004/Mac session), device acceptance of the whole
  permission matrix (manual steps in PROJECT_STATUS), background/sampling policy (Q-007) before
  Brick 5/7, and Compose UI tests remain a pending owner dependency decision.

## Verification (2026-10-11, JDK 17, Windows — see PROJECT_STATUS for exact commands)

- `:androidApp:assembleDebug` exit 0 (APK 14,664,354 bytes); merged manifest verified:
  `com.riderapp.dev`, "Rider App (dev)", `RiderAppApplication` registered, only COARSE+FINE
  foreground permissions, launcher unchanged.
- `:composeApp:testAndroidHostTest` → 73 tests, 0 failures; `:composeApp:desktopTest` → 68
  tests, 0 failures (fresh `--rerun` execution); `ktlintCheck` → exit 0.
- Not run by the agent: iOS compilation (no Xcode), device/emulator, CI.
