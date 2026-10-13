# Brick 5 Verification Results — Groups & Membership Foundation

**Date:** 2026-10-13
**Machine:** macOS, Gradle 9.8.1, launcher JVM 26.0.1, Android SDK 37, AGP 9.4.1, Kotlin 2.4.21, CMP 1.12.1, Firebase BoM 34.18.0
**Scope:** groups/members/invitations (domain, ViewModels, shared screens, navigation, Android Firestore layer, platform DI, security rules, tests) — see `docs/adr/ADR-012_GROUPS_AND_MEMBERSHIP.md`.

## Summary

| Check | Command | Result |
|-------|---------|--------|
| Formatting | `./gradlew ktlintFormat` then `./gradlew ktlintCheck` | ✅ `BUILD SUCCESSFUL` (ktlint 1.8.0, `ktlint_official`; format pass rewrote 13 brick-5 files, then the full suite was re-run green) |
| Android debug assembly | `./gradlew :androidApp:assembleDebug` | ✅ `BUILD SUCCESSFUL` → `androidApp-debug.apk` |
| Android KMP compile | `./gradlew :composeApp:compileAndroidMain` | ✅ `BUILD SUCCESSFUL` |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest` | ✅ `BUILD SUCCESSFUL` — **213 tests, 0 failures, 0 errors** (23 classes; was 143 at brick 4 → **+70**) |
| Desktop compile + tests | `./gradlew :composeApp:desktopTest` | ✅ `BUILD SUCCESSFUL` — **185 tests, 0 failures, 0 errors** (21 classes; was 132 at brick 4 → **+53**) |
| iOS klib compile | `./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64` | ✅ `BUILD SUCCESSFUL` |
| Firestore security rules (emulator) | see §4 | ⚠️ **Not executed** — `firebase` CLI not installed; owner decision 2026-10-13: *document the gap with exact commands instead of installing the Node toolchain* |
| iOS app link/run | — | ⚠️ Blocked: no Xcode (CommandLineTools only) |
| Live Firebase (Scenario B) | — | ⚠️ Not run: no `google-services.json` (correctly absent; tracked example only) |

All eight runnable checks were executed in this order against the final formatted sources: `ktlintFormat` → `ktlintCheck` → the six-command suite below as a single invocation (`BUILD SUCCESSFUL in 15s`), with test result XMLs timestamped **after** the format pass.

```
./gradlew :androidApp:assembleDebug :composeApp:compileAndroidMain \
  :composeApp:desktopTest :composeApp:testAndroidHostTest \
  :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64
```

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
| **Single-use redemption coupling** (invitation `ACCEPTED` ⇔ member created in one request) | ⚠️ **Designed, not executed** | Symmetric `get()`/`getAfter()` rules + transaction; code compiles and the call budget was statically checked, but no emulator run exists (§4) |
| **Security rules behavior overall** (allow/deny matrix, budgets ≤10/20 access calls) | ⚠️ **Written + statically reviewed, not executed** | `firestore.rules` rewritten with default-deny preserved and Brick 4 users block untouched; unverified (§4) |
| Live end-to-end create/join/leave/revoke on a real project | ⚠️ Not run | Needs `google-services.json` (owner) |
| iOS/desktop behavior at runtime | ⚠️ Honest `PlatformUnavailable` by construction | klib compiles; no simulator/Xcode |

## 4. The rules-test gap (owner decision 2026-10-13: "Skip — document the gap")

**Why:** the Firestore emulator and `@firebase/rules-unit-testing` need `firebase-tools` (npm). The owner chose not to install it on this machine, so the rules are shipped **reviewed but unexecuted**.

**Exact commands to close the gap later** (Node ≥ 18 already present; one-time install):

```bash
npm install -g firebase-tools
npm install --no-save @firebase/rules-unit-testing
npx firebase emulators:start --only firestore --project see-me-c2979 --config firebase.json
```

Harness sketch (run in a throwaway directory; do **not** commit node_modules):

```js
const { initializeTestEnvironment, assertSucceeds, assertFails } =
  require("@firebase/rules-unit-testing");
const fs = require("fs");

const env = await initializeTestEnvironment({
  projectId: "demo-ridewithme",
  firestore: { rules: fs.readFileSync("firestore.rules", "utf8"), host: "127.0.0.1", port: 8080 },
});
// alice = env.authenticatedContext("alice"), etc.
```

**Required matrix (each = one `assertSucceeds`/`assertFails` case):**
1. Non-member `get`/`list` on `groups/*` and `members/*` → denied; member `get` → allowed; `list` on groups → denied (no wildcard enumeration).
2. Group create: `ownerUid == request.auth.uid`, `keys().hasOnly([...])`, name 1–50 → allowed; mismatched uid / extra key / empty name → denied; update and delete → denied.
3. **Founding-owner batch** (group + owner member, `joinedViaCode == null`, Branch A `existsAfter`/`getAfter` coupling) → allowed; same batch with another user's group id → denied; member create *without* its group in the batch → denied.
4. **Invited-member batch** (invitation flip `PENDING→ACCEPTED` + member create with `joinedViaCode`, Branch B) → allowed; unknown code / already `ACCEPTED` / `REVOKED` / past `expiresAt` → denied (this is the single-use guarantee).
5. **Replay:** a second redeem attempt after step 4 → denied (invitation pre-state is `ACCEPTED`).
6. Leave: member deletes own `members/{gid_uid}` → allowed; owner → denied; deleting someone else's membership → denied.
7. Invitation create: owner + expiry ≥ 7 days + immutable snapshot fields → allowed; non-owner or mutated group name → denied.
8. Invitation update: `PENDING→ACCEPTED` with `redeemedBy == request.auth.uid` and every other field equal → allowed; any field change beyond status/redeemedBy → denied; owner `PENDING→REVOKED` → allowed.
9. Invitation read: signed-in `get` by code → allowed; `list` → owner only.
10. **Regression:** Brick 4 `users/{uid}` rules still behave exactly as before.
11. Budget check: no operation exceeds 10 access calls (single doc/query) / 20 (batch) — with same-path caching, the worst-case batch (member Branch B + invitation flip) was counted statically at ≈ 9 + 2 ≤ 20.

## 5. Toolchain change made to enable host tests

`composeApp/build.gradle.kts` → `withHostTestBuilder {}.configure { isReturnDefaultValues = true }` (AGP 9 KMP-library DSL).

**Why:** `FirebaseFirestoreException$Code.<clinit>` calls `android.util.SparseArray.get`, and the JVM android.jar stub throws *"Method get in android.util.SparseArray not mocked"* — so 4 of the new error-mapping tests failed with `NoClassDefFoundError`/`ExceptionInInitializerError` on the first run. With default values the enum initializes (`buildStatusList`'s duplicate check sees `null` → no throw) and the real SDK exception can be constructed on the JVM. No existing host test relied on stubs throwing (verified by grep before the change).

## 6. Formatting pass

`ktlintFormat` rewrote 13 brick-5 files (import ordering / wrapping only — no semantic edits), confirmed by an MD5 manifest diff taken immediately before/after. The full eight-command suite was then re-run from scratch; all green.

## 7. Known limitations carried into the completion report

- Rules coupling (single-use redemption) is **designed to guarantee, unverified in execution** — the single biggest gap; commands in §4.
- Owner cannot leave a group (no ownership transfer in this brick); no group rename/dissolve; no stored member counts (always derived).
- Open-code invitations only (no per-user invites); codes never expire *from storage* — expiry is derived at read time; no background cleanup of expired/accepted documents (they age via no TTL policy — see ADR-012 follow-ups).
- Offline Firestore write queueing may keep the UI spinner until the write acks (no local-ack illusion); a double-tapped "show invite" can mint two active codes (last one wins in the UI; both remain valid until expiry — accepted for this brick).
- `members.displayName` is a snapshot at join time and can go stale if the profile later changes.
- Brick 4 observation: `UserProfile` still stores `kotlinx.datetime.Instant` in Firestore via reflection-based serialization — brick 5's own writes use explicit `Timestamp` maps instead (`GroupFirestoreMaps`), so only the brick 4 path carries that runtime-unverified risk.
- Scenario B (live Firebase) and iOS link/run remain blocked on owner config / Xcode, unchanged from brick 4.
