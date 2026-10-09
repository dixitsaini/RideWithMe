---
name: start-brick
description: Start a new Rider App development brick by reading project rules, checking current status, clarifying scope and acceptance, and identifying approval-required decisions before coding.
---
# Start a Rider App Brick

1. Read `CLAUDE.md`, `AGENTS.md`, `docs/PROJECT_STATUS.md`, `docs/DECISION_LOG.md`, and relevant blueprint chapters.
2. Inspect Git status and relevant source/tests before proposing changes.
3. State: user outcome, in-scope files/modules, out-of-scope work, dependencies, UI states, domain/persistence/API behavior, failure/recovery behavior, tests, and manual device acceptance.
4. Separate verified facts, assumptions, and unknowns.
5. If a product, architecture, provider, privacy, security, cost, or irreversible decision is required, present concise options and stop for owner approval.
6. If approved, implement only the current brick. Do not move to the next brick.
7. End with a verification-based report and update `docs/PROJECT_STATUS.md`.
