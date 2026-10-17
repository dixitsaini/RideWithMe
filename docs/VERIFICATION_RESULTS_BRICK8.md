# Brick 8 Verification Results — Destination Search & Route Preview

**Date:** 2026-10-16 (build/test, this update)
**Machine:** macOS, Gradle 9.8.1, launcher JVM 26.0.1 (OpenJDK), Android SDK 37 (`platforms/android-37.0`; `ANDROID_HOME` pointed at `~/Library/Android/sdk` for the session), AGP 9.4.1, Kotlin 2.4.21, CMP 1.12.1; Node 26.5.0, npm 11.17.0, firebase-tools 15.33.0, @firebase/rules-unit-testing 5.0.2, firebase 12.19.0, Firestore emulator (standard edition, local cache)
**Scope:** destination search + route-preview overlay on the Home map (no new navigation destinations, no ride created or ended) — `feature/destination` domain/data/ui, `MapCameraFit`, `MapPolylineKind` rendering, Places SDK 6.0.2 adapter, Google Routes `computeRoutes` adapter, DI wiring, docs — see `docs/DECISION_LOG.md` D-043.

## Summary

| Check | Command | Result |
|-------|---------|--------|
| Formatting | `./gradlew ktlintFormat` then `./gradlew ktlintCheck` | ✅ `BUILD SUCCESSFUL` (ktlint 1.8.0, `ktlint_official`) |
| Android debug assembly | `./gradlew :androidApp:assembleDebug` | ✅ `BUILD SUCCESSFUL` |
| Android KMP compile | `./gradlew :composeApp:compileAndroidMain` | ✅ `BUILD SUCCESSFUL` |
| Desktop compile | `./gradlew :composeApp:compileKotlinDesktop` | ✅ `BUILD SUCCESSFUL` |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest --rerun-tasks` | ✅ `BUILD SUCCESSFUL` — **412 tests, 0 failures, 0 errors** (brick 7 baseline 324 → +88) |
| Desktop tests | `./gradlew :composeApp:desktopTest --rerun-tasks` | ✅ `BUILD SUCCESSFUL` — **313 tests, 0 failures, 0 errors** (brick 7 baseline 266 → +47) |
| iOS klib compile | `./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64` | ✅ `BUILD SUCCESSFUL` |
| Firestore security rules (emulator) | `npm test` → `firebase emulators:exec --only firestore --project demo-rider-rules-test "node --test firestore-rules-tests/rules.test.js"` | ✅ **22/22 cases PASS, exit code 0** — brick 7 cases 17–22 regression unchanged (no rules touched this brick) |
| Live Google Places / Routes API | — | ⚠️ **Not run.** No Places or Routes key exists on this machine; the provider refuses to send a key until `ROUTES_MOBILE_RESTRICTION_VERIFIED=true` (D-043). The live path is designed and gated, not claimed tested. |
| iOS app link/run | — | ⚠️ Blocked: no Xcode (CommandLineTools only) |
| Live Firebase (Scenario B) | — | ⚠️ Not run: no `google-services.json` (correctly absent) |

Every row above was executed for this report (2026-10-16); the full Gradle chain and `npm test` both exited 0. Test totals were read from the emitted JUnit XML (`composeApp/build/test-results/…/TEST-*.xml`), not from a cached task.

## 1. What ships

Destination search and route preview are **overlays on the Home map**, not new screens. Opening either never creates a ride, navigation session, or location-sharing session (D-007); neither is ended by Back/close/cancel (D-008). The planner ViewModel holds no `RideUseCases` dependency and exposes no start/end action.

- **Search (Android only in this brick):** Google Places SDK 6.0.2 (New Places API) autocomplete behind a `PlacesGateway` seam, with a real session token lifecycle — one token spans the typing phase and is concluded by `resolve()` (place details) or abandoned by `endSession()`. Queries below `DESTINATION_QUERY_MIN_LENGTH` (3) fail fast as `InvalidQuery` **before** any provider call, so a bad query never costs a request.
- **Route preview (Android only in this brick):** Google Routes API `computeRoutes` behind a `RoutesTransport` seam, requesting only `routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline`. Travel mode `Walking` maps to the API's **`WALK`** (not `WALKING`). Geometry is decoded through `PolylineCodec` and rejected whole if malformed — never half-drawn.
- **Camera fit:** computed purely in commonMain (`MapCameraFit.positionFor(points, viewport)`), using Web-Mercator world units, antimeridian wrap detection, and a zoom floor/ceiling. `MapSection` measures its own box and reports a `MapViewport`; no second camera authority was added.
- **Origin:** explicit "Use my location" only — never on screen open. Services check → permission education → system prompt → `currentFix()`, with a last-known fallback that is always labelled `LastKnown`.
- **Credentials (D-043):** a Routes key alone does **not** enable routing. The provider also requires the owner to have confirmed (in Google Cloud, against a real request) that Google rejects a request carrying the wrong `X-Android-Package`/`X-Android-Cert` — i.e. `ROUTES_MOBILE_RESTRICTION_VERIFIED=true`. Until then the provider refuses to send the key at all: an unrestricted client key in an APK is not an acceptable trade for "the map draws a line".

## 2. New test inventory

**commonTest (+47 shared — desktop 266→313, also counted on Android host):**

| Class | Tests | What it proves |
|---|---|---|
| `PolylineCodecTest` | 9 | The documented Google sample decodes to its three real coordinates; empty, truncated, single-point, and invalid-character inputs are rejected (no partial result); an out-of-range latitude is caught at the `GeoPoint` boundary; the point budget is enforced and a sub-minimum budget is refused up front; round-trip precision is within the format's 1e-5 quantum; **every decode failure carries a static, payload-free message** (no encoded run, coordinate, or decimal can appear) |
| `MapCameraFitTest` | 10 | Empty input yields no camera; a single point centres at `SINGLE_POINT_ZOOM`; a millimetre-apart pair respects `MAX_ZOOM` and a world-spanning pair respects `MIN_ZOOM`; a target stays inside the coordinate boundary; **an antimeridian route centres on the date line, not on 0°**; a non-wrapping route keeps its true centre; viewport padding narrows the usable strip without dropping below `MIN_USABLE_PX`; non-positive dimensions are rejected; a city-scale pair lands between the clamps |
| `DestinationPlannerViewModelTest` | 25 | Real suggestions/empty/failure states; an invalid or unconfigured query never reaches the provider; **a newer search supersedes an older in-flight one** (stale response dropped); resolving selects and clears the search surface; location is refused when services are off (no fix requested), asks for permission education first, labels a last-known fallback `LastKnown`, and reports no-fix/blocked explicitly; **a resolved destination with an origin calculates exactly one route**; an empty option list is `NoRouteFound` (retry disabled), never an empty preview; clearing the destination hides the preview and blocks further calculation; a mode change recalculates the same endpoints, the same mode does not; an out-of-range alternative index is ignored; **`canCalculateRoute` is true only when both ends are known** |
| `AppModulesTest` (+3 → 11) | 3 | `destinationModule` + `DestinationPlannerViewModel` constructor injection (factory semantics); `DestinationUseCases` resolves with both repositories bound; the repository is a single binding |
| `DestinationsTest` (+1 → 10) | 1 | **Brick 8 adds no new navigation destination** — the registered route set is exactly the 11 pre-existing routes |

**androidHostTest (+28):**

| Class | Tests | What it proves |
|---|---|---|
| `RoutesWireTest` | 22 | `Walking` → **`WALK`** and every mode maps to its documented wire name; the request body carries both endpoints, the mode, and omits `computeAlternativeRoutes` entirely when not requested; the field mask is exactly Google's recommended production mask (regression-pinned — a wrong field name yields an empty geometry array that looks like "no route" rather than a decode error); distance/duration/geometry parse; provider order is preserved; absent distance/duration become `null`, not fabricated zeros; an empty array is `NoRouteFound`, a missing array and an undecodable/missing polyline are `MalformedResponse`; the route budget is enforced; a fractional duration is truncated, an unreadable one stays `null`; the documented `error.status` enum takes precedence over the HTTP status; unauthenticated/permission-denied both mean misconfiguration; **an error message never echoes the provider's message** (which may contain addresses) |
| `RoutesApiConfigTest` | 7 | A fully configured build is usable with no refusal reason; a missing/blank key, an unverified Android restriction, or a missing package/cert each refuse with an actionable, credential-free reason; **a present key alone does not enable sending** (the D-043 posture); reason and usability always agree |
| `GooglePlacesDestinationSearchTest` | 16 | **Consecutive searches reuse one typing session** (billing contract); a resolve concludes it so the next search opens a fresh one; `endSession` abandons it; a resolve with no open session (process restore) still succeeds with a fresh token; predictions map to suggestions with real provider ids; an empty answer is success, not an error; null and half-null coordinates are `LocationUnavailable`, never a guessed point; every gateway status maps to its typed error; not-configured carries an actionable setup message; an unexpected throwable becomes `Unknown`; **`CancellationException` propagates untouched**; no payload appears in any mapped error message |

## 3. What is proven vs. designed-but-unexecuted

| Property | Status | Basis |
|---|---|---|
| Polyline decode safety (no partial result, coordinate boundary, budget, no payload in messages) | ✅ Proven (9 tests) | `PolylineCodecTest` |
| Camera fit math incl. antimeridian and clamps | ✅ Proven (10 tests) | `MapCameraFitTest` |
| Routes wire contract (mode names, field mask, parse, error mapping, no message echo) | ✅ Proven (22 tests, fixed payloads) | `RoutesWireTest` |
| Routes key gating — an unverified restriction refuses even with a key | ✅ Proven (7 tests) | `RoutesApiConfigTest` |
| Places session lifecycle + error classification | ✅ Proven (16 tests, fake gateway) | `GooglePlacesDestinationSearchTest` |
| Planner invariants (no ride created, no location on open, stale suppression, both-ends routability) | ✅ Proven (25 tests) | `DestinationPlannerViewModelTest` |
| Brick 8 introduces no navigation destination | ✅ Proven (1 test) | `DestinationsTest` |
| DI wiring resolves on all three composition roots | ✅ Proven on the shared container | `AppModulesTest`; desktop/iOS bind `Unavailable*` and are compile-verified |
| Selected vs. alternative polyline is distinguishable by more than colour | ✅ Compile-verified; visually unvalidated | `PlatformMapRenderer.android.kt` (colour + width + dash pattern) |
| **Live Google Places autocomplete** | ⚠️ Not run | No Places key; SDK is Android-only and bills per call, so no JVM test may touch it |
| **Live Google Routes `computeRoutes`** | ⚠️ Not run | No Routes key, and `ROUTES_MOBILE_RESTRICTION_VERIFIED` is unset — by design the provider sends nothing |
| **Desktop/iOS destination search or routing** | ⚠️ Honest unavailable by design | `UnavailableDestination*` bindings; no renderer or provider exists for these targets yet |
| Route geometry rendering on a device | ⚠️ Not visually validated | Needs a signed build + key; steps in `docs/PROJECT_STATUS.md` |

## 4. Known gaps and honest limitations

1. **The live Google path is not exercised.** This is the largest gap and it is deliberate: a client key in an APK must be restricted, and the restriction cannot be believed until it is confirmed against a real request. Until the owner sets `ROUTES_MOBILE_RESTRICTION_VERIFIED=true` (after that check), route calculation stays off with an explicit setup message rather than silently sending an unrestricted key.
2. **No desktop/iOS destination providers.** Both bind `UnavailableDestinationSearchRepository`/`UnavailableRouteProvider`/`UnavailableDestinationPlatformSupport` with a per-platform reason, so the shared UI shows an honest unavailable state — never a fabricated place list or a fake route.
3. **Selected/alternative polyline styling is compile-verified only.** The width/dash/colour differentiation is asserted in code, not on a screen.
4. **No new navigation destinations by design.** Search and preview are overlays; a regression test pins the route set so an accidental destination cannot slip in.
5. **No Firestore or live-location changes.** The 22-case rules matrix re-ran green purely as a regression guard.

## 5. Device acceptance steps (owner to run, needs a Places + Routes key)

1. **Prerequisite:** signed in, a configured Maps key (brick 3), plus a **Places** key and a **Routes** key in `secrets.properties` (see `secrets.properties.example`). Reinstall (`./gradlew :androidApp:installDebug`).
2. **Verify the honest fallback first:** with the Routes key absent *or* `ROUTES_MOBILE_RESTRICTION_VERIFIED` unset, search may still return suggestions but route preview must show the explicit setup message — **never a fabricated line on the map**.
3. Home map → search affordance → type ≥3 characters → real autocomplete suggestions appear after the 300 ms debounce; typing quickly must not show a stale older result over a newer one.
4. Select a suggestion → it resolves to real coordinates, the search surface hides, and the camera fits the point.
5. Choose **Use my location** → education card first (no system prompt on open) → system prompt → the origin is set and labelled honestly; deny → honest blocked state; deny-forever → blocked state with settings recovery; device location off → services-disabled state. **No permission prompt may appear merely by opening the map or the search overlay.**
6. With an origin and a destination, a real route draws on the map; the camera fits the whole line inside the padded viewport (search card top, preview card bottom). Switch travel mode → a genuinely different route is requested and drawn; the same mode must not re-request.
7. If the provider returns alternatives, selecting one swaps the drawn line; the alternative must read as distinct (thinner + dashed), not merely a different hue.
8. **Ride invariant:** throughout, no ride is started or ended (brick 6 state must be untouched) and no location-sharing session begins (brick 7). Back/close from the overlay dismisses it without ending anything.
9. **Privacy/logcat:** `adb logcat -d | grep -i riderapp` → no query text, no addresses, no place ids, no coordinates, no route geometry, no API key anywhere in app lines.
10. **Standard checks:** rotation, TalkBack labels/focus (search field, suggestions, Use my location, travel-mode choices, route options, retry), dark mode (map night style + overlay contrast), large font — nothing clipped.
11. **Desktop:** `./gradlew :composeApp:run` → search/route surfaces show the honest desktop-unavailable reason (no fake data). **iOS** (when Xcode exists): expected same pattern — unvalidated.
