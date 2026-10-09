# Roadmap & Coding-Agent Execution Blueprint v2.0

## 1. Delivery model
Use small vertical-slice bricks. Each brick includes user experience, domain behavior, persistence/integration, automated tests, and device acceptance where applicable.

Do not postpone all UI. Every brick should produce a usable or testable experience with the relevant states and design-system tokens.

## 2. Suggested brick sequence
### Brick 0 — Repository and architecture baseline
- Inspect current RN source, original blueprints, backend rules/contracts, and environment.
- Create new KMP project separately.
- Pin Kotlin/Gradle/Compose/KMP versions based on current stable compatibility at implementation time.
- Build Android target in CI; document iOS build prerequisites.
- Establish design tokens, navigation shell, logging/error model, and test conventions.
- Output: clean build, architecture note, ADRs, and no product feature duplication.

### Brick 1 — Design system + app shell
- Semantic light/dark tokens, typography, spacing, touch targets, system bars.
- Map-first home shell with correct layout and accessible controls.
- Test screen states and theme changes.
- Do not add decorative screens without functionality.

### Brick 2 — Location foundation
- Permission education/request, permission state, services enabled state, current/last-known location.
- Android implementation first; define iOS interface and implementation plan.
- Lifecycle and background behavior spike.
- Device test permission denial, revocation, app background, screen lock, process recreation.

### Brick 3 — Map provider boundary
- Map renderer interface, provider selection, camera/viewport, markers, polylines, theme style.
- Validate pan/zoom/rotation/follow/recenter and map readability.
- Keep vendor-specific types inside adapters.

### Brick 4 — Group and ride lifecycle
- Groups/members/invitations, active ride authority, start-once, continue existing ride.
- Tests for all transitions, duplicate requests, back/cancel, membership changes.
- UI must reflect authoritative state.

### Brick 5 — Realtime group map
- Authorized member location, freshness states, reconnect/offline behavior, bounded location update load.
- Device test with multiple clients or deterministic simulator plus one real client.

### Brick 6 — Destination search + route preview
- Search/geocoding, route calculation, real alternatives, keyboard-safe search UI.
- No ride created before explicit start.
- Route styling/theme and camera behavior.

### Brick 7 — Active navigation + trip recording
- Navigation session, route progress, pause/resume/cancel/end/back, recovery.
- Local-first recording, metrics, completed trip summary/history.
- Test process death, offline, repeated actions, route provider errors.

### Brick 8 — Trip management and sharing
- Rename/archive/unarchive/delete/replay, private-by-default trip and route sharing, expiry/revoke.
- Authorization tests and shared-link error/expired/revoked states.

### Brick 9 — Communication integration (later)
- XMPP/MongooseIM adapter behind CommunicationRepository.
- First text and delivery states; voice/PTT only after reliability and platform constraints are assessed.
- Do not use Firestore as chat transport.

### Brick 10 — Safety + trust
- SOS, emergency contacts, separation, help response, resolution, report/block, incident history.
- Threat model and device tests before public release.

### Brick 11 — Commercial/community
- Entitlements, subscriptions, clubs, route discovery, moderation, growth.

## 3. Agent delegation rules
- One lead/orchestrator owns architecture, contracts, integration, and final acceptance.
- Parallel agents may work only on independent bounded tasks with agreed interfaces.
- Never let multiple agents modify the same worktree/files concurrently.
- For isolated parallel work, use separate branches/worktrees and merge via PR.
- Avoid asking agents to “implement everything.” Give a single brick, explicit scope, owned paths, dependencies, tests, validation commands, and forbidden changes.
- Agents must inspect existing source and tests before writing.
- Agents must not invent provider capabilities or report device testing they did not perform.
- Every report must list changed files, decisions, tests run/results, manual tests not performed, known limitations, and follow-up risks.

## 4. Standard agent prompt template
**Goal:** One user-visible capability and its domain outcome.

**Inspect first:** Existing source, relevant blueprint, tests, backend contracts.

**In scope:** Explicit screens, states, domain rules, persistence, platform integration.

**Out of scope:** Adjacent features and unrelated refactors.

**Contracts:** Interfaces and authoritative domain owners.

**Acceptance criteria:** Numbered, observable, including failure paths.

**Tests:** Unit, integration, UI, security, and device tests as appropriate.

**Commands:** Exact build/lint/test commands; report each result separately.

**Constraints:** No secrets in source/logs, no fake success/data, no unapproved schema/rule changes, no overlapping agent edits.

**Final report:** Summary, files, tests, manual validation, limitations, and recommended next brick.

## 5. Definition of a completed brick
- Acceptance criteria are met.
- Automated tests pass; failures are explained and not hidden.
- App builds for the claimed targets.
- Relevant device flow is performed or explicitly marked not tested.
- UI includes appropriate loading/empty/error/permission/offline states.
- No unapproved changes outside scope.
- Blueprint/ADR updated.
- Worktree clean or remaining changes clearly enumerated.
