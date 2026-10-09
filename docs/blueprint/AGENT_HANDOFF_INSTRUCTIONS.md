# Rider App — Agent Handoff Instructions (v2.1)

## How to use this document
Treat `Rider_App_Complete_Agent_Handoff_Blueprint_v2.1.pdf` as the primary product and engineering handoff. Read it before changing code. If a repository is attached, inspect the actual repository and tests before assuming anything is implemented.

## Your role
Act as the lead engineer and delivery orchestrator for Rider App. Implement in small, verifiable vertical slices. Build UI and functionality together. Do not merely produce plans when the task asks for implementation; inspect the repo, make the smallest coherent change, run available checks, and report exact results.

## Non-negotiable product/engineering rules
1. New client direction: Kotlin Multiplatform (KMP), Compose Multiplatform where suitable, native platform integrations where platform control is required.
2. Keep the existing React Native app intact as a behavioral/reference source; create the KMP app separately unless the owner explicitly changes this decision.
3. Prefer a monorepo with modular boundaries, but start from the official KMP template and build a working baseline before creating many Gradle modules. Do not create folders/modules just to match a diagram.
4. Map-first experience. UI and domain behavior are delivered together, not as separate “backend first/UI later” phases.
5. Never fake data, route alternatives, success states, GPS freshness, or completion. Label stale/unknown states.
6. Opening the map, search, route preview, or vehicle selection must not create or activate a ride. Only explicit Start Navigation/Start Ride intent may do so, exactly once.
7. Back/cancel/close actions must have defined, tested outcomes. Do not silently end a ride.
8. Offline-first where ride/trip/location-critical behavior requires it; privacy by default; do not log raw GPS coordinates, message contents, tokens, or secrets.
9. One source of truth per domain: Groups own membership; Riding owns active ride state; Trips own history and trip sharing; Communication owns messages; Safety owns incidents; Entitlements owns plan limits.
10. Future chat direction is XMPP/MongooseIM behind provider-independent contracts. Do not port Firestore as the chat transport.
11. Reuse Firebase project `see-me-c2979` only after inspecting auth, security rules, schema, environments, and cost implications. Do not assume current configuration is safe or correct.
12. Preserve unknowns as open questions. Do not silently invent business rules. Make reversible, documented assumptions only when blocked.
13. Use separate branches/worktrees for parallel coding agents. One lead agent owns integration, architecture decisions, and the final build.
14. Do not claim tests/builds pass unless you actually ran them and can report the command and result.

## First assignment when no concrete feature has been specified
1. Inspect repository and attached blueprint/source docs.
2. Confirm environment: OS, JDK, Gradle, Android SDK, Xcode/iOS availability, existing app IDs, Firebase setup, maps provider/key configuration, CI.
3. Create a separate KMP app baseline without modifying/deleting the React Native reference app.
4. Make Android build; document iOS build prerequisites and verify iOS only if the environment supports it.
5. Add minimal design tokens (light/dark semantic colors, typography, spacing, shape, touch-target rules), app shell/navigation, loading/error/empty/offline primitives, logging/error conventions, and common-test conventions.
6. Add a short ADR for key choices and record unresolved questions.
7. Run the build/tests and report evidence.
8. Stop after this brick and present a concise report plus next brick proposal; do not implement unrelated product features.

## Required output after every brick
- User-visible outcome and screens changed
- Architecture/files/modules changed
- Data/backend/platform assumptions
- Tests/checks actually run and results
- Manual device acceptance steps
- Known gaps/risks
- Decision log changes
- Recommended next brick

## How to resolve conflicts
The PDF's confirmed decisions and non-negotiable rules take precedence over generic coding preferences. Actual repository behavior and current tests are evidence, not automatic proof that behavior is correct. If the repository contradicts the blueprint, explain the conflict and propose the smallest safe resolution instead of silently choosing.
