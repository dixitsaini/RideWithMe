# Brick 6 Verification Results — Active Ride Lifecycle

**Date:** 2026-10-15 (build/test + rules emulator matrix, this update)
**Machine:** macOS, Gradle 9.8.1, launcher JVM 26.0.1 (OpenJDK), Android SDK 37 (`platforms/android-37.0`; `ANDROID_HOME` pointed at `~/Library/Android/sdk` for the session), AGP 9.4.1, Kotlin 2.4.21, CMP 1.12.1, Firebase BoM 34.18.0; Node 26.5.0, npm 11.17.0, firebase-tools 15.33.0, @firebase/rules-unit-testing 5.0.2, firebase 12.19.0, Firestore emulator (standard edition, local cache)
**Scope:** active-ride domain/ViewModel/shared screen/navigation/DI, Android Firestore transactions, `firestore.rules` activeRides block, emulator cases 12–16 — see `docs/adr/ADR-013_ACTIVE_RIDE_LIFECYCLE.md`.

## Summary

| Check | Command | Result |
|-------|---------|--------|
| Formatting | `./gradlew ktlintFormat` then `./gradlew ktlintCheck` | ✅ `BUILD SUCCESSFUL` (ktlint 1.8.0, `ktlint_official`; format pass made no further changes after the initial write) |
| Android debug assembly | `./gradlew :androidApp:assembleDebug` | ✅ `BUILD SUCCESSFUL` |
| Android KMP compile | `./gradlew :composeApp:compileAndroidMain` | ✅ `BUILD SUCCESSFUL` |
| Desktop compile | `./gradlew :composeApp:compileKotlinDesktop` | ✅ `BUILD SUCCESSFUL` |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest` | ✅ `BUILD SUCCESSFUL` — **268 tests, 0 failures, 0 errors** (brick 5 baseline 213 → +55) |
| Desktop tests | `./gradlew :composeApp:desktopTest` | ✅ `BUILD SUCCESSFUL` — **225 tests, 0 failures, 0 errors** (brick 5 baseline 185 → +40) |
| iOS klib compile | `./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64` | ✅ `BUILD SUCCESSFUL` |
| Firestore security rules (emulator) | `npm test` → `firebase emulators:exec --only firestore --project demo-rider-rules-test "node --test firestore-rules-tests/rules.test.js"` | ✅ **16/16 cases PASS, exit code 0** — brick 5 matrix (1–11) green as regression + new ride cases 12–16; **two test-harness defects found & fixed first, see §4** |
| iOS app link/run | — | ⚠️ Blocked: no Xcode (CommandLineTools only) |
| Live Firebase (Scenario B) | — | ⚠️ Not run: no `google-services.json` (correctly absent) |

Note: `node_modules/` was absent on this machine and was installed with `npm ci` (exact lockfile versions; nothing global). The first emulator run surfaced the two §4 defects; both were fixed and the full 16-case matrix re-run green.

## 1. New test inventory

**commonTest (+40 on desktop, also counted on Android host):**

| Class | Tests | What it proves |
|---|---|---|
| `RideModelsTest` | 6 | `ActiveRide`/`RideStartResult` construction + equality; every `RideError.toUserMessage()` is non-empty and never contains `debugDetails`; `PlatformUnavailable` carries the reason; `RIDE_GROUP_ID_MAX_LENGTH` |
| `RideUseCasesTest` | 17 | Signed-out gates reject get/start/end **before** any repository call; blank/oversized/malformed group ids rejected with `InvalidGroupId`; trimmed ids validated then passed through; `startedByName` comes from the authenticated profile (never fabricated; `null` when the profile has none); repository failures propagate unchanged; user messages never contain `debugDetails`; includes the shared `FakeRideRepository` |
| `RideViewModelTest` | 14 | Load resolves authoritative state (ride present / absent / failure → recoverable error); **load never starts (D-007 — `startCalls == 0`)**; repeated load for the same group is idempotent unless forced; explicit start/end only — public wrappers ignore duplicate submissions and no-op states; idempotent start/end produce the honest messages; failures keep the prior state; blank id → error without storage access; `clearMessage` |
| `AppModulesTest` (+1 → 7) | 1 | `ridesModule` + single `RideRepository` platform binding + `RideUseCases` + `RideViewModel` resolve from one container with factory semantics |
| `DestinationsTest` (+2 → 7) | 2 | `ride/{groupId}` registered with a unique route; `rideRoute()` fills the placeholder and is never itself registered |

**androidHostTest (+15):**

| Class | Tests | What it proves |
|---|---|---|
| `RideFirestoreMapsTest` | 15 | Round-trip encode/decode incl. nanosecond timestamp precision and null `startedByName`; document-id authoritative for `groupId` (a disagreeing stored field is ignored); **strict decoding** — missing/wrong-typed fields throw instead of defaulting; exact 4-key schema with **no `status`/`endedAt` fields**; `mapFirestoreException` code→error matrix (PERMISSION_DENIED→`NotAuthorized`, UNAUTHENTICATED→`NotAuthenticated`, UNAVAILABLE/DEADLINE_EXCEEDED/ABORTED/RESOURCE_EXHAUSTED→`NetworkError`, `IOException`→`NetworkError`, else `Unknown`); **`CancellationException` rethrown**; **D-015 privacy: Firestore messages embedding `activeRides/<groupId>` never reach `debugDetails`, `message`, or `toString()`** (class/code name only) |

**firestore-rules-tests (+5 cases, `node --test`; suite now 16):** the §4 cases 12–16, executed against the live emulator and the repository's real `firestore.rules`; cases 1–11 re-ran green as a brick 5 regression guard.

## 2. Privacy audit (D-015) — evidence

`grep -rn 'logger\.' composeApp/src/*Main/kotlin/com/riderapp/app/feature/ride/` shows only structured params: `uid`, `groupId`, `operation`, `error` (class name / `toUserMessage()` only). No call site passes a `Throwable.message`, coordinates, or any ride payload; `RideUseCases` comments the invariant at each start/end site. `RideFirestoreMaps.mapFirestoreException` copies only `Code.name` (or the exception class name) — never the message, because Firestore messages embed document paths (`activeRides/<groupId>`). Regression-tested in `RideFirestoreMapsTest.documentPathsInMessagesNeverReachDebugDetails` and `nonFirestoreMessagesNeverReachDebugDetailsEither`. No location permission is requested anywhere in the ride feature (grep-verified: no permission/location imports in `feature/ride/`).

## 3. What is proven vs. designed-but-unexecuted

| Property | Status | Basis |
|---|---|---|
| Domain/use-case gates (signed-out, malformed id, honest name, failure propagation) | ✅ Proven (17 + 6 tests) | `RideUseCasesTest`/`RideModelsTest` on desktop + Android host JVM |
| ViewModel state machine incl. load-never-starts and idempotent messaging | ✅ Proven (14 tests) | `RideViewModelTest` (core-twin seam + one Main-routed wrapper test) |
| Firestore map encoding/decoding + error mapping + path privacy | ✅ Proven (15 host tests) | `RideFirestoreMapsTest` |
| DI wiring on all three composition roots | ✅ Proven | `AppModulesTest` (shared) — all roots call the same `ridesModule(logger)` |
| Formatting / assembly / iOS klib compile | ✅ Proven | suite above |
| **Start-once / update-denied / restart-after-absence** | ✅ **Proven on the emulator (2026-10-15)** | Cases 13–15: valid create allowed; forged shape/extra keys/groupId mismatch/non-member/unauth denied; second create denied; update denied; malicious always-set transaction denied; idempotent app transaction returns existing, doc untouched |
| **End authorization follows current membership (any member; starter may leave)** | ✅ **Proven on the emulator (2026-10-15)** | Case 16: non-starter member ends; starter who left can neither read nor end; owner (non-starter) ends the orphaned ride; restart after absence |
| **Read scoping, no list enumeration, not-found for members' absent rides** | ✅ **Proven on the emulator (2026-10-15)** | Case 12 |
| **Brick 5 rules regression (cases 1–11)** | ✅ **Re-proven (2026-10-15)** | Full suite 16/16 in one run |
| Live end-to-end start/end on a real project | ⚠️ Not run | Needs `google-services.json` (owner) |
| iOS/desktop behavior at runtime | ⚠️ Honest `PlatformUnavailable` by construction | klibs compile; no simulator/Xcode |

## 4. Firestore Security Rules — executed emulator matrix (2026-10-15)

The brick 5 harness (`firestore-rules-tests/`, demo-only project id, loads the repo's real `firestore.rules`, fixtures seeded only through `withSecurityRulesDisabled`) gained five ride cases. Run with `npm test` at the repo root (prerequisites and isolation guarantees are documented in `docs/VERIFICATION_RESULTS_BRICK5.md` §4 — unchanged). Fixture groups: `g20` (read scoping), `g21` (start validation/start-once), `g22` (end/membership changes); users ALICE (owner), BOB (member), CAROL (non-member of the ride groups).

### Results — every case PASS (16/16 with the brick 5 regression matrix)

| # | Case | Result | Key assertions exercised |
|---|---|---|---|
| 12 | Ride read scoping: members only, no list enumeration, missing reads as none | ✅ PASS | Member (non-starter) and starter/owner `get` allowed; non-member and unauthenticated denied; `list` denied for everyone; a member reading a group's **absent** ride document gets `exists() == false` (not a denial) |
| 13 | Ride start validation: valid member create; forged/invalid/non-member denied | ✅ PASS | All invalid attempts happen while `g21` has no ride, so each denial comes from the create rule: forged `startedBy` (claims another uid), extra `status` key, `groupId` field ≠ document id, non-timestamp `startedAt`, missing `startedBy`, non-member caller, unauthenticated; then a valid member create with exact schema allowed (null `startedByName` also permitted) |
| 14 | Ride start-once: second create cannot overwrite; app transaction returns existing | ✅ PASS | Second plain create denied for either member; any field update denied; malicious always-set transaction denied; **app-shaped transaction** (read-first, no write when existing) allowed and returns `{created:false}` with the original `startedBy`/`startedByName` untouched |
| 15 | Ride end and lifecycle: member delete; unauth/non-member denied; restart after absence | ✅ PASS | Non-member and unauthenticated delete denied; a current member who is **not** the starter deletes the ride; subsequent member read sees absence; idempotent re-end of the absent document is a no-op returning `ended: null`; restart create allowed after absence (nullable name); new ride still immutable |
| 16 | Ride membership changes: authorization follows current membership | ✅ PASS | Member ends another member's ride; starter starts then **leaves the group** (brick 5 leave rules) — the departed starter is denied both read and end; the owner (current member, never the starter) ends the orphaned ride; a fresh ride starts once the document is absent |

Suite output: `tests 16 / pass 16 / fail 0`, `Script exited successfully (code 0)`.

### Test-harness defects found and fixed (both in `rules.test.js`, not in `firestore.rules`)

**T1 — "missing ride reads as none" used a group the caller does not belong to.** Case 12 originally read `activeRides/g20missing` as BOB to prove not-found semantics. But the document id **is** the groupId, so `g20missing` is a group BOB has no membership for: the `isMember` check correctly denies and Firestore returns PERMISSION_DENIED, not a missing snapshot. The rule behavior was right; the fixture was wrong. Fix: read the absent ride of a **real** group the caller belongs to (`g21`, which has no ride until case 13) — that is the scenario the app actually encounters. The rules comment was tightened to state the not-found guarantee precisely (it holds for groups the caller belongs to; unauthorized groupIds are denied — no existence probing).

**T2 — `withSecurityRulesDisabled` does not return the callback's value.** In `@firebase/rules-unit-testing` v5 the environment method `await callback(context)`s then returns `undefined` (and eagerly invalidates the context). Case 14 originally did `const after = await privileged((db) => getDoc(...))` and crashed on `after.data()`. Fix: run the assertions **inside** the privileged callback, which is also the only correct usage (the context dies when the callback returns).

Regression policy: both were test-side; `firestore.rules` semantics were verified unchanged by the full 16/16 re-run (all previously passing cases re-executed).

### Emulator-verified vs. still unverified

- **Verified here (emulator):** the rules file compiles; the brick 5 matrix is unchanged (1–11); the documented brick 6 allow/deny matrix; start-once under real create/update evaluation; end authorization under real membership changes; idempotent transaction shapes; access-call budgets.
- **Not verified here:** live Firebase integration (needs owner `google-services.json` — Scenario B), behavior on real devices, iOS runtime (no Xcode), and anything about ride duration/telemetry/GPS (not in this brick's schema).

## 5. Formatting pass

`ktlintFormat` ran green with no residual changes; `ktlintCheck` passed all source sets (brick 6 files included).

## 6. Known limitations carried into the completion report

- No ride duration/telemetry/GPS/location sharing in this brick — schema holds only lifecycle facts (later bricks, Q-007 first for background policy).
- Per-group uniqueness only: no global one-active-ride-per-user constraint (deliberate).
- Offline start may hold the busy indicator until the transaction acks (no local-ack illusion); duplicate rapid taps are UX-guarded (button disabled + in-flight guard) — the real boundary is the rules, which the emulator proves.
- Reading the ride of a **nonexistent/unauthorized groupId** is a denial, not "not found" (membership `exists()` semantics) — intentional, no existence probing; the app only reads rides for groups reached through membership.
- `startedByName` is a start-time snapshot and can go stale if the profile later changes.
- Desktop/iOS remain honest `UnavailableRideRepository` bindings; runtime unvalidated (no simulator/Xcode).
- Scenario B (live Firebase) remains blocked on owner config — unchanged from bricks 4–5.

## 7. Suggested commit message (not committed)

```
feat: Brick 6 active ride lifecycle — schema, rules, transactions, shared UI

- Domain: ActiveRide/RideStartResult/RideError, RideRepository contract,
  RideUseCases (auth gate, id validation, honest startedByName, privacy-safe
  logs); UnavailableRideRepository for desktop/iOS.
- Firestore schema activeRides/{groupId}: existence == active; no status field;
  update always denied; end = delete; per-group uniqueness; any current member
  may end (starter may leave). firestore.rules: member-only get/list-denied,
  exact-schema create, unconditional update-deny, member delete; default-deny
  and bricks 4-5 rules untouched.
- Android: FirebaseRideRepository read-first start/end transactions (idempotent
  retry/already-ended), RideFirestoreMaps explicit encoding + code-name-only
  error mapping (path privacy).
- Shared UI: RideScreen/RideViewModel — load-only on open (D-007), explicit
  confirmed end (D-008), honest "already running/already ended" messages;
  Destination.Ride + Open ride from group details; ridesModule on all roots.
- Tests: +40 shared (models/use cases/ViewModel incl. load-never-starts),
  +15 androidHost (maps/privacy regressions); emulator rules matrix extended
  with cases 12-16 — 16/16 PASS (brick 5 regression included); two
  test-harness defects fixed (wrong fixture group; privileged-callback return).
- Verified: ktlint, :androidApp:assembleDebug, compileAndroidMain, desktop,
  testAndroidHostTest 268, desktopTest 225, iOS klibs, npm test 16/16.
```
