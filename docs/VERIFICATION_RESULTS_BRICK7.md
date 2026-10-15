# Brick 7 Verification Results — Live Group Map & Real-Time Location Sharing

**Date:** 2026-10-15 (build/test + rules emulator matrix, this update)
**Machine:** macOS, Gradle 9.8.1, launcher JVM 26.0.1 (OpenJDK), Android SDK 37 (`platforms/android-37.0`; `ANDROID_HOME` pointed at `~/Library/Android/sdk` for the session), AGP 9.4.1, Kotlin 2.4.21, CMP 1.12.1, Firebase BoM 34.18.0; Node 26.5.0, npm 11.17.0, firebase-tools 15.33.0, @firebase/rules-unit-testing 5.0.2, firebase 12.19.0, Firestore emulator (standard edition, local cache)
**Scope:** Q-007 → D-042 (foreground-only sharing), liveLocation domain/session contract, `activeRides/{groupId}/locations/{uid}` schema + `firestore.rules` locations block, Android fused-location stream + Firestore repository, shared `LiveMapScreen`/`LiveMapViewModel` (consent, freshness, lifecycle), navigation + DI, emulator cases 17–22 — see `docs/DECISION_LOG.md` D-042.

## Summary

| Check | Command | Result |
|-------|---------|--------|
| Formatting | `./gradlew ktlintFormat` then `./gradlew ktlintCheck` | ✅ `BUILD SUCCESSFUL` (ktlint 1.8.0, `ktlint_official`) |
| Android debug assembly | `./gradlew :androidApp:assembleDebug` | ✅ `BUILD SUCCESSFUL` |
| Android KMP compile | `./gradlew :composeApp:compileAndroidMain` | ✅ `BUILD SUCCESSFUL` |
| Desktop compile | `./gradlew :composeApp:compileKotlinDesktop` | ✅ `BUILD SUCCESSFUL` |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest` | ✅ `BUILD SUCCESSFUL` — **324 tests, 0 failures, 0 errors** (brick 6 baseline 268 → +56) |
| Desktop tests | `./gradlew :composeApp:desktopTest` | ✅ `BUILD SUCCESSFUL` — **266 tests, 0 failures, 0 errors** (brick 6 baseline 225 → +41) |
| iOS klib compile | `./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64` | ✅ `BUILD SUCCESSFUL` |
| Firestore security rules (emulator) | `npm test` → `firebase emulators:exec --only firestore --project demo-rider-rules-test "node --test firestore-rules-tests/rules.test.js"` | ✅ **22/22 cases PASS, exit code 0** — brick 5 (1–11) + brick 6 (12–16) regression + new live-location cases 17–22 |
| iOS app link/run | — | ⚠️ Blocked: no Xcode (CommandLineTools only) |
| Live Firebase (Scenario B) | — | ⚠️ Not run: no `google-services.json` (correctly absent) |

Every row above was executed for this report (2026-10-15); the full Gradle chain and `npm test` both exited 0.

## 1. Q-007 → D-042 resolution

Q-007 ("background location execution policy") is **partially resolved: foreground only** (D-042). What ships in this brick:

- Explicit consent dialog before any collection; only the **foreground** permission is requested (`requestForegroundPermission()` — never `ACCESS_BACKGROUND_LOCATION`).
- No background service, no background modes, no collection while merely open.
- `onBackgrounded()` (lifecycle `ON_STOP`) stops the session **and deletes the rider's own location document** via `stopSharing(groupId)` — cleanup failure is logged (structured params only) but never surfaced as a fake success; `sharingOptedIn` stays true so `onForegrounded()` may resume after re-validating permission + active ride.
- `onForegrounded()` re-validates both gates and resumes only when both pass — no silent re-collection after permission loss or ride end.

**Still open:** background execution (a separate owner decision — permission model, foreground-service type, buffering). Nothing in this brick reads background location.

## 2. New test inventory

**commonTest (+41 shared — desktop 225→266, also counted on Android host):**

| Class | Tests | What it proves |
|---|---|---|
| `LiveLocationModelsTest` | 6 | Freshness boundaries exactly at Fresh/Stale/Expired windows; haversine distance (zero, symmetric, ~1° latitude ≈ 111 km, short hop ≈ 20 m threshold scale) |
| `LiveLocationPolicyTest` | 7 | Pure `shouldPublish`: first fix always; 5 s rate floor; 20 m movement after the floor; below-threshold movement gated until 30 s heartbeat; stationary heartbeat; out-of-order fix never regresses the store; exact-boundary heartbeat |
| `LiveShareSessionTest` | 9 | Typed pre-check failures (missing permission / disabled services / unsupported platform) **before any stream subscription**; `SessionStarted → Published* → Stopped/Failed` event contract; rate+movement gating end-to-end; stream failure and empty-completion map to honest `Failed` terminals; `stop()` mid-session terminates after the in-flight publish; `CancellationException` rethrown |
| `LiveMapViewModelTest` | 16 | Load **never starts sharing or requests permission** (D-042/D-007); empty-ready without an active ride; `RideError →` safe user message; blank id without storage access; consent → permission → session happy path; denied permission / disabled services leave sharing off with honest messages; explicit stop and **backgrounding delete the rider's own doc**; backgrounding while not sharing is a no-op; foreground resume re-validates permission+ride (permission loss and ride end do not silently re-collect); no opt-in → no resume; `buildLivePins` drops Expired, labels Fresh/Stale; observe failure surfaces a message without corrupting state |
| `AppModulesTest` (+1 → 8) | 1 | `liveMapModule` + `LiveMapViewModel` constructor injection + `LiveShareSession` singleton resolve from one container |
| `DestinationsTest` (+2 → 9) | 2 | `live-map/{groupId}` registered uniquely; `liveMapRoute()` fills the placeholder and is never itself registered |

**androidHostTest (+15):**

| Class | Tests | What it proves |
|---|---|---|
| `LiveLocationFirestoreMapsTest` | 15 | Round trip (millisecond timestamps, float accuracy); encoder emits exactly the rules-validated key set (no `updatedAt` — repository writes `serverTimestamp`); strict decoding (missing/wrong-typed fields throw, never default); **document id authoritative for uid** (a disagreeing stored `uid` is ignored); `mapFirestoreException` code matrix (PERMISSION_DENIED→`NotAuthorized`, UNAUTHENTICATED→`NotAuthenticated`, UNAVAILABLE/DEADLINE_EXCEEDED/ABORTED/RESOURCE_EXHAUSTED→`NetworkError`, `IOException`→`NetworkError`, else `Unknown`); `CancellationException` rethrown; **D-015 privacy: `activeRides/<gid>/locations/<uid>` paths in Firestore messages never reach `debugDetails`/`message`/`toString()`**; `SharedRiderLocation.toString()` carries `<redacted>`, never a coordinate |

**firestore-rules-tests (+6 cases, `node --test`; suite now 22):** cases 17–22 below, executed against the live emulator and the repository's real `firestore.rules`; cases 1–16 re-ran green as regression.

## 3. What is proven vs. designed-but-unexecuted

| Property | Status | Basis |
|---|---|---|
| Publish policy (5 s floor / 20 m / 30 s heartbeat), pure and deterministic | ✅ Proven (7 tests) | `LiveLocationPolicyTest` |
| Freshness classification + distance math | ✅ Proven (6 tests) | `LiveLocationModelsTest` |
| Session contract: pre-checks, event order, gating, honest terminals | ✅ Proven (9 tests) | `LiveShareSessionTest` |
| Foreground-only lifecycle (no permission/sharing on load; background deletes own doc; resume re-validates) | ✅ Proven (16 tests) | `LiveMapViewModelTest` |
| Firestore map encoding/decoding + error mapping + path privacy | ✅ Proven (15 host tests) | `LiveLocationFirestoreMapsTest` |
| DI wiring on all three composition roots | ✅ Proven | `AppModulesTest` — all roots call the same `liveMapModule(logger)` |
| Formatting / assembly / iOS klib compile | ✅ Proven | suite above |
| **Publish authorization: self-only, schema, coords, `updatedAt == request.time`, generation** | ✅ **Proven on the emulator (2026-10-15)** | Cases 17–18 |
| **List membership + page bound; per-doc generation on `get`; no parent enumeration** | ✅ **Proven on the emulator (2026-10-15)** | Case 19 |
| **5 s write rate limit; generation immutable on update; create unaffected** | ✅ **Proven on the emulator (2026-10-15)** | Case 20 |
| **Self-only delete that survives ride end; ride-end/restart generation isolation** | ✅ **Proven on the emulator (2026-10-15)** | Cases 21–22 |
| **Brick 5 + 6 rules regression (cases 1–16)** | ✅ **Re-proven (2026-10-15)** | Full suite 22/22 in one run |
| Real fused-location stream end-to-end on a device | ⚠️ Not run | Needs a device/emulator with Play services (manual steps) |
| Live end-to-end publish/read on a real project | ⚠️ Not run | Needs `google-services.json` (owner) |
| iOS/desktop behavior at runtime | ⚠️ Honest `Unavailable*` by construction | klibs compile; no simulator/Xcode |

## 4. Firestore Security Rules — executed emulator matrix (2026-10-15)

The harness (`firestore-rules-tests/`, demo-only project id, loads the repo's real `firestore.rules`, fixtures seeded only through `withSecurityRulesDisabled`) gained six live-location cases. Run with `npm test` at the repo root (prerequisites and isolation guarantees documented in `docs/VERIFICATION_RESULTS_BRICK5.md` §4 — unchanged). Fixture groups `g30`–`g35`; users ALICE/BOB (members), CAROL (non-member).

### Results — every case PASS (22/22 with brick 5 + 6 regression matrices)

| # | Case | Result | Key assertions exercised |
|---|---|---|---|
| 17 | Live publish: member writes own doc; unauth/non-member/other-uid denied | ✅ PASS | Member publishes own document (exact schema, valid coords, server time); unauthenticated/non-member writes denied; path `uid != auth.uid` denied; path `uid != data.uid` denied; unauth/non-member **reads** denied; member reads another member's doc (audience = group) allowed |
| 18 | Live publish validation: schema, coords, updatedAt, generation | ✅ PASS | Latitude/longitude out of range denied; extra key denied; missing key denied; client-chosen `updatedAt` denied (must be `request.time`); wrong `rideStartedAt` generation denied; **no active ride → deny** (missing-ride `get()` faults, never an empty live map); valid publish allowed |
| 19 | Live read: member list allowed (generation client-pinned); get generation-checked; non-member denied | ✅ PASS | Member generation-pinned list allowed (returns only current-gen docs); a made-up generation pin returns empty (allowed); unfiltered list allowed-with-caveat (documented D-042 limitation); non-member and unauthenticated list denied; member `get` of current-gen doc allowed; **`get` of previous-generation doc denied** (rules-checked); parent `activeRides` enumeration denied |
| 20 | Live rate limit: update <5 s denied; aged update allowed; create unaffected | ✅ PASS | First publish (create) not rate-limited; immediate update denied; update after `request.time - updatedAt >= 5 s` allowed; **generation change on update denied** (immutable) |
| 21 | Live delete: own cleanup allowed even after ride end; others/unauth denied | ✅ PASS | Deleting another member's doc denied; unauthenticated delete denied; non-member delete denied; **own delete allowed with no ride document at all** (cleanup survives ride end) |
| 22 | Live ride-end + restart: old-generation docs invisible to new ride; publish requires new gen | ✅ PASS | Publish while a ride is current allowed; publish with **no active ride** denied; stop-sharing cleanup works rideless; after restart with a new `startedAt`, publishing the **old** generation denied and the **new** generation allowed (fresh create, latest-value-only); a generation-pinned query returns only new-gen docs |

Suite output: `tests 22 / pass 22 / fail 0`, `Script exited successfully (code 0)`.

### Emulator-verified vs. still unverified

- **Verified here (emulator):** the rules file compiles; bricks 5–6 matrices unchanged (1–16); the documented brick 7 allow/deny matrix; self-only publish/delete; schema/coordinate/`updatedAt`/generation validation; the 5 s rate limit under real `request.time` evaluation (seeded `updatedAt` — the emulator has no clock control); ride-end → restart generation isolation.
- **Not verified here:** live Firebase integration (needs owner `google-services.json` — Scenario B), real device/emulator behavior of the fused stream, iOS runtime (no Xcode), background execution (not implemented by design).

### Documented rules limitations (accepted, D-042)

1. **`list` cannot enforce generation** — Firestore rules cannot inspect query `where`-filters, and `resource` is not bound for `list`; attempting a per-document check faults (verified). Mitigation: the app always pins `rideStartedAt` in its query, `get` enforces generation per document, and self-only delete cleans up after each author. A member sending a deliberately unfiltered list could briefly read same-group leftovers; no cross-group leak is possible.
2. **Delete + recreate bypasses the update rate limit** — creates have no prior state to compare. Accepted: no history is kept and recreate still enforces `updatedAt == request.time` and generation.
3. **Emulator has no clock control** — rate-limit tests seed `updatedAt` to an aged value via privileged fixture rather than waiting real seconds.

## 5. Privacy audit (D-015) — evidence

`grep -rn 'logger\.' …/feature/liveLocation/` shows only structured params: `groupId`, `uid`, `error` (class name / `describe(...)` of a typed error). No call site passes `Throwable.message`, coordinates, accuracy, or any location payload; comments state the invariant at each site. `LiveLocationFirestoreMaps.mapFirestoreException` copies only `Code.name`/class name — never the message, because Firestore messages embed `activeRides/<groupId>/locations/<uid>` paths (regression-tested: `documentPathsInMessagesNeverReachDebugDetails`, `nonFirestoreMessagesNeverReachDebugDetailsEither`). `SharedRiderLocation.toString()` inherits `GeoPoint`'s `<redacted>` (regression-tested). Only the **foreground** permission is requested anywhere in the feature (`requestForegroundPermission()`); grep confirms no `ACCESS_BACKGROUND_LOCATION`/background-service imports in `feature/liveLocation/`.

## 6. Formatting pass

`ktlintFormat` ran green; `ktlintCheck` passed all source sets including the brick 7 files (alias-import ordering, multiline-expression and trailing-compliance rules applied during the session).

## 7. Known limitations carried into the completion report

- **Foreground-only sharing (D-042)** — background execution remains open; no background permission, service, or buffering exists or is claimed.
- Background cleanup failure (document delete on `ON_STOP`) is logged as a warning only — the doc lingers until the author's next stop or ride end; stale docs age out to Expired and are not rendered.
- Rules `list` cannot enforce generation (§4 limitation 1); delete+recreate bypasses the update rate limit (§4 limitation 2) — both accepted and documented.
- Real fused-location stream and live publish/read are device/Scenario-B blocked — the stream logic is proven against fakes only (`ControlledStreamProvider`, `FakeLocationProvider`).
- Desktop/iOS remain honest `Unavailable*` bindings with per-platform reason constants; runtime unvalidated (no simulator/Xcode).
- One ride membership = one live map; no chat, SOS, route search, trip recording, or scheduled cleanup in this brick (deliberate non-goals).
- `LiveMapScreen` uses `androidx.lifecycle.compose.LocalLifecycleOwner` + `LifecycleEventObserver` — the observer wiring itself is untested by automated tests (state transitions it triggers are covered in `LiveMapViewModelTest`).

## 8. Suggested commit message (not committed)

```
feat: Brick 7 live group map — foreground-only location sharing, schema, rules, shared UI

- Q-007 -> D-042: foreground-only sharing; consent gate; backgrounding
  stops the session AND deletes the rider's own doc; foreground resume
  re-validates permission + active ride; no background permission/service.
- Domain: SharedRiderLocation/LocationFreshness/freshnessAt/distanceMeters,
  LiveLocationError, LiveLocationRepository, LiveLocationPolicy (5s floor /
  20m movement / 30s heartbeat), LiveShareSession (pre-checks, event
  contract, honest Failed terminals); Unavailable impls for desktop/iOS.
- Schema + rules: activeRides/{groupId}/locations/{uid} — self-only
  publish (schema/coords/updatedAt==request.time/generation), 5s update
  rate limit, generation-immutable update, self-only delete that survives
  ride end, member get with generation check, member list + <=500 bound;
  default-deny and bricks 4-6 rules untouched.
- Android: AndroidLocationStreamProvider (fused, foreground-only),
  FirebaseLiveLocationRepository + LiveLocationFirestoreMaps explicit
  encoding + code-name-only error mapping (path privacy).
- Shared UI: LiveMapScreen/LiveMapViewModel — consent dialog, sharing
  controls, member list with Fresh/Stale text labels (Expired not
  rendered), lifecycle observer; Destination.LiveMap + Open live map
  from the ride screen; liveMapModule on all three roots.
- Tests: +41 shared (policy/models/session/ViewModel/DI/nav), +15
  androidHost (maps/privacy regressions); emulator matrix extended with
  cases 17-22 — 22/22 PASS (bricks 5-6 regression included).
- Verified: ktlint, :androidApp:assembleDebug, compileAndroidMain, desktop,
  testAndroidHostTest 324, desktopTest 266, iOS klibs, npm test 22/22.
```
