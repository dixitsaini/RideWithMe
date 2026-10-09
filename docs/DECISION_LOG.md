# Decision Log

Use this file to record confirmed decisions, open questions, and decisions that need owner approval. Do not silently convert an open question into a confirmed decision.

## Confirmed
| ID | Decision | Notes |
|---|---|---|
| D-001 | New client direction is KMP with Compose Multiplatform where appropriate | Native integrations remain available where needed |
| D-002 | Keep the existing React Native project intact as a reference | KMP implementation is separate |
| D-003 | UI and functionality are built together in vertical slices | Do not postpone all UI |
| D-004 | Map-first product experience | Core ride actions remain close to the map |
| D-005 | Future chat transport uses XMPP/MongooseIM behind provider-independent contracts | Do not port Firestore chat transport |
| D-006 | Firebase project `see-me-c2979` may be reused only after audit | Inspect auth, rules, schema, environment separation, and cost |
| D-007 | Opening map/search/route preview must not create an active ride | Explicit start action only; exactly once |
| D-008 | Do not silently end rides on Back/close/cancel | Define and test transitions |
| D-009 | Brick 0 pins: Kotlin 2.4.21, CMP 1.12.1, AGP 9.4.1, Gradle 9.8.1, JDK 21 | AGP 9 requires `android.builtInKotlin=false` + `android.newDsl=false` for the single-module KMP app template; deprecated, removed in AGP 10 — migrate before then |
| D-010 | Single `composeApp` Gradle module for Brick 0; layer boundaries are packages | See ADR-002; split modules only with real boundary pressure |
| D-011 | ktlint (`ktlint_official`, tool 1.8.0) is the formatting gate; generated code excluded | CI runs `ktlintCheck` alongside build and tests |

## Approval required
| ID | Question | Owner decision | Status |
|---|---|---|---|
| Q-001 | Development Android/iOS application IDs | Implemented `com.riderapp.dev` (both platforms, "Rider App (dev)" labels) per ADR-008 proposal | Open — confirm or replace |
| Q-002 | Map SDK/provider for KMP implementation | Audit existing contracts/keys and propose options before commitment | Open |
| Q-003 | Auth provider and Firebase reuse details | Audit current implementation/security first | Open |
| Q-004 | iOS build target and distribution requirements | Minimum iOS 15.0 coded in iosApp; full Xcode validation pending (no Xcode on agent machine) | Open |
| Q-005 | Repository version control + hosting | Repo has no `.git` yet; CI workflow added but inactive until Git is initialized | Open |

## Decision record template
- ID:
- Date:
- Context:
- Options considered:
- Recommendation:
- Owner decision:
- Consequences:
