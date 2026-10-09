# Rider App — Master Product Blueprint v2.0

## 1. Product north star
Rider App is a map-first riding platform that lets people travel independently while staying connected to their ride. Groups, navigation, communication, trips, and safety should feel like parts of one journey—not separate unrelated apps.

Core journey:

**Create/join a group → prepare ride → start ride → see riders live → navigate → communicate/respond to events → end ride → save/review/share trip → keep people safe and connected.**

## 2. Product principles
1. **Map is the center.** Core ride actions should remain close to the map.
2. **Experience and engineering are designed together.** Every brick specifies screen states and user outcomes alongside domain logic, persistence, permissions, and APIs.
3. **One source of truth per domain.** Groups own membership; rides own active journey state; trips own historical paths and trip sharing; Communication owns messages; Safety owns incidents; Entitlements own plan capability.
4. **No accidental state changes.** Opening a map, searching, route preview, selecting a vehicle, or dismissing an overlay must not start a ride.
5. **Explicit user intent.** A ride starts only after the user confirms Start Ride/Start Navigation according to the approved flow.
6. **Offline is real.** Location collection and trip recording degrade predictably; UI never pretends unsynced data is synced.
7. **Privacy by default.** Location, trips, groups, messages, and emergency details have explicit audiences and least-privilege access.
8. **Provider independence at boundaries.** Domain logic must not depend directly on a map, routing, location, or messaging vendor.
9. **No fake capabilities.** Do not show fabricated route alternatives, false online state, fake offline indicators, or success before persistence is confirmed.
10. **Riding safety over visual novelty.** Clear hierarchy, glanceable information, large touch targets, and minimal interaction while moving.
11. **Test failures as first-class paths.** Permission denial, timeout, offline, stale data, cancellation, process death, retry, and recovery are part of feature acceptance.
12. **Build vertical slices.** Deliver an end-to-end usable capability instead of completing all backend work and postponing UI.

## 3. Technology direction
- **Chosen direction:** Kotlin Multiplatform (KMP) with Compose Multiplatform for shared UI where appropriate.
- **Platform integrations:** Use Android-specific Kotlin APIs and iOS-specific Swift/Objective-C interop where necessary for location, lifecycle, permissions, notifications, and native SDKs.
- **Existing React Native app:** Keep intact as a behavioral/reference implementation during the migration. It is not the target for new production feature development unless explicitly decided.
- **Chat:** Future chat transport is XMPP/MongooseIM using a provider-independent Communication interface. Do not implement Firestore as the chat transport.
- **Backend:** Reuse existing backend contracts and Firebase project `see-me-c2979` where appropriate after inspecting current rules, auth, schemas, and cost implications. Sharing a Firebase project does not itself make two clients the same installed app.
- **Application identity:** Use a separate development application ID/bundle ID initially to enable side-by-side testing. Production identity, signing, app-store continuity, and data migration require a deliberate release plan.

## 4. Product phases
### P0 — Foundation
App shell, environments, navigation, design tokens, identity integration, data access boundaries, local persistence, permissions, logging, CI, unit/integration test setup.

### P1 — Location + Map
Permission education and request, current/last-known location, location engine, map surface, camera controls, provider boundary, live/realtime location, stale/offline states, battery-aware sampling, background behavior.

### P2 — Riding
Groups, invitation/join flow, membership, vehicle type, active ride lifecycle, live group map, participant state, leader/tail and separation indicators.

### P3 — Navigation + Trips
Destination search, route preview and real alternatives when provider supports them, vehicle/route preferences, navigation HUD, pause/resume/cancel/end semantics, recording, history, details, replay, save/archive/delete, trip/route sharing.

### P4 — Communication
XMPP/MongooseIM-based group and direct messaging behind a provider-independent interface; ride/map context, delivery state, retries, notifications. Voice/PTT is a later subphase after text reliability.

### P5 — Safety + Trust
SOS, emergency contacts, rider separation, help requests, response/resolve flow, incident history, block/report, privacy controls. Emergency location must never be public by default.

### P6 — Commercial + Community
Entitlements, subscriptions, clubs, route discovery, community help expansion, moderation and growth.

Phases are dependency guidance, not a requirement to polish all of one phase before starting the next. A later phase may begin when its contracts and critical dependencies are stable.

## 5. Domain ownership
| Domain | Owns | Must not own |
|---|---|---|
| Identity | User identity, session, profile, roles | Group ride state |
| Groups | Group metadata, membership, invites, join permissions | Navigation session or trip path |
| Riding | Active ride, participants, ride lifecycle | Historical trip storage |
| Location | Permission state, GPS stream, local buffer, tracking lifecycle | UI camera state |
| Map | Rendering primitives, markers, polylines, camera, viewport | GPS acquisition or ride authority |
| Navigation | Destination, route selection, guidance state, progress | Group membership |
| Trips | Recording, metrics, history, saved/archive state, trip/route sharing | Active ride membership |
| Communication | Conversations, messages, delivery state, XMPP transport | Authorization source for group membership |
| Safety | Incidents, SOS lifecycle, emergency audience | General chat ownership |
| Entitlements | Plans, limits, capability decisions | Client-only enforcement |

## 6. First-release strategy
The first MVP is not the whole roadmap. It is a reliable, testable riding loop:
1. User can sign in using the selected existing identity provider.
2. User can create/join a group and understand membership/invitation status.
3. User can grant/deny location permission with clear explanation and recovery guidance.
4. User sees their location and group riders on a map with correct freshness states.
5. User can search for a destination, inspect a route, and start navigation explicitly.
6. User can pause/resume/end the ride without losing or accidentally duplicating state.
7. Trip recording/history works with local persistence and defined sync behavior.
8. Critical errors, offline conditions, permission denial, and recovery are visible and tested.

Chat, SOS, subscriptions, public community, clubs, and advanced voice are not required to prove the first core riding loop, but their architecture must not be blocked by the MVP.

## 7. Feature definition of done
A feature is done only when:
- User journey and screen responsibilities are documented.
- Loading, success, empty, error, denied, offline, retry, and cancellation states are covered where relevant.
- Domain owner and state transitions are clear.
- Persistence, API contracts, authorization, and retention are defined.
- Unit and integration tests pass.
- Critical device flows are tested on Android; iOS-specific behavior is validated before claiming parity.
- Accessibility, contrast, touch targets, and day/night theme are checked.
- Sensitive information is not logged.
- Documentation and decision log are updated.
- No fake data or misleading status is shown in production paths.
