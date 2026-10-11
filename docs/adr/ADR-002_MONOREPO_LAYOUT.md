# ADR-002: Monorepo Layout and Module Split Criteria

- Status: Accepted (per owner-confirmed D-012 direction; layout refined during Brick 0)
- Date: 2026-10-09
- Decision owner: Product owner
- Related decision IDs: D-012, blueprint 02 §2–3

## Context
The blueprint recommends a monorepo with modular architecture but warns against premature module explosion. Brick 0 must establish the smallest structure that builds cleanly while keeping presentation/domain/data/platform responsibilities clear.

## Options
1. Single Gradle module (`composeApp`) with package-level layer boundaries — smallest graph, fastest builds; risk: weaker compile-time enforcement of boundaries.
2. `composeApp` + `shared` modules now — closer to the blueprint's conceptual layout; cost: extra indirection with no feature content yet.
3. Full `core:*` + `feature:*` module graph now — strongest enforcement; cost: premature fragmentation, slower iteration, harder reviews.

## Recommendation
Option 1 for Brick 0. Logical modules exist as packages (`core/common`, `core/designsystem`, `core/logging`, `core/navigation`, `feature/*`). A package becomes a Gradle module only when one of these justifies it: independent builds, separate ownership, enforced dependency direction, or test-speed isolation. The blueprint's conceptual multi-module layout (blueprint 02 §2) remains the target once features land.

## Owner decision
Approved as the Brick 0 baseline implementation of confirmed D-012; revisit at the first vertical feature slice that needs a hard boundary (likely location/map).

## Consequences
- Positive: minimal review surface, fast local iteration, reversible.
- Negative/trade-offs: layer rules are convention-only until modules exist; dependents could accidentally couple layers (mitigated by review + tests).
- Follow-up work: extract `core:*`/`feature:*` modules when a real boundary pressure appears; keep ADR updated.
- Update 2026-10-11: the first split happened for toolchain reasons, not boundary pressure — AGP 9
  requires the Android entry point in its own module. See **ADR-009** for the `:androidApp` +
  `:composeApp` structure now in place. The criteria above still govern any further splits.
