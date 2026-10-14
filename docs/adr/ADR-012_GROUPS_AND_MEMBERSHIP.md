# ADR-012: Groups & Membership Foundation (Brick 5)

## Status
Accepted (implemented 2026-10-13; **rules execution-verified 2026-10-14** — emulator matrix 11/11 PASS, two rule defects found & fixed, see `docs/VERIFICATION_RESULTS_BRICK5.md` §4)

## Context
Brick 5 delivers the groups/membership foundation required by blueprint 04 on top of the Brick 4 Firebase base (ADR-011, D-022…D-030), without touching rides, location sharing, maps, chat, or navigation:

- Riders must create named groups, see their memberships with roles and derived member counts, join via single-use invitation codes, and leave groups — backed by a real store with server-enforced authorization.
- Constraints: no custom Go backend; no Cloud Functions (paid/billable infra needs owner authorization); no fake groups or anonymous mock membership; no invented backend capabilities; invitation codes are credentials (D-015: never logged); default-deny rules must be preserved; `firestore.rules` already contains Brick 4's user-profile rules.
- Toolchain reality: `firebase` CLI was absent during implementation (rules-emulator testing was a documented gap, owner decision 2026-10-13 — "document the gap with exact commands"); the gap was closed 2026-10-14 when the owner directed execution of the matrix — `firebase-tools` + `@firebase/rules-unit-testing` are now **local devDependencies** of an isolated harness (`firestore-rules-tests/`, demo-only project id, never deployed); no `google-services.json` (live Firebase untestable); no Xcode (iOS runs untestable).

## Decision

### Schema (Firestore, Android-only implementation this brick)

```
groups/{groupId}            # id = Firestore auto-id
  name: string (1..50, immutable), ownerUid: string (immutable), createdAt: Timestamp (immutable)

members/{groupId}_{uid}     # existence == membership; no field may ever change (update denied)
  groupId, uid, role: "OWNER"|"MEMBER", displayName: string|null,
  joinedAt: Timestamp, joinedViaCode: string|null

invitations/{code}          # the code IS the document id (12 chars × 32-symbol alphabet ≈ 60 bits)
  groupId, groupName (snapshot), invitedByUid, invitedByName|null,
  status: "PENDING"|"ACCEPTED"|"REVOKED", createdAt, expiresAt, redeemedBy|null
```

Key properties:

- **No stored member counts.** `memberCount` is derived from a membership query so it can never drift; the group document stores no mutable fields at all (no rename/dissolve in this brick — deliberate).
- **Membership immutability.** `members/*` documents are write-once: `allow update: if false`. A role can never be promoted/demoted, which is exactly what lets `role` stay trustworthy in rules. Owner leaves are denied (no ownership transfer in this brick — `GroupError.OwnerCannotLeave`).
- **Invitation expiry is derived, never written**: persisted statuses are `PENDING/ACCEPTED/REVOKED`; `EXPIRED` is computed at read (`displayStatusAt`) and enforced at redemption against `request.time ≤ expiresAt`. Lifetime: 7 days (`GroupPolicy.INVITATION_TTL_MILLIS`).
- **Open-code invitations only** — any signed-in holder of a valid code can redeem; no per-user invitee field in this brick.

### Atomicity (client-side batches/transactions — no server code)

- **Create group:** one `writeBatch` = `groups` create + owner `members` create.
- **Redeem code:** membership pre-check by query *outside* the transaction (the SDK's `Transaction` exposes `get(DocumentReference)` only, not `get(Query)`), then one `runTransaction`: re-read invitation + member, apply `GroupPolicy.redemptionFailure` (client authority), `tx.update` invitation → `ACCEPTED` + `redeemedBy`, `tx.set` member with `joinedViaCode`, post-commit read of the group to return.
- **Revoke:** transaction flipping a still-`PENDING` invitation to `REVOKED`.
- **Single-use guarantee is server-side**: `firestore.rules` couples the two writes of a redeem batch symmetrically — member create requires the invitation's `getAfter()` to be `ACCEPTED` (and `get()` to have been `PENDING`, unexpired, same group), invitation flip to `ACCEPTED` requires the member's `getAfter()` to exist with the same `joinedViaCode` for the caller. Replay is denied because the pre-state is already `ACCEPTED`. **Executed on the emulator 2026-10-14** (cases 4–5, 8: 11/11 PASS); during execution two rule defects were found and fixed — the file previously did not compile (`$(id)_$(id)` path syntax), and the redeem rule initially lacked the `joinedViaCode == code` check, allowing one accepted membership to be paired with flips of several unrelated pending codes (cross-code burn). Both are regression-pinned in `firestore-rules-tests/rules.test.js`.

### Security rules (default-deny preserved; Brick 4 `users` block untouched)

- Separate `allow` statements per operation (never OR-ed into one condition with divergent validation).
- Reads: group `get` for members only (`list` denied — no wildcard enumeration); `members` list/get for members of that group; `invitations` `get` for any signed-in user (the code *is* the knowledge), `list` owner-only.
- Writes: group create validated (`ownerUid == request.auth.uid`, `keys().hasOnly`, name bounds); group update/delete denied; member create has two branches — **A** founding owner (same batch as its group: `exists` + `existsAfter` + `getAfter(groups).ownerUid == uid`, `joinedViaCode == null`) and **B** invited member (same batch as the invitation flip: `get`/`getAfter` coupling + `exists(groups)`); member delete = leave (own doc, `role != "OWNER"`); invitation create owner-only with immutable snapshot + expiry checks; two distinct update rules for redeem vs. revoke with every non-status/redeemedBy field required equal; invitation delete denied; catch-all `allow ...: if false` kept.
- Static budget review: ≤ 10 access calls per single-doc/query operation, ≤ 20 per batch (same-path calls cached); worst-case redeem batch counted ≈ 9 + 2.

### Code & layers

```
commonMain (domain + shared UI)
├── core/common/Data.kt                    # Data<T>(value, fromCache) freshness wrapper (new)
├── feature/groups/domain/
│   ├── GroupModels.kt                     # RiderGroup, MembershipRole, GroupMember, MyGroup,
│   │                                      #   GroupDetails, InvitationStatus/DisplayStatus,
│   │                                      #   GroupInvitation, GroupError + toUserMessage()
│   ├── GroupRepository.kt                 # GroupRepository, InvitationRepository contracts
│   ├── GroupPolicy.kt                     # pure invite/leave/redemption decisions (shared with rules intent)
│   ├── InvitationCodes.kt                 # normalize/isValid/deriveCode/generate (SecureRandom injected)
│   └── GroupUseCases.kt                   # ValidateGroupNameUseCase + 9 operations (auth gate,
│                                          #   policy pre-check, privacy-safe logging — codes never logged)
├── feature/groups/data/UnavailableGroupRepositories.kt   # honest platform-gap implementations (commonMain)
├── feature/groups/ui/GroupsViewModels.kt  # GroupsViewModel, CreateOrJoinViewModel, GroupDetailsViewModel
├── feature/groups/ui/GroupsScreens.kt     # GroupsScreen, CreateOrJoinGroupScreen, GroupDetailsScreen (SHARED)
├── di/AppModules.kt                       # groupsModule(logger): 3 viewModelOf + GroupUseCases single
├── core/navigation/                       # Groups / CreateOrJoinGroup / GroupDetails routes +
                                           #   returnAfterSignIn() sign-in entry point

androidMain (real implementation)
├── feature/groups/data/GroupFirestoreMaps.kt      # explicit map encode/decode (NOT POJO) + error mapping
├── feature/groups/data/FirebaseGroupRepository.kt # batch create, queries + parallel reads, derived counts
├── feature/groups/data/FirebaseInvitationRepository.kt  # tx redeem/revoke, active-code query
├── feature/groups/data/SecureRandomSource.kt      # java.security.SecureRandom adapter
└── di/InitKoin.android.kt                         # binds the real repositories + groupsModule

desktopMain / iosMain
└── di/InitKoin.*.kt    # binds Unavailable* repositories + groupsModule; reason constants
                        #   (DESKTOP_*/IOS_* / ADR-012 wording) surface through shared UI as
                        #   GroupError.PlatformUnavailable(reason)
```

### Platform/UI decisions

- **Screens are shared, not expect/actual.** Deviation from Brick 4's expect/actual auth screens (D-023): the three group screens have no platform-specific rendering, so they live once in commonMain; the platform difference surfaces as `GroupError.PlatformUnavailable(reason)` rendered by shared UI (the reason string comes from each composition root). Documented deviation, deliberate.
- **Sign-in entry is Groups-first**: from the Groups screens, sign-in/registration/verification return to the originating screen (`returnAfterSignIn()` pops back) instead of always clearing to Home; success from create/join navigates to `group-details/{groupId}` with `popUpTo(Groups)` + `launchSingleTop`.
- **Explicit map encoding** (`GroupFirestoreMaps`): brick 5 writes only primitives and `Timestamp`s. Brick 4's `UserProfile` stores `kotlinx.datetime.Instant` through reflection-based serialization, which is runtime-unverified — noted here as an observation for a later hardening pass, not changed in this brick.
- **Errors:** storage failures map to the `GroupError` hierarchy by Firestore `Code` only; `Throwable.message` is never copied into `debugDetails` (Firestore messages embed document paths, and an invitation's path **is** its code — D-015). `CancellationException` is rethrown, never mapped.
- **DI:** one `groupsModule(logger)` added to all three existing Koin containers (D-017 pattern); no second container anywhere.

## Consequences

- Positive:
  - Server-enforced authorization with zero new infrastructure (no Functions, no new services) and default-deny preserved; Brick 4 rules untouched.
  - Membership/roles are immutable and counts cannot drift; invitation codes are high-entropy (60-bit), single-use by construction, expiring by derivation, and never logged.
  - Full shared test coverage of policy/use-cases/codes/maps (53 + 17 new tests; suites now 185 desktop / 213 Android host, all green); privacy regression tests for D-015.
  - Honest platform story: Android real, desktop/iOS explicitly unavailable through the same UI.
- Negative/trade-offs:
  - Owner cannot leave their group (no transfer), no rename/dissolve, no per-user invites — all deliberate scope cuts.
  - Two racing "show invite" taps can mint two simultaneously valid codes; offline writes may spin until acked.
  - `members.displayName` is a join-time snapshot (staleness accepted).
  - No cleanup job for expired/accepted invitations (they remain readable but unredeemable).
- Follow-up work:
  - ~~Execute the rules matrix~~ **Done 2026-10-14**: `npm test` (repo root) runs the 11-case emulator matrix against the real `firestore.rules` with a demo-only project id; 11/11 PASS, results in `docs/VERIFICATION_RESULTS_BRICK5.md` §4.
  - Scenario B live-Firebase verification once `google-services.json` exists; iOS runtime once Xcode exists.
  - Later bricks: ownership transfer/leave-for-owner, rename/dissolve, per-user invitations, cleanup policy, offline-ack UX.

## Owner decision
Brick 5 scope approved in the owner's prompt (2026-10-13). Rules-emulator tooling decision: **"Skip — document the gap"** (2026-10-13, session question) — superseded by the owner's Brick 5.1 task (2026-10-14) directing execution of the matrix against the emulator; executed with local (repo-scoped) tooling, nothing deployed.
