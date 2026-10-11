# ADR-010: Google Maps Provider Selection, Map Boundary, and Key Handling

- Status: Accepted for Brick 3 scope; iOS renderer integration **blocked** on Xcode (log Q-002
  partially resolved, Q-004 unchanged)
- Date: 2026-10-11
- Decision owner: Product owner (Brick 3 prompt explicitly selects Google Maps as the initial
  provider; cross-platform integration details remain with the owner)
- Related decision IDs: log D-020, D-021, Q-002 update; blueprint 02 §5/§83 (MapRenderer
  responsibilities), blueprint 04 §7.2 (map-first Home), blueprint 07 §7.1 (state separation,
  accessibility), ADR-002 (module ownership), ADR-004 (location contract reused, not duplicated),
  ADR-008 (dev identity `com.riderapp.dev`)

## Context

Brick 3 delivers the map provider boundary and the first real map renderer. Constraints from the
owner prompt and blueprint:

- Provider-independent contracts in commonMain — no Google SDK types (`LatLng`,
  `CameraPositionState`, `GoogleMap`, `GMSMapView`) may cross into shared code.
- Google Maps is the owner-selected initial provider; do not silently switch to MapLibre or
  any other provider.
- Google Maps Compose is Android-only; iOS needs the native UIKit SDK (Swift Package Manager —
  CocoaPods is deprecated for Google Maps iOS 11.x); Google ships no desktop JVM SDK.
- API keys must never be hardcoded, printed, committed, or required for a deterministic build;
  a missing key must produce an explicit setup-required state, never a blank or fake map.
- The camera starts neutral (no fabricated user location), markers/polylines render only typed
  real data (this brick ships zero demo content), map gestures must never start location
  acquisition or ride state, and last-known fixes are always labeled stale.

## Decision

### 1. Provider selection — Google Maps (log Q-002 update, D-020)

- **Google Maps is the initial provider**: Maps SDK for Android via `maps-compose 9.0.1`
  (Android), Google Maps iOS SDK 11.x planned via SPM for iOS. No alternative provider is
  integrated, and no renderer substitutes another map while Google Maps is selected — a
  platform without a Google renderer shows an honest unavailable notice instead.
- **Version pin** (`gradle/libs.versions.toml`, `mapsCompose = "9.0.1"`): maps-compose 9.0.1 is
  the current Maven Central stable (released 2026-10-08; built with Kotlin 2.4.20 — compatible
  with our Kotlin 2.4.21; Compose BOM 2026.09.00 — aligns with CMP 1.12.1). It pulls the Maps
  SDK for Android and maps-utils transitively, so no separate `play-services-maps` pin exists.
  Google's documentation page still lags at 8.4.0. Fallback plan if the pin causes problems:
  8.6.0, documented as a log amendment.
- **Dependency placement**: `implementation(libs.maps.compose)` in the `androidMain` source set
  of `:composeApp` only. It can never leak into commonMain, desktop, or iOS compilations.
- **No new Gradle module** (D-010 preserved): the boundary is a package —
  `com.riderapp.app.feature.map` in commonMain with platform subpackages — matching the
  established single-module layout. Split only if real boundary pressure appears later.

### 2. Shared boundary (`feature/map`, commonMain)

Provider-neutral types, all privacy-redacting:

| Type | Role |
| --- | --- |
| `MapCameraPosition` | Camera/viewport command: target (`GeoPoint`) + zoom + bearing + tilt, range-validated (zoom 0–25, tilt 0–90, finite); `toString()` redacts the target. `NEUTRAL_WORLD` = (0,0)@z2 void default |
| `MapMarker` / `MapPolyline` | Typed render inputs (non-blank ids, non-empty polyline geometry); `toString()` redacts coordinates |
| `MapStyle` | `Light`/`Dark`; single `mapStyleFor(isDarkTheme)` mapping shared by every screen |
| `MapCameraMoveReason` | `UserGesture` vs `AppCommand`, mapped from provider callbacks |
| `MapCapabilities` | Honest provider facts per platform (tilt/rotation/dark style) |
| `MapPlatformSupport` | Per-platform binding: renderer availability, configuration presence (presence-only — the key value itself is never exposed), unavailable reason |
| `MapCameraController` | `suspend moveTo(position, animated)` command seam; buffered pre-load, inert after disposal |
| `MapViewModel` | All decision logic: setup states, recenter state machine, gesture ownership — fully unit-tested with fakes |

- **Renderer seam** is `expect fun PlatformMapRenderer(...)` (Compose expect/actual): the
  renderer *is* platform UI, so platform choice lives there while every decision stays in the
  tested ViewModel. iOS and desktop actuals are honest placeholders that never compose in
  normal flow (the ViewModel gates composition to `Ready`).
- **Coordinate validation** was added once at the `GeoPoint` construction boundary (brick 3):
  `require` on finite range with **static** messages so exception text can never carry
  coordinates (D-019). Verified asymmetry: Google's `LatLng` *clamps* out-of-range latitude
  rather than throwing — our contract is deliberately stricter so bad data fails fast before the
  SDK silently renders a different place (host test documents this).
- Dependency direction: platform adapters depend on the shared contract; shared code imports no
  Google types (enforced by compilation: the Android build compiles androidMain against
  commonMain, and common/desktop compilations have no maps-compose on their classpath at all).

### 3. Android renderer (the only real renderer in this brick)

- `GoogleMap` from maps-compose with `rememberCameraPositionState`, keyed `Marker`/`Polyline`
  composables fed from typed inputs (**zero** fabricated markers or routes in this brick).
- Camera commands map fully (target + zoom + bearing + tilt) through
  `AndroidMapMappers.cameraPosition(...)`; the controller buffers commands issued before
  `onMapLoaded` and applies the last one exactly once, and becomes a no-op after disposal.
- Camera-move reasons are observed on `CameraPositionState` (maps-compose 9.x exposes
  `isMoving`/`cameraMoveStartedReason` state instead of a `GoogleMap` callback), edge-triggered
  on `isMoving` false→true so consecutive gestures each report.
- **Neutral start**: initial camera is `MapCameraPosition.NEUTRAL_WORLD` (0,0 @ zoom 2) — a
  void, never a fabricated "user position".
- **No implicit location**: `isMyLocationEnabled = false` and `myLocationButtonEnabled = false`
  always — the SDK location layer would start location work outside the approved explicit
  flow.
- **Gestures**: pan/zoom/rotate/tilt enabled; zoom controls and map toolbar overlays disabled
  (compact custom recenter control only).
- **Failure honesty**: readiness comes only from `onMapLoaded`; there is no fabricated loading
  success. Tile/network failures surface as the provider's own error rendering — the SDK shows
  its built-in error and logcat message for an *invalid* key, which is documented as a
  troubleshooting case (our runtime check detects *missing/placeholder* keys only).

### 4. API key handling (log D-021)

- **Source**: untracked `secrets.properties` at the repo root (`MAPS_API_KEY=...`) — already
  git-ignored since Brick 0. Tracked template: `secrets.properties.example` (placeholder value
  only, with setup instructions).
- **Build wiring**: `androidApp/build.gradle.kts` reads the file if present (never prints the
  value, `runCatching` → empty string on any problem) into
  `manifestPlaceholders["MAPS_API_KEY"]` → manifest meta-data
  `com.google.android.geo.API_KEY`. No file ⇒ empty value ⇒ deterministic build; tests and CI
  need no key.
- **Runtime configuration check**: `AndroidMapPlatformSupport` reads only presence/non-blankness
  of the meta-data value (plus treating an untouched `YOUR_...` template as unconfigured). The
  value is never logged, persisted, or passed to UI state. Blank/placeholder →
  `MapRendererUiState.SetupRequired` with an explicit "Map setup required" notice pointing at
  `secrets.properties.example` — **never** a blank or fake map.
- **Key restrictions (owner action, once)**: Android key restricted to application
  restriction *Android apps* — package `com.riderapp.dev` + debug/release SHA-1, and API
  restriction *Maps SDK for Android* only. iOS key (when the SPM bridge lands): bundle
  restriction per bundle id + *Maps SDK for iOS*. Billing and quota are enabled/monitored by
  the owner — this ADR makes **no Google Cloud or billing changes on the owner's behalf**.
- **Troubleshooting** (no secrets in docs):

  | Symptom | Likely cause | Fix |
  | --- | --- | --- |
  | "Map setup required" on Home | `secrets.properties` missing or placeholder unfilled | Copy example → fill `MAPS_API_KEY` → rebuild |
  | Map loads but SDK draws "This API key is not valid" | Key exists but wrong/restricted/rotated | Regenerate key with `com.riderapp.dev` + SHA-1 restriction; check logcat for `The provided API key is not valid` |
  | API error "map loading failed"/quota | Billing or Maps SDK for Android not enabled | Owner enables billing + the SDK in Google Cloud |
  | Works in debug, fails in release | Release keystore SHA-1 missing from key restriction | Add release SHA-1 to the key |

### 5. iOS — strategy, exact blocker, smallest follow-up

- **Plan**: Google Maps iOS SDK **11.x** via Swift Package Manager inside the Xcode `iosApp`
  project (CocoaPods deprecated by Google for 11.x), then a `UIKitView` embedding `GMSMapView`
  behind the existing `expect PlatformMapRenderer` contract, with an iOS
  `MapPlatformSupport` binding reporting renderer availability + key presence via
  `GMSServices.provideAPIKey` guarded configuration check.
- **Exact blocker**: this environment is Windows with no Xcode — the SPM package, framework
  linking, and UIKit interop cannot be compiled, run, or verified here. Speculative bridge code
  would be unverified and is deliberately **not** written. The KMP `iosArm64`/
  `iosSimulatorArm64` targets compile the honest placeholder actual only; iOS map rendering is
  **not** claimed anywhere.
- **Smallest follow-up** (owner/Mac): open `iosApp` in Xcode → add package
  `https://github.com/googlemaps/ios-maps-sdk` (11.x) → add the iOS key via
  `GMSServices.provideAPIKey` in app startup → implement the `GMSMapView` `UIKitView` actual +
  `MapPlatformSupport` binding → device-verify. Logged as Q-002's remaining open item.

### 6. Desktop status

Google ships no desktop Maps SDK for the JVM, and substituting another provider would
misrepresent the selected provider. Desktop binds `UnavailableMapPlatformSupport` and the map
surface shows the explicit "Map isn't available in this build" notice — never a fabricated map.

### 7. Camera and recenter semantics (location integration)

- Opening the map evaluates **only** `MapPlatformSupport` — no permission read, no fix
  request, no tracking, no ride/navigation state (test-enforced).
- Recenter is the single explicit action: Brick 2 `LocationProvider`/`SettingsOpener` reused
  (no second permission implementation) — services check → inline permission education → system
  prompt → on-demand **one-shot** fix → camera move (street-level zoom 16, bearing/tilt reset).
- Current fix → `Centered` with accuracy + age; timeout/no-fix → last-known fallback shown as
  `Centered(LastKnown)` and always labeled "may be out of date" (never as live/current). No
  fix at all → typed `NoFix` failure with retry, camera untouched.
- **Gesture ownership**: a user gesture during an in-flight recenter suppresses the pending
  camera move (manual control wins) and clears any "centered" claim; app-command moves keep it.
  Gestures alone never touch the location provider (test-enforced). No continuous follow mode
  exists yet — it requires a location stream and is deferred with the follow-mode design
  (blueprint D-009 scope), consistent with "no continuous follow claims".

### 8. Theme/styling and future route contrast

- One shared `mapStyleFor(isDarkTheme)` mapping; Home passes the result of
  `isSystemInDarkTheme()` (the app theme follows the system — there is no in-app theme toggle
  yet; an in-app toggle must later read the same shared mapping).
- Dark mode applies a bundled night style
  (`composeApp/src/androidMain/res/raw/map_style_dark.json`): subdued dark ground/water/roads
  with ≥ ~4.5:1 label contrast. Light mode keeps the provider default. Style-load failure
  degrades to the default style — never to a fake map.
- **Route contrast**: no routes render in this brick (no route calculation exists — out of
  scope). The dark style deliberately keeps roads/water muted so the future
  `routePrimary`/`routeAlternative` tokens (blueprint 07 §7.1) stand out against both map
  themes; polyline colors will be chosen from those tokens when real geometry arrives
  (Brick 6), with contrast verified in both themes.

### 9. Home integration (blueprint 04 §7.2)

- Map-first layout: `MapSection` occupies the primary area (weight 1.4 vs 1 for the info
  column); renderer fills it; a 48dp recenter control sits bottom-end; a fixed-height status
  strip **below** the map carries recenter state (never obscuring the map, never hiding state).
- Status strip is a polite live region; controls carry content descriptions and meet the 48dp
  touch floor; failure colors are always paired with text labels (blueprint 07 §7.1).
- Explicit non-goals in this screen: destination search, group/ride markers, route polylines,
  inert buttons, misleading live/offline states.

## Consequences

- Android gets a genuine, gesture-capable map with honest setup/failure states; 44 new Android
  host tests and 38 new desktop tests (fakes only — no GPS/key/network) cover validation,
  redaction, setup gating, recenter flow, and gesture ownership.
- iOS remains honestly unavailable (Q-002 open item, Xcode-blocked); desktop honestly
  unavailable; neither claims rendering.
- The owner must configure `secrets.properties` + key restrictions + billing before the map
  shows tiles on a device; without it the app is fully buildable and shows the setup state.
- Deferred by design: search/geocoding, routing, group/ride markers, follow mode, iOS renderer,
  in-app theme toggle, CI execution of this brick.

## Verification (2026-10-11, Windows, Temurin JDK 17.0.20.1)

- `.\gradlew :androidApp:assembleDebug` → BUILD SUCCESSFUL (APK 15,108,591 bytes; merged
  manifest verified: `com.google.android.geo.API_KEY` present with empty value when no local
  key, only `INTERNET`/`ACCESS_NETWORK_STATE` added by the Maps SDK, no background location)
- `.\gradlew :composeApp:testAndroidHostTest` → 117 tests, 0 failures (73 pre-Brick-3 + 44)
- `.\gradlew :composeApp:desktopTest` → 106 tests, 0 failures (68 pre-Brick-3 + 38)
- `.\gradlew ktlintCheck` → BUILD SUCCESSFUL; `.\gradlew :composeApp:run --dry-run` → BUILD
  SUCCESSFUL; combined `--rerun-tasks` re-execution of all four gates → BUILD SUCCESSFUL (50 s)
- Not verified here: iOS compile/render, device/emulator runs, CI. Manual device acceptance
  steps are listed in `docs/PROJECT_STATUS.md` (Brick 3 section) for the owner.
