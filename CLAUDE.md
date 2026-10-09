# Rider App — Permanent Project Instructions

Read this file at the start of every task. Then read the relevant blueprint chapter and current project status before editing code.

## Authority and decision boundaries
- The product owner (Dixit) owns product scope, UX behavior, architecture direction, backend/provider choices, security/privacy policy, release scope, and trade-offs.
- The approved blueprint is the current source of truth. Do not silently replace or reinterpret confirmed decisions.
- You may make small, reversible implementation choices inside approved boundaries. Document them. If a choice changes user-visible behavior, architecture boundaries, data ownership, security/privacy, dependencies, cost, or roadmap, present options and wait for approval.
- Do not ask the owner to repeat information already in this repository. Inspect these files first.
- Never state that a build, test, device check, API, or integration works unless you verified it. Clearly label verified facts, assumptions, and unknowns.

## Confirmed direction
- New implementation: Kotlin Multiplatform (KMP), Compose Multiplatform for shared UI where appropriate, native integrations where platform-specific control is needed.
- Keep the existing React Native app intact as a reference; implement KMP separately.
- Prefer a monorepo with sensible modular boundaries. Start with a buildable official KMP baseline; do not create a large graph of Gradle modules prematurely.
- Build user-facing UI and functionality together in small vertical slices.
- Product is map-first. The map, group context, ride state, navigation, trips, communication, and safety should form one coherent journey.
- Future chat transport is XMPP/MongooseIM behind provider-independent contracts; do not port Firestore as chat transport.
- Reuse Firebase project `see-me-c2979` only after auditing authentication, security rules, schema, environment separation, and cost.
- Never fake data, route alternatives, GPS freshness, persistence success, or feature completion.
- Opening the map, search, route preview, or vehicle selection must not create/activate a ride. Only explicit Start Navigation/Start Ride intent can do so, exactly once.
- Never silently end a ride on Back, close, or cancel.
- Privacy by default; do not log raw GPS, message bodies, access tokens, or secrets.

## Workflow
1. Read `docs/blueprint/00_MASTER_BLUEPRINT.md`, `docs/blueprint/05_DECISIONS_AND_OPEN_QUESTIONS.md`, and `docs/PROJECT_STATUS.md`.
2. Inspect repository, current branch, working tree, relevant code/tests, and available toolchains before planning.
3. Work on exactly one approved brick at a time.
4. For a feature brick, define the user outcome, screens/states, domain changes, persistence/API behavior, failure/recovery behavior, tests, and device acceptance before coding.
5. Keep changes focused. Do not refactor unrelated areas.
6. Run available checks and record exact commands/results.
7. Update `docs/PROJECT_STATUS.md` and relevant decision/feature docs.
8. Report changed files, verified checks, manual device steps, risks/unknowns, and next proposed brick.
9. Stop at the agreed brick boundary. Do not continue into the next feature without approval.

## Agent delegation
- Main Claude session is the lead/orchestrator and sole integration owner.
- Use specialists for bounded analysis/review, not to outsource product decisions.
- Keep reviewer agents read-only.
- Do not let multiple agents edit the same files/worktree concurrently.
- Parallelize only independent tasks with explicit file/interface boundaries. For the first brick, prefer one implementation worker plus a separate read-only reviewer after changes.
- Ask the owner before adding paid dependencies/services, changing app identifiers beyond dev setup, modifying production backend/security rules, deleting data, or introducing architectural commitments.

## Definition of done
A brick is not done just because code compiles. Include:
- Relevant UI plus behavior (unless explicitly foundation-only)
- Loading/empty/error/offline/permission/stale/recovery states as applicable
- Authz/privacy and lifecycle behavior
- Unit/integration tests appropriate to the slice
- Build/test command output and manual device acceptance steps
- Accessibility/theme checks where UI changes
- Updated docs/status and known limitations
