# ADR-013: Active Ride Lifecycle (Brick 6)

## Status
Accepted (implemented 2026-10-15; **rules execution-verified 2026-10-15** — emulator matrix 16/16 PASS including cases 12–16, see `docs/VERIFICATION_RESULTS_BRICK6.md` §4)

## Context
Brick 6 delivers the active-ride lifecycle on top of the Brick 5 groups foundation (ADR-012, D-031…D-038), without touching location acquisition, tracking, navigation, trips, chat, or subscriptions:

- A group must have **one authoritative active ride state** that every current member sees: who started it, when, and whether one is active at all. Any member may start the group's ride (exactly once) and any current member may end it — including the starter after they leave the group.
- Constraints carried from the confirmed product direction: opening a screen must never start a ride (D-007); nothing may silently end a ride on Back/close/cancel (D-008); never fabricate ride state, success, duration, or GPS (blueprint, AGENTS.md); privacy by default — no raw GPS anywhere in this brick; no custom backend/Functions; default-deny rules preserved; desktop/iOS remain honest platform-gap implementations (same split as brick 5).
- The same toolchain reality as brick 5 applies: rules are executable on the local Firestore emulator via the in-repo harness (`firestore-rules-tests/`, demo-only project id); live Firebase needs the owner's `google-services.json`; iOS runtime needs Xcode.

## Decision

### Schema (Firestore, Android-only implementation this brick)

```
activeRides/{groupId}       # id = the group's id; existence == a ride is active
  groupId: string           # must equal the document id
  startedBy: string         # the caller's uid (rules-enforced)
  startedByName: string|null  # display snapshot; null when the profile has no name — never fabricated
  startedAt: Timestamp      # AppClock at write
```

Key properties:

- **Existence is the state.** There is no `status` field. Starting is a `create`; ending is a `delete`; `update` is always denied. A second start cannot overwrite the first even before rules are consulted — it would be an update, which is denied. Restart is possible only after the document is absent, so lifecycle order (start → end → start) is enforced by document existence itself.
- **Per-group uniqueness only.** The document id is the groupId, so at most one active ride can ever exist per group. There is deliberately **no global "one active ride per user" rule** — a user may participate in rides of multiple groups; that is a product question for later bricks, not a storage constraint.
- **Any current member may end the ride.** Restricting delete to `startedBy` would orphan the ride when the starter leaves the group (membership delete is allowed by brick 5 rules). Authorization for read/end follows **current membership**, not who started — verified on the emulator (case 16).
- **No location, no duration, no GPS fields.** This brick records only lifecycle facts. Ride duration/telemetry/navigation are future bricks with their own schema decisions.

### Security rules (`firestore.rules`, default-deny preserved; bricks 4–5 blocks untouched)

- `get`: signed-in current member only. No `resource.data` is touched by the rule itself, so for a group the caller belongs to a missing document reads as "no active ride" (not-found), never as a denial; a groupId with no membership for the caller is denied (no existence probing — consistent with `groups`/`members`).
- `list`: denied for everyone (no wildcard enumeration of rides).
- `create`: signed-in current member; exact schema via `keys().hasOnly(['groupId','startedBy','startedByName','startedAt'])`; `groupId == <document id>`; `startedBy == request.auth.uid`; `startedByName` null-or-string; `startedAt` is a timestamp. Create-on-existing-document is an update and therefore denied — this is what makes start-once hold server-side independently of any client transaction.
- `update`: denied unconditionally (immutable while active).
- `delete`: signed-in current member (any member, not only the starter).
- Budget: the membership helper `isMember` is a single fixed-path `exists()` (cached when repeated); every ride operation stays within the 10-access/operation and 20-access/batch limits (case 16 includes a full end+restart transaction shape).

### Atomicity (client-side transactions — no server code)

- **Start:** one `runTransaction` that **reads first**; if the document exists it returns `{created=false, data=existing}` without writing (idempotent retry); only if absent does it `tx.set` the ride. The transaction is a concurrency aid, not the authorization boundary — rules decide.
- **End:** one `runTransaction` that reads first; if absent returns `{ended=null}` (idempotent, honest "already ended"); if present `tx.delete`.
- Desktop/iOS: `UnavailableRideRepository` fails every operation with `RideError.PlatformUnavailable(reason)` — same honest-gap pattern as bricks 2–5.

### Code & layers

```
commonMain (domain + shared UI)
├── feature/ride/domain/
│   ├── RideModels.kt              # ActiveRide, RideStartResult, RideError (+ toUserMessage),
│   │                              #   RIDE_GROUP_ID_MAX_LENGTH
│   ├── RideRepository.kt          # getActiveRide / startRide / endRide contract
│   └── RideUseCases.kt            # ValidateGroupIdUseCase + RideUseCases (auth gate,
│                                  #   signed-out/malformed-id rejection, privacy-safe logging)
├── feature/ride/data/UnavailableRideRepository.kt
├── feature/ride/ui/RideViewModels.kt   # RideViewModel (+ public suspend cores: test seam),
│                                      #   RideUiState (Loading/Loaded/Error)
├── feature/ride/ui/RideScreens.kt      # RideScreen (SHARED), RideTestTags, signed-out gate,
│                                      #   end-confirmation dialog, one-shot messages
├── di/AppModules.kt                    # ridesModule(logger): RideViewModel + RideUseCases
└── core/navigation/                    # Destination.Ride ("ride/{groupId}") + rideRoute() +
                                       #   "Open ride" from group details (loads only, never starts)

androidMain (real implementation)
├── feature/ride/data/RideFirestoreMaps.kt       # explicit map encode/decode + error mapping
│                                                #   (Code.name / class name only — never messages)
├── feature/ride/data/FirebaseRideRepository.kt  # start/end transactions, AppClock timestamp
└── di/InitKoin.android.kt                       # binds FirebaseRideRepository + ridesModule

desktopMain / iosMain
└── di/InitKoin.*.kt    # binds UnavailableRideRepository + ridesModule; per-platform reason
                        #   constants surface as RideError.PlatformUnavailable
```

### UI/lifecycle decisions

- **Load never starts (D-007).** `RideScreen` opens with `load(groupId)` only; `RideViewModel.load` never writes. Regression-tested: `RideViewModelTest` asserts `startCalls == 0` after load. The "Open ride" button on group details navigates and loads — it never starts.
- **Nothing ends a ride implicitly (D-008).** End is a button → confirmation dialog ("The active ride for this group will be ended for everyone.") → explicit confirm. Back, close, cancel, and process death never delete the document.
- **Honest idempotent messaging.** A concurrent start that finds an existing ride surfaces "A ride was already running — you've joined it." with the authoritative ride; ending an already-ended ride surfaces "The ride had already ended." — never a false success. `RideError` messages never echo `debugDetails` (privacy).
- **Shared screen, not expect/actual** — same deviation rationale as brick 5 (D-034): no platform-specific rendering; the platform gap renders as `RideError.PlatformUnavailable(reason)`.
- **Sign-in gate + return-to-origin** — mirrors groups (`returnAfterSignIn()`), so navigation can never present ride actions unauthenticated.
- **Test seam:** the ViewModel exposes public suspend cores (`loadCore`/`startCore`/`endCore`) executed directly in tests, with thin `viewModelScope.launch` wrappers for UI — the `MapViewModel` pattern (D-020 lineage); the one wrapper-dispatch test routes `Dispatchers.Main` onto the test scheduler.

## Consequences

- Positive:
  - Server-enforced ride lifecycle with zero new infrastructure; bricks 4–5 rules untouched; default-deny preserved.
  - Start-once, restart-after-end, membership-change authorization, and idempotent retry are all proven on the emulator against the real `firestore.rules` (16/16 including the brick 5 regression matrix).
  - Full shared/host test coverage of models, use cases, ViewModel state machine, and map encoding (37 new shared + 15 new host tests; suites now 225 desktop / 268 Android host, all green); privacy regression for path-bearing Firestore messages.
  - Honest platform story continues: Android real, desktop/iOS explicitly unavailable through the same UI.
- Negative/trade-offs:
  - No ride duration/telemetry/GPS in this brick (deliberate scope cut — later bricks decide that schema).
  - No global one-active-ride-per-user constraint (deliberate: per-group uniqueness only).
  - A user who is removed from a group (not modeled yet — leave is the only membership change) would keep the ride document readable only via remaining membership; end authorization follows membership at attempt time.
  - Offline start may appear delayed until the transaction acks (no local-ack illusion, same as brick 5).
  - Reading a missing ride document for a **nonexistent/unauthorized groupId** is a denial (membership `exists()` cannot succeed), not "not found" — intentional (no existence probing); the app only ever reads rides for groups it navigated to through membership.
- Follow-up work:
  - Scenario B live verification once `google-services.json` exists (start/end against real Firestore).
  - iOS runtime once Xcode exists.
  - Later bricks: ride duration/telemetry, member presence/position sharing (Q-007 background policy first), navigation/trips tied to the active ride.

## Owner decision
Brick 6 scope approved in the owner's tasking (active ride lifecycle remainder of blueprint 04 "Brick 4"): active ride authority, start-once, continue-existing-ride, membership-aware authorization, tests for transitions/duplicates/back/cancel/membership changes, authoritative UI. Design approved before implementation; executed per this ADR. Rules executed on the local emulator with the existing brick 5 harness (nothing deployed).
