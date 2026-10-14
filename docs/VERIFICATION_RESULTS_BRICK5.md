# Brick 5 Verification Results — Groups & Membership Foundation

**Date:** 2026-10-13 (build/test); **2026-10-14 — Firestore Security Rules emulator matrix executed (this update)**
**Machine:** macOS, Gradle 9.8.1, launcher JVM 26.0.1, Android SDK 37, AGP 9.4.1, Kotlin 2.4.21, CMP 1.12.1, Firebase BoM 34.18.0; Node 26.5.0, npm 11.17.0, firebase-tools 15.33.0, @firebase/rules-unit-testing 5.0.2, firebase 12.19.0, Firestore emulator (standard edition, downloaded on first run)
**Scope:** groups/members/invitations (domain, ViewModels, shared screens, navigation, Android Firestore layer, platform DI, security rules, tests) — see `docs/adr/ADR-012_GROUPS_AND_MEMBERSHIP.md`.

## Summary

| Check | Command | Result |
|-------|---------|--------|
| Formatting | `./gradlew ktlintFormat` then `./gradlew ktlintCheck` | ✅ `BUILD SUCCESSFUL` (ktlint 1.8.0, `ktlint_official`; format pass rewrote 13 brick-5 files, then the full suite was re-run green; re-verified 2026-10-14) |
| Android debug assembly | `./gradlew :androidApp:assembleDebug` | ✅ `BUILD SUCCESSFUL` → `androidApp-debug.apk` (re-run with `--rerun-tasks` 2026-10-14) |
| Android KMP compile | `./gradlew :composeApp:compileAndroidMain` | ✅ `BUILD SUCCESSFUL` |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest` | ✅ `BUILD SUCCESSFUL` — **213 tests, 0 failures, 0 errors** (re-run with `--rerun-tasks` 2026-10-14) |
| Desktop compile + tests | `./gradlew :composeApp:desktopTest` | ✅ `BUILD SUCCESSFUL` — **185 tests, 0 failures, 0 errors** (re-run with `--rerun-tasks` 2026-10-14) |
| iOS klib compile | `./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64` | ✅ `BUILD SUCCESSFUL` (2026-10-13; not re-run on 2026-10-14 — no Kotlin sources changed) |
| Firestore security rules (emulator) | `npm test` → `firebase emulators:exec --only firestore --project demo-rider-rules-test "node --test firestore-rules-tests/rules.test.js"` | ✅ **11/11 cases PASS, exit code 0** (2026-10-14) — **two defects found and fixed first, see §4** |
| iOS app link/run | — | ⚠️ Blocked: no Xcode (CommandLineTools only) |
| Live Firebase (Scenario B) | — | ⚠️ Not run: no `google-services.json` (correctly absent; tracked example only) |

The eight-command Gradle suite and the rules matrix are separate verifications: the emulator run exercises the **actual `firestore.rules` file against the Firestore emulator**; it is not a live-Firebase integration test and not a device test.

## 1. New test inventory

**commonTest (+53 on desktop, also counted on Android host):**

| Class | Tests | What it proves |
|---|---|---|
| `GroupModelsTest` | 17 | Invitation lifecycle math (`isRedeemableAt`/`isExpiredAt`/`displayStatusAt`), role capabilities (`OWNER` can invite/cannot leave, `MEMBER` inverse), derived `memberCount`, every `GroupError.toUserMessage()` is non-empty and never contains codes/UIDs, full `GroupPolicy` matrix (redemption/leave/invite decisions) |
| `GroupUseCasesTest` | 24 | Policy pre-checks fire **before** any repository call (owner-can't-leave, member-cannot-invite, signed-out gates, malformed-code gate); `showInvitation` reuses an active code instead of minting; clock-injected 7-day TTL; normalized codes reach the repository (`0123456789ab` → `0123456789AB`); repository failures propagate unchanged; user message never contains `debugDetails` |
| `InvitationCodesTest` | 9 | `normalize` (trim/uppercase/O→0/I,L→1, drop non-alphabet incl. `U`), `isValid` length/alphabet rules, `deriveCode` low-5-bits mapping incl. negative bytes (`0xFF` → `Z`), caller-supplied randomness wiring, alphabet is 32 unique look-alike-free symbols |
| `AppModulesTest` (+1 → 6) | 1 | `groupsModule` + `GroupRepository`/`InvitationRepository` platform bindings + `GroupUseCases` + all 3 ViewModels resolve from one container with factory semantics |
| `DestinationsTest` (+2 → 5) | 2 | `groups` / `create-or-join-group` / `group-details/{groupId}` registered with unique routes; `groupDetailsRoute()` fills the placeholder |

**androidHostTest (+17):**

| Class | Tests | What it proves |
|---|---|---|
| `GroupFirestoreMapsTest` | 17 | Round-trip encoding of all three schemas (incl. nanosecond timestamp precision); document-id-as-authoritative-id; **strict decoding** — missing/wrong-typed/invalid-enum fields throw instead of defaulting; `mapFirestoreException` code→error matrix (PERMISSION_DENIED→`NotAuthorized`, UNAUTHENTICATED→`NotAuthenticated`, UNAVAILABLE/DEADLINE_EXCEEDED/ABORTED/RESOURCE_EXHAUSTED→`NetworkError`, else `Unknown`, `IOException`→`NetworkError`); **`CancellationException` rethrown**; **D-015 privacy: a Firestore message embedding `invitations/<secret-code>` never reaches `debugDetails`, `message`, or `toString()`** |

**firestore-rules-tests (new 2026-10-14, `node --test`, 11 top-level cases ≈ 70 assertions):** the §4 matrix below, against the live emulator and the repository's real `firestore.rules`.

## 2. Privacy audit (D-015) — evidence

`grep -rn 'logger\.' composeApp/src/*Main/kotlin/com/riderapp/app/feature/groups/` shows every structured param: `uid`, `groupId`, `operation`, `error` (class name / `toUserMessage()` only), `nameLength`, `codeLength`, `reason` (policy `toString()`). No call site passes an invitation code, a `Throwable.message`, or any raw payload; a targeted grep for code/message params in group log calls returns **no matches**. `GroupUseCases` comments the invariant at each mint/redemption site ("The code itself is a credential and is never logged"), and `GroupFirestoreMaps.mapFirestoreException` copies only `code.name` — never the exception message, because a `NOT_FOUND` message for an invitation **is** its secret path. Regression-tested in `GroupFirestoreMapsTest.invitationCodesInMessagesNeverReachDebugDetails`.

## 3. What is proven vs. designed-but-unexecuted

| Property | Status | Basis |
|---|---|---|
| Domain policy (owner-can't-leave, member-can't-invite, expiry, single-use *decision logic*) | ✅ Proven (53 new shared tests) | Pure `GroupPolicy`/`GroupModels` executed on desktop + Android host JVM |
| Use-case gates & pre-network rejection | ✅ Proven | `GroupUseCasesTest` asserts repository call counts stay 0 |
| Firestore map encoding/decoding + error mapping | ✅ Proven (17 host tests) | `GroupFirestoreMapsTest`, incl. privacy regression |
| DI wiring on all three composition roots | ✅ Proven | `AppModulesTest` (shared) — desktop/iOS/Android roots call the same `groupsModule(logger)` |
| Formatting / assembly / iOS klib compile | ✅ Proven | suite above |
| **Single-use redemption coupling** (invitation `ACCEPTED` ⇔ member created in one request; replay denied) | ✅ **Proven on the emulator (2026-10-14)** | Cases 4 + 5: app-shaped transaction allowed; partial writes, pre-state `ACCEPTED`/`REVOKED`/expired, unknown code, cross-code burn, and raw replay batches all denied |
| **Security rules behavior overall** (allow/deny matrix, default-deny, Brick 4 `users` block, budgets) | ✅ **Proven on the emulator (2026-10-14)** | §4: 11/11 PASS; two real defects found and fixed first |
| Live end-to-end create/join/leave/revoke on a real project | ⚠️ Not run | Needs `google-services.json` (owner) |
| iOS/desktop behavior at runtime | ⚠️ Honest `PlatformUnavailable` by construction | klib compiles; no simulator/Xcode |

## 4. Firestore Security Rules — executed emulator matrix (2026-10-14)

The 2026-10-13 gap ("owner decision: skip — document") is **closed**: the owner's 2026-10-14 Brick 5.1 task directed execution of the matrix against the real rules. The 11 cases below are the same cases that were documented in §4 of the previous revision — none replaced, omitted, or weakened.

### How to run

```bash
# one-time (repo root; installs firebase-tools + rules-unit-testing locally —
# node_modules/ is gitignored; nothing is installed globally)
npm install

# run the full matrix; starts the emulator, runs, stops it, exit code = result
npm test
# equivalent to:
#   npx firebase emulators:exec --only firestore \
#     --project demo-rider-rules-test \
#     "node --test firestore-rules-tests/rules.test.js"
```

**Prerequisites:** Node ≥ 18 (26.5.0 used) + npm; a JDK on PATH for the emulator (26.0.1 used); network on first run (firebase-tools downloads the Firestore emulator JAR into the user cache); ports 8080/9150 free.

**Isolation guarantees:** project id `demo-rider-rules-test` — the `demo-` prefix is reserved; the SDK and CLI refuse to talk to production with it. `emulators:exec` starts and stops the local emulator around the test process and returns non-zero if any case fails (verified: a deliberately un-fixed rules run exited 1). The suite loads the repository's actual `firestore.rules`; fixtures are seeded only through `withSecurityRulesDisabled` (privileged test setup), never through the client permissions under evaluation. No deploy commands exist in the harness; nothing was deployed.

### Results — every case PASS

| # | Case (as documented) | Result | Key assertions exercised |
|---|---|---|---|
| 1 | Read scoping: groups/members | ✅ PASS | Non-member `get`/`list` on `groups` & `members` denied; member & owner `get` allowed; `list` on `groups` denied for everyone; unauthenticated denied; members list by `groupId` (fellow member/owner) and by own `uid` allowed |
| 2 | Group create validation; update/delete denied | ✅ PASS | Valid create allowed; `ownerUid != caller`, extra key, empty name, 51-char name, unauthenticated denied; update and delete denied |
| 3 | Founding-owner batch (Branch A) | ✅ PASS | Group + OWNER member in one batch allowed; batch claiming a victim-owned group id denied; OWNER member without its group in the batch denied; MEMBER branch with an invitation for a *different* group denied; MEMBER without any code denied |
| 4 | Invited-member batch (Branch B); single-use preconditions | ✅ PASS | App-shaped transaction (flip `PENDING→ACCEPTED` + member with `joinedViaCode`) allowed; unknown code / already-`ACCEPTED` / `REVOKED` / past `expiresAt` denied; member-without-flip and flip-without-member (partial writes) denied; **two-code burn batch denied (defect D2, see below)** |
| 5 | Replay protection | ✅ PASS | Exact redeem batch replayed after acceptance denied (rules-only, client policy bypassed); bare re-update of the consumed code denied; app-shaped transaction replay denied |
| 6 | Leave | ✅ PASS | Owner deleting own membership denied; deleting someone else's denied; unauthenticated denied; plain member leaves own membership allowed and immediately loses group read access |
| 7 | Invitation create | ✅ PASS | Owner mint with matching `groupName` snapshot + future expiry allowed; non-owner member, non-member stranger, mutated group name, `expiresAt ≤ createdAt`, wrong initial status, non-null `redeemedBy`, extra key, unauthenticated all denied (the 7-day TTL itself remains client policy — the rules enforce `expiresAt > createdAt` and `request.time ≤ expiresAt` at redemption) |
| 8 | Invitation update (redeem/revoke immutability) | ✅ PASS | Redeem shape without membership denied; redeem stretching `expiresAt` or rewriting `groupName` (even with membership) denied; `redeemedBy` spoofing denied; owner `PENDING→REVOKED` allowed; non-owner revoke, revoke of `ACCEPTED`, revoke mutating an immutable field, invitation delete all denied |
| 9 | Invitation read | ✅ PASS | Signed-in `get` by code allowed (any holder); unauthenticated denied; nonexistent code reads as "not found" (not an error); `list` owner-only when pinned to own group; non-owner and unauthenticated `list` denied; unfiltered `list` denied even for owner |
| 10 | Brick 4 `users/{uid}` regression | ✅ PASS | Own profile create/read/update allowed; create with foreign uid denied; other-user read/update denied; delete denied for everyone; `createdAt` immutable; extra keys rejected; unauthenticated denied; `list` denied |
| 11 | Access-call budget | ✅ PASS | Worst-case operations (full redeem transaction; invitation mint with `isOwner` + group-name `get`; member list-by-group + group get) all succeed — the emulator enforces the 10/20 access-call limits and would deny over-budget requests; static worst-case count remains ≈ 9 + 2 ≤ 20 (ADR-012; same-path `get`/`getAfter` calls are cached) |

Suite output: `tests 11 / pass 11 / fail 0`, `Script exited successfully (code 0)`.

### Security defects found and fixed (both in `firestore.rules`)

**D1 — the shipped rules file did not compile (blocker).** `memberPath(groupId, uid)` used `.../members/$(groupId)_$(uid)`; a rules path segment accepts only **one** `$(...)` interpolation, so the emulator rejected the whole file (`Error compiling rules … mismatched input '_$'`, HTTP 400). The same file would have failed at deploy time — the rules had never been executed, only reviewed. Fix (smallest): join the identifiers in a string first — `memberDocId(groupId, uid)` returns `groupId + '_' + uid`, and `memberPath(memberId)` interpolates that single value. No semantics changed; `isMember`/`isOwner`/both `getAfter` call sites updated mechanically.

**D2 — cross-code burn in the redeem rule (security).** The invitation-redeem `update` rule required `getAfter(member).uid` and `.groupId` but **not** `.joinedViaCode == <this code>` — weaker than ADR-012's documented contract ("member's `getAfter()` … with the same `joinedViaCode`"). A hostile client could commit one batch that flipped **N** pending invitations to `ACCEPTED` (with `redeemedBy = self`) while creating only **one** membership, permanently consuming the other codes without joining. Demonstrated: with the check removed, case 4's burn assertion fails (`batch succeeded`); with the check, the batch is denied. Fix (smallest, secure): one added condition on the existing (cached, same-path) `getAfter` — `… .data.joinedViaCode == code` where `code` is the invitation document id. No other rule loosened; no client-side validation substituted; budget unchanged. The legit app path (`FirebaseInvitationRepository` writes `joinedViaCode = invitation.code`) is unaffected — re-verified by the full 11/11 pass after the fix.

Regression policy: both defects are pinned by case 3/4 assertions in `firestore-rules-tests/rules.test.js`; the whole 11-case matrix (including all previously passing cases) was re-run after each fix.

### Emulator-verified vs. still unverified

- **Verified here (emulator):** the rules file compiles; the documented allow/deny matrix; the single-use/replay coupling under real `get()`/`getAfter()` evaluation; Brick 4 profile rules unchanged; worst-case operations within access-call limits.
- **Not verified here:** live Firebase integration (needs owner `google-services.json` — Scenario B), behavior on real devices, iOS runtime (no Xcode), and server-side enforcement against the production project's deployed rules (nothing was deployed).

## 5. Toolchain change made to enable host tests

`composeApp/build.gradle.kts` → `withHostTestBuilder {}.configure { isReturnDefaultValues = true }` (AGP 9 KMP-library DSL).

**Why:** `FirebaseFirestoreException$Code.<clinit>` calls `android.util.SparseArray.get`, and the JVM android.jar stub throws *"Method get in android.util.SparseArray not mocked"* — so 4 of the new error-mapping tests failed with `NoClassDefFoundError`/`ExceptionInInitializerError` on the first run. With default values the enum initializes (`buildStatusList`'s duplicate check sees `null` → no throw) and the real SDK exception can be constructed on the JVM. No existing host test relied on stubs throwing (verified by grep before the change).

## 6. Formatting pass

`ktlintFormat` rewrote 13 brick-5 files (import ordering / wrapping only — no semantic edits), confirmed by an MD5 manifest diff taken immediately before/after. The full eight-command suite was then re-run from scratch; all green.

## 7. Known limitations carried into the completion report

- Owner cannot leave a group (no ownership transfer in this brick); no group rename/dissolve; no stored member counts (always derived).
- Open-code invitations only (no per-user invites); codes never expire *from storage* — expiry is derived at read time; no background cleanup of expired/accepted documents (they age via no TTL policy — see ADR-012 follow-ups).
- The 7-day invitation TTL is **client policy** (`GroupPolicy`); the rules enforce `expiresAt > createdAt` at mint and `request.time ≤ expiresAt` at redemption — a hostile owner could mint a longer-lived code.
- Offline Firestore write queueing may keep the UI spinner until the write acks (no local-ack illusion); a double-tapped "show invite" can mint two active codes (last one wins in the UI; both remain valid until expiry — accepted for this brick).
- `members.displayName` is a snapshot at join time and can go stale if the profile later changes.
- A direct `get` on a **nonexistent** `members/*` document is denied (rules fault on null `resource.data` → PERMISSION_DENIED). This matches the app, which pre-checks membership with a query (never a direct get — `FirebaseInvitationRepository`); `invitations/*` gets of nonexistent codes intentionally read as "not found" for any signed-in holder.
- Brick 4 observation: `UserProfile` still stores `kotlinx.datetime.Instant` in Firestore via reflection-based serialization — brick 5's own writes use explicit `Timestamp` maps instead (`GroupFirestoreMaps`), so only the brick 4 path carries that runtime-unverified risk.
- Scenario B (live Firebase) and iOS link/run remain blocked on owner config / Xcode, unchanged from brick 4.

## 8. Suggested commit message (not committed)

```
test: execute Brick 5 Firestore security-rules matrix on the emulator; fix 2 rule defects

- Add isolated emulator harness (firebase.json, package.json, firestore-rules-tests/):
  demo-rider-rules-test project id, loads the repo's real firestore.rules, seeded via
  withSecurityRulesDisabled; `npm test` = emulators:exec, non-zero exit on failure.
- Execute the documented 11-case matrix: 11/11 PASS (read scoping, group validation,
  Branch A/B coupling, replay, leave, invitation create/update/read, Brick 4 users
  regression, access-call budget).
- Fix D1: rules did not compile — path segment had two $(...) interpolations
  (memberPath); join ids in a string first. Would have failed at deploy.
- Fix D2: redeem rule required getAfter(member).uid/groupId but not joinedViaCode,
  allowing one batch to burn N pending codes with a single membership; require
  joinedViaCode == code (ADR-012 contract). Demonstrated by failing test before fix.
- Re-verify: full matrix green after fixes; ktlintCheck, :androidApp:assembleDebug,
  :composeApp:testAndroidHostTest (213), :composeApp:desktopTest (185) all green.
```
