# Verification Results — Brick 9: Active Navigation & Trip Recording

Date: 2026-10-16
Environment: macOS (darwin), Gradle 9.8.1, JDK 26 (launcher) / JDK 17 (compile), Android SDK 37, AGP 9.4.1, CMP 1.12.1, Kotlin 2.4.21.

## Scope

Brick 9 delivers the active-navigation session and device-local trip recording slices of blueprint 04, building directly on the brick-8 route preview (D-043) and the brick-6 active-ride state (D-039…D-041):

- **Navigation domain** (`feature/navigation/domain`): `NavigationSession` (process-wide singleton), pure `RouteProgressTracker` (projection, off-route hysteresis, honest linear-fraction ETA, discontinuity detection), and the provider-independent session models (`NavigationPhase`, `NavigationGuidance`, `TripProgress`, `NavigationBlocker`, `NavigationError`).
- **Trips domain** (`feature/trips/domain`): pure `TripRecorder` (pause-aware elapsed time, discontinuity drop, out-of-order rejection, single-use `finish`), `TripIds`, `TripUseCases`, and the local-only `TripStore` contract (`MAX_TRIPS = 100` retention).
- **Trips data** (`feature/trips/data`): manual `TripJsonCodec` (kotlinx-serialization runtime only — no compiler plugin, D-044), `JsonTripStore` (mutex-serialized, newest-first list envelope, honest corrupt/write-failure reporting), `LocalTripStorage` seam + `UnavailableLocalTripStorage`; Android `AndroidLocalTripStorage` (filesDir/trips.json with durability read-back check).
- **Navigation UI** (`feature/navigation/ui`): `NavigationViewModel` (suspend-core test seam; owns the foreground fix-stream collection; `onStartNavigation` is the only session-creating action), `NavigationScreen` (Idle/Active/Cancelled/Ended/Failed + guidance/trip cards, off-route banner, arrived card, blocker recovery, confirmation dialogs).
- **Trips UI** (`feature/trips/ui`): `TripHistoryViewModel`/`TripDetailViewModel` + `TripHistoryScreen`/`TripTripDetailScreen` (Loading/Empty/Error/Loaded; NotFound for a missing id; path not rendered on a map — honest gap).
- **Destination domain extension**: `RouteOption.steps: List<RouteStep>` with `RouteManeuver` (17 values, `Unknown` never guessed); `RoutesWire` permanently extended its field mask (same calculation as preview — the navigated route is byte-for-byte the previewed route) and parses steps/legs with static failure messages.
- **Wiring**: `Destination.Navigation`/`TripHistory`/`TripDetail` destinations + NavHost routes; "Start Navigation" button in the route-preview card; "Trips" button on Home; `RideViewModel.endCore` finalizes the navigation session before ending the ride; `navigationModule`/`tripsModule` in all three Koin containers; Android/desktop/iOS `LocalTripStorage` bindings.

Domain separation (blueprint 04 / D-044): a navigation session is NOT an active ride and NOT a recorded trip. Opening the map, the planner, a route preview, or the trip history creates none of the three. Only an explicit Start Navigation creates a session; only an explicit End (or a confirmed arrival) finalizes a trip; cancel discards the recording and leaves any active ride untouched.

## Honest gaps (documented, not deferred-to-nowhere)

- **Local-only storage on desktop/iOS**: `UnavailableLocalTripStorage` reports honest write failures. No trip is saved on those targets.
- **No re-routing**: off-route is surfaced as guidance; a genuine re-route requires a new explicit action. The session never silently swaps the route.
- **No fabricated steps/maneuvers/ETAs**: guidance fields are real or null; a route without steps navigates with distance-only guidance; ETA is a linear-fraction of the provider's own duration, labelled an estimate, and is null when the provider returned no duration.
- **Trip path not rendered on a map** in the trip-detail screen (honest gap; the samples are stored and the detail screen states this).
- **Foreground-only GPS** (D-042): leaving the screen stops collection; the session is finalized interrupted if the stream ends without a user End.
- **Route key gate (D-043) unchanged**: no bypass. The live Places/Routes path still needs an owner-verified restricted key.

## Verification evidence

All commands run from the repo root with `ANDROID_HOME="$HOME/Library/Android/sdk"`.

| Check | Command | Result |
|---|---|---|
| ktlintFormat | `./gradlew ktlintFormat` | BUILD SUCCESSFUL |
| ktlintCheck | `./gradlew ktlintCheck` | BUILD SUCCESSFUL |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest --rerun-tasks` | **556 tests, 0 failures** |
| Desktop tests | `./gradlew :composeApp:desktopTest --rerun-tasks` | **452 tests, 0 failures** |
| Android debug build | `./gradlew :androidApp:assembleDebug` | BUILD SUCCESSFUL |
| Android main compile | `./gradlew :composeApp:compileAndroidMain` | BUILD SUCCESSFUL |
| iOS arm64 compile | `./gradlew :composeApp:compileKotlinIosArm64` | BUILD SUCCESSFUL |
| iOS simulator compile | `./gradlew :composeApp:compileKotlinIosSimulatorArm64` | BUILD SUCCESSFUL |
| Firestore rules regression | `npm test` | **22/22 PASS** (demo project `demo-rider-rules-test` only) |

New Brick 9 test suites (all green on both JVM targets):

- `RouteProgressTest` — haversine accuracy, projection, remaining distance, arrival radius, off-route hysteresis band, honest ETA (null when no duration / no projection; scales with remaining fraction), discontinuity threshold (matches the named constant), active-step index, distance-to-step-end (end-index semantics), privacy (`toString` redacts coordinates).
- `TripRecorderTest` — construction invariants, geodesic accumulation, pause-aware elapsed time, idempotent pause/resume, paused/out-of-order/discontinuity rejections, single-use finish, planned-field carry-through, privacy.
- `TripIdsTest` — monotonic unique ids; ids never encode content.
- `TripJsonCodecTest` — full round-trip (all travel modes/outcomes, null planned fields, empty path); corrupt-data rejection for non-JSON, wrong schema version, missing fields, unknown enum values, out-of-range coordinates, negative distance; failure messages never contain the raw payload.
- `JsonTripStoreTest` — newest-first list, retention bound (drops oldest past `MAX_TRIPS`), duplicate-id rejection, get/delete, corrupt-store read fails whole list (never a fabricated empty), write failure → `StorageFailure`, `UnavailableLocalTripStorage` honest failures.
- `NavigationSessionTest` — start once / AlreadyActive / restart-after-terminal, first-fix transition + blocker clearing, stale-fix rejection, real step/ETA guidance, arrival, pause excluding samples and freezing time, cancel discarding the recording (no trip persisted), end finalizing exactly once with `Completed`, `finishInterrupted` with `Interrupted`, storage-failure still ends with an honest message, typed location failures never end the session on their own, privacy redaction.
- `NavigationViewModelTest` — opening the screen never starts a session (D-007); `onScreenOpened` re-attaches to a live session; `onStartNavigation` is the only creator; permission/services blockers surfaced (not failures); streamed fixes feed the session; stream completion finalizes an interrupted trip; pause/resume; end persists Completed; cancel discards; retry with granted permission; settings-opener delegation.
- `TripViewModelsTest` — empty history is a real Loaded state; store failure surfaces typed message; idempotent load/force; detail NotFound for a missing id; blank id short-circuits to NotFound.
- Updated: `RideViewModelTest` (NavigationSession constructor + end-navigates-first), `AppModulesTest` (navigationModule/tripsModule resolution incl. NavigationSession singleton + TripStore + LocalTripStorage), `DestinationsTest` (14-route set including navigation/trip-history/trip-detail), `RoutesWireTest` (extended field mask + 5 new step-parsing tests).

## Privacy / logging audit

- Every model embedding a coordinate or place name overrides `toString()` with redactions (`GeoPoint(<redacted>)`, place names as length-only, `TripSample(<redacted>)`).
- `NavigationError.toUserMessage()` and `TripError.toUserMessage()` are fixed strings; debug details are static and never carry payloads.
- Trip persistence failure is surfaced as "Navigation ended, but the trip couldn't be saved on this device." — the session still ends and the trip object is still returned so nothing genuinely recorded is lost in memory.
- No raw GPS, samples, place names, or coordinates reach `AppLogger` — logs carry counts, durations, outcomes, and error class names only (D-015/D-037 extended).

## Not run (honestly)

- **Live Places/Routes device path** — still blocked by the unverified route-key restriction (D-043). No change from brick 8.
- **iOS runtime** — compiles clean; no Xcode on this machine, so no device/simulator run.
- **Real-device navigation** — steps for the owner are in `docs/PROJECT_STATUS.md`.

## Toolchain note (D-044 detail)

kotlinx-serialization-json 1.9.0 runtime was moved from androidMain-only to **commonMain** because the brick-9 trip codec lives in commonMain and must compile on every target. The serialization **compiler plugin remains unapplied** — the codec uses only runtime `Json.parseToJsonElement` / `buildJsonObject` primitives, so no toolchain change is required and no `@Serializable` classes exist.

## Defects found and fixed during verification

1. **Haversine under-reported distances by ~57×** (`RouteProgress.kt`): the earth-radius constant was multiplied by `DEGREES_TO_RADIANS` an extra time, so a ~200 m segment measured as ~3.5 m and the arrival/off-route/discontinuity thresholds were all wrong. Fixed to use the WGS-84 mean radius in meters directly.
2. **`distanceToStepEndMeters` returned distance to the step START, not the END**: the function now takes the step's END route-point index (next step's start, or the last route point for the final step); `NavigationSession` computes and passes that end index.
3. **Step ids after a skipped undecodable step**: `parseSteps` now advances the provider step index for every step in the response (not only successfully parsed ones), so a skipped step keeps its original index and the surviving step keeps id `step-1` (stable within one route).
4. **RoutesWireTest JSON fixture had an extra closing brace** in the `routeJsonWithSteps` helper (malformed payload, production code was correct).
5. **`RideViewModelTest`/`AppModulesTest`** updated for the new `NavigationSession` constructor dependency (RideViewModel now takes the session so `endCore` can finalize navigation first).

## Manual device acceptance steps

See `docs/PROJECT_STATUS.md` "Manual device acceptance steps (Brick 9 — active navigation + trip recording)".

## Conclusion

Brick 9 is complete and verified on this machine: ktlint, Android host tests (556/556), desktop tests (452/452), Android debug build, iOS compiles, and the Firestore rules regression (22/22) are all green. The live Places/Routes device path and iOS runtime remain honestly unvalidated (unchanged from brick 8). Awaiting owner approval; next brick not started.
