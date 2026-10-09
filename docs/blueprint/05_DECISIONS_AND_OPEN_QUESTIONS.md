# Decisions & Open Questions — Rider App v2.0

## 1. Confirmed direction
| ID | Decision | Status |
|---|---|---|
| D-001 | Rider App is a map-first riding platform; groups, navigation, communication, trips, and safety attach to a journey | Confirmed |
| D-002 | New client direction is KMP with Compose Multiplatform where appropriate and native platform integrations when needed | Chosen direction; validate critical integrations |
| D-003 | Keep existing React Native app intact as reference during new implementation | Confirmed |
| D-004 | UI/UX is developed from the start alongside domain logic and integration | Confirmed |
| D-005 | Deliver in small vertical-slice bricks with automated tests and device acceptance | Confirmed |
| D-006 | Future chat uses XMPP/MongooseIM behind provider-independent communication contracts, not Firestore chat transport | Confirmed direction; inspect existing XMPP codebase before integration |
| D-007 | Reuse Firebase project `see-me-c2979` where appropriate after auditing auth, rules, data compatibility, and cost | Conditional |
| D-008 | Use separate development app identity initially; production app identity migration is deliberate | Confirmed |
| D-009 | Opening map/search/route preview/vehicle selection does not create a ride; explicit start creates/activates it once | Confirmed product rule |
| D-010 | Trips and routes remain private unless explicitly shared; revoke blocks future access but cannot erase recipient copies | Confirmed |
| D-011 | Location, messages, emergency details, tokens, and payment identifiers are sensitive and must not be logged | Confirmed |
| D-012 | Prefer monorepo with modular architecture; do not build one giant module or unnecessary microservices | Recommended direction |

## 2. Decisions requiring repository/backend inspection
- Current authentication provider and whether existing user identities should remain identical in new app.
- Current Firestore/Realtime Database rules, schemas, indexes, and environment separation.
- Whether current Firebase backend can support the desired KMP client without rule/schema changes.
- Existing XMPP/MongooseIM codebase capabilities, authentication bridge, MUC configuration, delivery receipts, push, history, and hosting/operating cost.
- Map provider and routing provider selection, terms, coverage, quotas, pricing, and offline capability.
- Whether Google Maps or MapLibre should be the initial Android/iOS map implementation.
- Background location policy and exact Android/iOS permission levels needed for each user journey.
- Production package/bundle IDs, signing, app-store migration, and upgrade compatibility.
- Local database choice, encryption needs, migrations, retention, and export/deletion requirements.
- Whether MVP is Android-first or must launch Android and iOS together.

## 3. Monorepo terminology
**Monorepo:** one Git repository containing related apps/modules/docs/build logic. Recommended for this project if it helps agents and maintainers share contracts and CI.

**Modular monolith:** one deployable application with well-separated internal modules. A good default for the client and any backend component that does not need independent deployment.

**Not the same thing:** A monorepo can contain multiple applications; a monolith can live in a single repository or a monorepo. Do not create microservices just because the repo is a monorepo.

## 4. Architecture decision records to create
- ADR-001: KMP + Compose Multiplatform client strategy.
- ADR-002: Monorepo layout and module split criteria.
- ADR-003: Map provider abstraction and first provider.
- ADR-004: Location permission, background execution, sampling, and buffering policy.
- ADR-005: Backend reuse, environment separation, identity and authorization.
- ADR-006: XMPP/MongooseIM integration boundary and identity mapping.
- ADR-007: Local trip storage, recovery, retention, and sync.
- ADR-008: Application IDs and production migration plan.

## 5. Blueprint change policy
When a product behavior, API contract, security boundary, module owner, MVP scope, or release gate changes:
1. Update the relevant blueprint.
2. Add or update an ADR for an architectural decision.
3. Implement against the revised contract.
4. Add regression tests for the changed behavior.
5. Record migration and backward-compatibility implications.
