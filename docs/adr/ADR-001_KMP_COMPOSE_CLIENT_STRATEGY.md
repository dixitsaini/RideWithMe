# ADR-001: Kotlin Multiplatform + Compose Multiplatform Client

- Status: Accepted (per owner-confirmed D-001/D-002)
- Date: 2026-10-09
- Decision owner: Product owner
- Related decision IDs: D-001, D-002, D-003 (blueprint), D-012

## Context
The Rider App needs a new client implementation while the existing React Native app stays intact as a behavioral reference. The product is map-first with heavy platform integration (location, background work, notifications), so business logic and stable UI should be shared where practical without losing native control.

## Options
1. Kotlin Multiplatform + Compose Multiplatform (shared UI + shared domain), native platform integrations where needed — maximum sharing, one language for domain/UI, strong Android Studio tooling; cost: iOS toolchain complexity, smaller ecosystem than RN for some libraries.
2. Continue React Native for the new client — mature ecosystem and existing team knowledge; cost: duplicates the app being replaced, weaker story for deep background location and shared typed domain state.
3. Two fully separate native apps — best platform fidelity; cost: double maintenance, divergent behavior.

## Recommendation
Option 1, per confirmed owner direction. This ADR records the already-confirmed decision and the validation approach: every critical integration (maps, background location, XMPP, push) must be proven behind a provider-independent contract before commitment.

## Owner decision
Confirmed by product owner (D-001, D-002, D-003 in docs/DECISION_LOG.md and blueprint 05 §1).

## Consequences
- Positive: shared domain and UI, single testable state layer, native escape hatches preserved.
- Negative/trade-offs: iOS builds require macOS + Xcode; some Android-only dependency friction with AGP 9 (see D-009).
- Follow-up work: validate map provider, location background behavior, and XMPP integration on real devices per phase plans.
