# KMP + Compose Multiplatform Architecture Blueprint v2.0

## 1. Architecture goals
- Share business rules and as much stable UI as practical.
- Preserve platform-specific control for background location, permissions, maps, notifications, app lifecycle, and OS integrations.
- Make provider replacement possible at boundaries, not by scattering vendor types through domain code.
- Keep domain state authoritative and testable without UI or network.
- Avoid premature microservices or an unnecessarily fragmented module graph.

## 2. Monorepo definition and recommendation
The term is **monorepo**: one version-controlled repository containing related projects/modules. It is not the same as a monolithic application.

Recommendation: use a **single monorepo with modular architecture**, containing the KMP app, platform-specific code, shared modules, tests, build logic, and docs. Avoid a single giant module. Do not introduce multiple separately deployed backend services unless justified.

Suggested initial structure (adapt to the official KMP/Compose project template and Gradle conventions in use):
```text
rider-app/
  README.md
  docs/
    blueprint/
    decisions/
    api-contracts/
  gradle/
    libs.versions.toml
    wrapper/
  build-logic/                 # only if convention plugins justify it
  shared/
    src/commonMain/            # shared Kotlin code
    src/commonTest/
  composeApp/
    src/commonMain/            # shared Compose UI
    src/androidMain/
    src/iosMain/
  androidApp/                  # Android entry point, manifests, services
  iosApp/                      # Xcode project, Swift entry point/native bridges
  modules/                     # add modules only when boundaries/ownership warrant it
  tools/
  .github/workflows/
```
This is a conceptual layout, not a command to force every folder into the first commit. Start with the smallest official template structure that builds cleanly; add Gradle modules when a stable boundary and test isolation justify them.

## 3. Suggested logical modules
Initially these may be packages within `shared` rather than separate Gradle modules. Split into separate modules only when independent builds, ownership, dependency enforcement, or test speed justify it.
- `core:common` — result/error types, clock, IDs, dispatchers, serialization conventions.
- `core:designsystem` — semantic tokens, typography, spacing, shared components.
- `core:navigation` — app navigation destinations and route arguments, not domain ownership.
- `core:network` — HTTP client configuration, auth injection, serialization, retry policy.
- `core:database` — local persistence abstractions and implementation.
- `core:observability` — privacy-safe logs, metrics, crash reporting abstractions.
- `feature:identity`
- `feature:groups`
- `feature:location`
- `feature:map`
- `feature:riding`
- `feature:navigation`
- `feature:trips`
- `feature:sharing`
- `feature:communication`
- `feature:safety`
- `feature:entitlements`

## 4. Layer rules
**Presentation:** Compose screens, UI state, ViewModels/presenters, event handling. No direct Firebase/XMPP/map SDK calls in screens.

**Domain:** entities, value objects, use cases, validation, state machines, repository interfaces. No framework or vendor imports.

**Data:** repository implementations, network/local data sources, DTO mapping, sync/retry logic.

**Platform:** Android/iOS implementations for location, permissions, background services, notifications, map SDKs, secure storage, app lifecycle, and platform channels/interop.

Rules:
- Dependency direction is presentation → domain; data/platform implement domain contracts.
- Domain must not import Compose, Android UI, Swift UI, Firebase SDK, XMPP SDK, Google Maps, MapLibre, or routing-provider SDK types.
- Avoid exposing vendor DTOs in public domain interfaces.
- Use injected clock, ID generator, dispatcher, and provider interfaces for deterministic tests.
- Keep UI state separate from persisted domain state.
- Screens trigger use cases; they do not contain business rules.
- Do not make a new Gradle module for every tiny class; package boundaries first, module boundaries when justified.

## 5. Key provider contracts
Define interfaces before integrating concrete providers:
- `LocationProvider`: permission/status, current/last-known location, stream, tracking lifecycle, accuracy/timestamp metadata.
- `MapRenderer`: readiness, markers, polylines, camera/viewport, theme/style, user gesture events, disposal.
- `GeocodingProvider` / `PlaceSearchProvider`
- `RoutingProvider`: route candidates, geometry, distance, ETA, provider attribution/limitations.
- `RealtimeLocationRepository`: publish/observe location with auth, reconnect, stale state, and bounded buffering.
- `TripRepository`: local-first recording, history, detail, archive/delete, sharing linkage.
- `CommunicationRepository`: provider-independent conversations/messages; future implementation backed by XMPP/MongooseIM.
- `SafetyRepository`: incident lifecycle and authorization.
- `AuthRepository`: identity/session contract; implementation must be verified against current backend.
Provider contracts should expose capabilities and limitations rather than pretending every provider supports the same behavior.

## 6. Data and lifecycle
- Group membership is authoritative in Groups.
- Active ride is authoritative in Riding; UI navigation stack is not the source of truth.
- Navigation session is separate from ride existence; route preview is not an active ride.
- Trip recording is durable locally before any best-effort sync.
- Sharing grants are private by default, owner-controlled, expiring where applicable, and revocable for future access.
- Chat membership/permissions derive from authoritative group/identity policy; XMPP room membership must be synchronized with that authority.
- Safety incident state is owned by Safety.
- Use stable IDs and idempotent mutations for create/start/join/end operations.
- Explicitly define behavior when app process dies, network disappears, user signs out, permission is revoked, or group membership changes.

## 7. Location and background execution
- Request least privilege necessary, in stages.
- Explain why permissions are needed before prompting.
- Separate permission status, OS location services, fix availability, current fix freshness, and last-known fix.
- Define sampling policy for idle, active ride, navigation, and background; tune based on battery and freshness measurements.
- Buffer location/trip samples locally with bounded retention and safe replay.
- Never log raw GPS coordinates.
- Android and iOS lifecycle/background constraints require platform-specific implementations and device testing. Shared Kotlin logic does not remove OS restrictions.

## 8. Backend and security
- Reuse Firebase project `see-me-c2979` only after auditing current auth, database rules, data ownership, and billing implications.
- Do not duplicate sensitive backend data simply to make clients easier to build.
- Enforce authorization at the backend; UI hiding is not security.
- Do not put secrets in client-visible configuration. API keys intended for mobile SDKs must be restricted by package/bundle identity and API.
- No precise location, message content, tokens, or emergency data in analytics/logs.
- Separate dev/test/prod environments and credentials.
- Test rule denial as well as allowed access.

## 9. Testing architecture
- Common unit tests: domain models, validators, state machines, use cases, route progress, ride transitions, trip metrics.
- Data tests: DTO mapping, persistence, retries, idempotency, migration.
- Contract tests: provider adapters and backend API behavior.
- UI tests: semantics, screen states, critical interaction paths.
- Platform tests: permission flows, background/foreground, app termination/recovery, maps, notifications.
- Device acceptance: real Android device first; iOS validation required before declaring iOS release-ready.

## 10. Monorepo operating rules
- One canonical blueprint and decision log.
- One main branch; small PRs per brick.
- CI checks formatting, static analysis, unit tests, relevant integration tests, and buildability.
- Pin toolchain and dependency versions; use Gradle version catalog.
- Do not run competing agents in the same worktree or have them edit overlapping files concurrently.
- Agent tasks must name owned files/modules, interface dependencies, tests, and forbidden scope.
- Prefer one orchestrating agent to define contracts and integrate bounded agent work.
