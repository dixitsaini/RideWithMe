---
name: implement-screen
description: Implement or update one Rider App screen or UI vertical slice in Compose Multiplatform with approved behavior, design tokens, accessibility, and complete UI states.
---
# Implement One Screen / UI Slice

1. Read the screen's requirements in `docs/blueprint/07_SCREEN_BY_SCREEN_UI_SPEC.md` and current design-system code.
2. Confirm the accepted user flow and actions; do not invent behavior.
3. Define layout hierarchy and reusable components before coding.
4. Include relevant loading, success, empty, error, offline, permission-denied, stale, and recovery states.
5. Use semantic theme tokens, support light/dark, screen readers, font scaling, focus order, and touch targets.
6. Wire real state and actions; no inert buttons or fake data.
7. Add/update tests for behavior and state rendering.
8. Run checks and report exact evidence. If the API/domain contract is missing, stop and ask the lead instead of inventing it.
