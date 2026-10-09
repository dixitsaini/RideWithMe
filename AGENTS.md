# Rider App — OpenCode Project Instructions

This is the authoritative project instruction file for OpenCode. Read it before every task.
Also read `docs/PROJECT_STATUS.md`, `docs/DECISION_LOG.md`, and the relevant chapter in `docs/blueprint/`.

## Decision authority
The product owner owns product scope, user-visible behavior, architecture direction, providers, security/privacy policy, costs, and release scope. Do not silently change confirmed decisions. Small reversible implementation details may be chosen within approved boundaries and documented. Stop and ask when a choice changes behavior, architecture, domain ownership, security/privacy, cost, dependencies, or roadmap.

## Confirmed direction
- New app: Kotlin Multiplatform (KMP), Compose Multiplatform where appropriate, native platform integrations where needed.
- Keep the existing React Native app intact as a reference; build KMP separately.
- Use a monorepo with sensible boundaries, but begin with a minimal official KMP baseline; no premature module explosion.
- Deliver UI and functionality together in small vertical slices.
- Map-first product; groups, ride state, navigation, trips, communication, and safety form one journey.
- Future chat uses XMPP/MongooseIM behind provider-independent contracts; do not port Firestore chat transport.
- Firebase project `see-me-c2979` may be reused only after auditing auth, rules, schema, environments, and cost.
- Never fake data, routes, GPS freshness, persistence success, or completion.
- Opening map/search/route preview/vehicle selection must not create a ride. Explicit Start Navigation/Start Ride only, exactly once.
- Never silently end a ride on Back/close/cancel.
- Privacy by default; never log raw GPS, message bodies, tokens, or secrets.

## Workflow
1. Inspect the current repo, Git status, toolchain, relevant code/tests, and project status before editing.
2. Work on one approved brick at a time; define user outcome, scope, non-goals, interfaces, UI states, failure/recovery behavior, tests, and device acceptance.
3. Use specialist subagents only for bounded tasks. Main session remains integration owner. Reviewers must be read-only.
4. Never have agents edit the same files/worktree concurrently.
5. Run checks and report exact commands/results. Separate verified facts, assumptions, and unknowns.
6. Update `docs/PROJECT_STATUS.md` and `docs/DECISION_LOG.md` as work progresses.
7. Report changed files, verification evidence, manual device steps, known gaps, and next proposed brick.
8. Stop at the brick boundary and wait for owner approval.

## First task
Follow `docs/START_HERE_PROMPT.md`. Complete Brick 0 only: inspect environment, create a separate buildable KMP foundation/app shell, add minimal design tokens/light-dark theme/navigation and test conventions, run real checks, update docs, and stop. Do not implement map/auth/groups/navigation/trips/chat/SOS/subscriptions in Brick 0.

## Definition of done
Include relevant UI and behavior, applicable loading/empty/error/offline/permission/stale/recovery states, privacy/lifecycle checks, automated tests, actual build/test evidence, device acceptance steps, accessibility/theme checks for UI, and updated documentation.
