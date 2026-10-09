---
name: record-decision
description: Record a Rider App technical or product decision after the owner has approved it, preserving context, options, consequences, and status.
---
# Record an Approved Decision

1. Confirm the owner explicitly selected or approved the decision.
2. If approval is missing, do not record a proposal as confirmed; add it under Approval required.
3. Add a unique ID, date, context, options considered, recommendation, owner decision, and consequences to `docs/DECISION_LOG.md`.
4. For material architecture decisions, create `docs/adr/ADR-NNN-short-title.md` using the template in `docs/adr/ADR_TEMPLATE.md`.
5. Update references in blueprint/status docs if needed.
6. Do not rewrite historical decisions without preserving the change history.
