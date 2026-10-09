---
name: verify-brick
description: Verify a Rider App brick before declaring it complete; run relevant checks, review acceptance criteria, and produce device testing steps.
---
# Verify a Brick

1. Read the approved brick scope and acceptance criteria.
2. Inspect the diff and working tree; identify unrelated changes.
3. Run relevant formatting, compilation, unit, and integration tests available in the environment.
4. Record exact commands and outcomes; distinguish passed, failed, blocked, and not run.
5. Review lifecycle, offline/retry, permissions, state transitions, accessibility/theme, privacy, and logs as relevant.
6. Request read-only test/security review when useful; do not allow multiple agents to edit the same files.
7. Produce manual device acceptance steps with expected results.
8. Update `docs/PROJECT_STATUS.md`, decision/ADR docs if needed, and list known limitations.
9. Never declare done if a required acceptance check is unverified; state the blocker.
