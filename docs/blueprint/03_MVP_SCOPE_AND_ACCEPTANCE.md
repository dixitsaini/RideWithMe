# MVP Scope & Acceptance Blueprint v2.0

## 1. What MVP means here
MVP means **the smallest release that delivers a complete, trustworthy core riding journey**. It does not mean a UI mock, a map demo, or the entire long-term roadmap.

## 2. MVP user outcome
A rider can create/join a group, start a ride intentionally, see themselves and group members on a map, navigate to a destination, record the journey, and end/reopen the journey without losing authoritative state.

## 3. P0 — Required foundation
- KMP project builds on Android and has an agreed iOS target/build strategy.
- CI runs formatting/static analysis/unit tests.
- Shared design tokens and app navigation exist from the start.
- Identity/auth integration is verified against the current backend.
- Local persistence abstraction exists for trip/location-critical data.
- Environment configuration separates dev/test/prod.
- Privacy-safe logging and error model exist.
- Architecture decisions are recorded.

## 4. P1 — Required location/map experience
- Map loads and shows clear loading/error/retry behavior.
- Permission explanation precedes system prompt.
- Denial does not crash or trap the user; unavailable features are explained.
- Location services disabled is detected and explained.
- Current location is preferred; last-known location is an explicitly stale fallback.
- Recenter works without restarting tracking.
- Manual map movement cancels follow mode; recenter restores it.
- Map supports pan/zoom and rotation where provider/device support it.
- Live/stale/unavailable rider state is visually distinguishable without color alone.
- Light/dark mode keeps map and route overlays readable.
- Location samples are not logged and are buffered safely if network is unavailable.

## 5. P2 — Required riding experience
- Create group, join group, view members, leave group, and handle invitations securely.
- Invitation behavior is explicit: distinguish stable group code from per-invitation token; define expiry/revocation/rotation and replay rules.
- Opening Group Details or Map does not create a ride.
- Active ride is created/activated once after explicit confirmation.
- Continue Ride reopens the authoritative active ride rather than creating another.
- Member location is visible only to authorized group/ride audience.
- Participant stale/offline states are truthful.
- Ride can be ended exactly once and state survives navigation away/back.

## 6. P3 — Required first navigation/trip slice
- Destination search supports loading, empty, error, retry, and stale-response suppression.
- Selecting destination creates route preview only.
- Route alternatives are shown only if genuinely provided by the routing service.
- Route line is readable in both themes and against map content.
- Start Navigation is explicit and idempotent.
- Pause/resume/cancel/end/back behavior is documented and tested.
- Trip recording persists locally before any sync attempt.
- Trip summary/history/detail works for completed trips.
- Route preview/back does not create ride; back during active navigation does not silently end it.
- End Ride finalizes navigation and recording in a predictable order.

## 7. Explicitly out of MVP
Unless a release requirement changes, defer:
- XMPP chat UI and transport implementation (planned later; architecture boundary only now).
- Voice/PTT.
- SOS/community help workflows.
- Subscription/billing.
- Clubs, public route discovery, community feed.
- Advanced trip analytics and social gamification.
- Offline turn-by-turn maps unless routing/provider choice makes this a requirement.
- Cosmetic animation work that does not improve usability, clarity, accessibility, or safety.

## 8. MVP end-to-end acceptance scenarios
1. Fresh install → explain location use → deny → app remains usable and explains limitations.
2. Grant permission → map focuses on current location.
3. Turn location services off → app explains and recovers when services return.
4. Create group → invite member → member joins → authorized riders appear on map.
5. Open map, search, preview route, choose vehicle → no active ride is created.
6. Explicitly start navigation → one active ride/session is created.
7. Navigate away and return → same ride and navigation state are restored according to defined recovery policy.
8. Lose network → UI reports degraded state; local trip recording continues within policy; no false success is shown.
9. Pause/resume navigation → ride lifecycle remains consistent.
10. End ride → navigation stops, trip finalizes, Groups reflects no active ride; repeated end does not duplicate effects.
11. Open trip history/detail → no active ride state is mutated.
12. Switch light/dark mode during normal app use → semantic contrast remains acceptable.
13. Attempt unauthorized group/location/trip access → backend denies it.
14. Force-stop/relaunch during active recording → recovery is deterministic and tested.

## 9. MVP release gate
Do not call MVP ready until:
- All critical acceptance scenarios pass.
- No known critical/high severity security or ride lifecycle defects remain.
- Android real-device tests pass.
- Automated tests and CI pass.
- iOS status is explicitly stated; do not imply iOS readiness based on Android alone.
- Privacy, permission rationale, data retention, and support/recovery behavior are documented.
