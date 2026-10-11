# Decision Log

Use this file to record confirmed decisions, open questions, and decisions that need owner approval. Do not silently convert an open question into a confirmed decision.

**ID scope:** the IDs in this log are this log's own sequence. The blueprint keeps a *separate* `D-xxx` sequence in `docs/blueprint/05_DECISIONS_AND_OPEN_QUESTIONS.md`, so the two are not interchangeable — e.g. blueprint `D-012` (monorepo) is unrelated to this log's `D-012` (spacing tokens). Always qualify a blueprint ID as `blueprint D-xxx`. Known pre-existing ambiguity: `docs/adr/ADR-002_MONOREPO_LAYOUT.md` references a bare `D-012` and means the *blueprint* monorepo decision.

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
| D-009 | Brick 0 pins: Kotlin 2.4.21, CMP 1.12.1, AGP 9.4.1, Gradle 9.8.1, JDK 21 | **Superseded in part by D-016:** the `android.builtInKotlin=false`/`android.newDsl=false` opt-outs existed for the single-module layout and were removed on 2026-10-11 by the ADR-009 migration. Version pins unchanged and verified compatible (AGP 9.4: max API 37, Gradle ≥ 9.6, JDK ≥ 17) |
| D-010 | Single `composeApp` Gradle module for Brick 0; layer boundaries are packages | See ADR-002; split modules only with real boundary pressure |
| D-011 | ktlint (`ktlint_official`, tool 1.8.0) is the formatting gate; generated code excluded | CI runs `ktlintCheck` alongside build and tests |
| D-012 | Spacing tokens follow the blueprint scale exactly (4/8/12/16/24/32 dp) and are named by value (`Spacing.S4`…`Spacing.S32`), plus a documented hairline `S2` for dividers | Brick 1; self-documenting call sites; replaces Brick 0's Xxs/Xs/Sm/Md/Lg/Xl/Xxl naming (which lacked a 12 dp step) |
| D-013 | Extended semantic colors (success, warning, info, live, stale, unavailable, surfaceElevated) are exposed via `LocalAppColorExtras`/`appColorExtras()`, not by forking Material3 `ColorScheme` | Brick 1; M3 has no slots for these roles (blueprint 01 §4, 07 §7.2); freshness colors must always be paired with text labels |
| D-014 | No icon-library dependency; a minimal in-repo `AppIcons` ImageVector set (Info, ArrowBack) covers shell affordances | Brick 1; revisit when a real icon family is approved; avoids unapproved dependency additions |
| D-015 | Logging privacy rules (blueprint D-011, brick 1 hardening review): structured `AppLogger` params with sensitive **keys** are the primary log path — never interpolate secrets/coordinates/payloads into message strings. `LogSanitizer` is defense in depth only | Rules + limitations + safe practices below |
| D-016 | AGP 9 module migration executed per ADR-009 (owner delegated the decision): `:androidApp` holds the Android application entry point (built-in Kotlin, no `kotlin-android`); `:composeApp` becomes a shared KMP module on `com.android.kotlin.multiplatform.library`; both AGP 9 compatibility flags removed | 2026-10-11; version pins unchanged; Android unit tests move to `:composeApp:testAndroidHostTest`; APK now at `androidApp/build/outputs/apk/debug/androidApp-debug.apk` |
| D-017 | Koin **4.2.2** is the DI framework for the KMP app (brick 2, per ADR-004): plain DSL only — no compiler plugin, no annotations, no `koin-android`; one container per process started at documented composition roots (`RiderAppApplication.onCreate` / desktop `main()` / `MainViewController()`), assembled from `commonAppModule + locationViewModelModule + <platform module>`; constructor injection; ViewModels via `viewModelOf`/`koinViewModel()`; other bindings singletons, ViewModels factory-scoped | All `io.insert-koin` artifacts share version 4.2.2 (mixed versions unsupported); built with Kotlin 2.3.20, verified compiling against Kotlin 2.4.21; future features add a common module + platform bindings to the existing roots — never a second container |
| D-018 | Provider-independent location foundation (brick 2, per ADR-004): `feature/location` common contract (`LocationProvider` with separate permission/services/current/last-known states, `SettingsOpener` recovery bridge) + Android adapter over Play services fused location **21.4.0** — on-demand single fixes only, 10 s current-fix timeout, foreground permission only (`ACCESS_COARSE`+`ACCESS_FINE`; **no** `ACCESS_BACKGROUND_LOCATION`), last-known always labeled `LastKnown`; iOS/desktop bind an explicit `UnavailableLocationProvider` until their adapters exist | Play services chosen over raw `LocationManager` for battery-smart priority selection; absence/failure degrades to a typed recoverable `ProviderFailure`/`PlatformUnavailable` — never a fabricated fix; iOS Core Location plan documented in ADR-004 §5; background/sampling policy deferred to Q-007 |
| D-019 | Coordinate-bearing models redact their own `toString()`: `GeoPoint` renders `GeoPoint(<redacted>)` and `LocationFix` inherits the redaction, so accidental logging or UI interpolation can never leak raw coordinates (blueprint D-011, brick 2); the location UI additionally displays metadata only (accuracy, age, source — never coordinates) | Regression-tested in `LocationPrivacyTest` (4 tests: model `toString`, logger-param path, keyed-coordinate sanitizer path); complements D-015's structured-params rule |
| D-020 | Map provider boundary + renderer (brick 3, per ADR-010): **Google Maps as owner-selected initial provider** — `feature/map` common contract (`MapCameraPosition`/`MapMarker`/`MapPolyline`/`MapStyle`/`MapCameraMoveReason`/`MapCapabilities`, `MapPlatformSupport`, `MapCameraController`, `MapViewModel`) with **no Google SDK types in commonMain**, coordinate range validation + `toString()` redaction at the `GeoPoint` boundary, `expect PlatformMapRenderer` seam — Android actual = maps-compose **9.0.1** (androidMain only; neutral-world camera start, SDK location layer disabled, markers/polylines render typed input only with zero demo data, dark mode via bundled night-style JSON) reusing the Brick 2 location contract for explicit recenter; iOS/desktop actuals = honest unavailable placeholders | Package boundary inside `:composeApp` — no new Gradle module (D-010); Google's docs lag at 8.4.0 (9.0.1 is Maven Central stable built with Kotlin 2.4.20); no implicit SDK location layer; gestures never acquire location or move the camera mid-recenter (manual control wins); iOS renderer **not implemented** — Xcode/SPM blocker documented in ADR-010 §5, Q-002 remains open for that |
| D-021 | Maps API-key handling: untracked root `secrets.properties` (git-ignored since Brick 0) → `manifestPlaceholders["MAPS_API_KEY"]` → `com.google.android.geo.API_KEY` meta-data; empty default keeps builds/tests/CI deterministic without a key; runtime check reads **presence/non-blankness only** (blank or untouched `YOUR_…` template ⇒ explicit "Map setup required" state, never a blank/fake map); value never hardcoded, printed, logged, or persisted; tracked `secrets.properties.example` documents setup + Android key restriction (`com.riderapp.dev` + SHA-1, Maps SDK for Android only) | No Google Cloud/billing changes made on the owner's behalf — key creation/restriction/billing is the owner's action (ADR-010 §4 troubleshooting table) |

### D-015 detail — logging privacy rules, sanitizer contract, and safe practices
**Rules (binding on all future feature code):**
1. Log via `AppLogger` structured params; use static message templates. `LogSanitizer.sanitizeParams` redacts any value whose key looks sensitive (token/secret/password/auth/session/cookie/api key/otp/pin/lat/lon/gps/coord/position/location/geo/address/altitude/accuracy/bearing/message/body/content/phone/email/emergency/sos/card/payment), and additionally scrubs remaining values with `sanitizeMessage` so a secret smuggled inside a "safe" value is still caught.
2. Never log raw GPS, tokens/credentials, message bodies, emergency data, or payment identifiers — not even "temporarily" or "only in debug". Log identifiers/freshness/counts instead (e.g. `fixAgeMs`, not `lat`/`lon`).
3. Never log request/response bodies or `Throwable.message`/stack traces that may embed payloads. `PrintAppLogger` prints only `throwable::class.simpleName` by design; a future platform logger must sanitize anything derived from throwables. `AppError.toString()` is log-safe; `AppError.debugDetails` is not for logs.
4. Tests/fixtures/docs must use obviously fake values, never real credentials, coordinates, or message content.

**Sanitizer contract (`core/logging/LogSanitizer`, commonTest `LogSanitizerTest` — 19 tests):** handles `key=value`, `key: value`, and JSON `"key": "value"` pairs whose key looks sensitive; quoted values; comma/space-separated multi-part values (coordinate lists, `Bearer <credential>`); nested JSON; URL query strings; unterminated quotes (redacted to end of line). Redaction stops at a token that itself looks like a new `label=`/`label:` pair, at `}`/`]`, at end of line, or at end of message.

**Documented limitations (accepted — a regex heuristic cannot be a complete secret detector):**
- A secret in free-form text **not preceded by a sensitive key** (e.g. a bare token in prose) is not detected — the defense is not logging it (rule 1/2).
- A multi-word sensitive value stops early if a continuation token itself looks like `label=value` with non-empty content (e.g. a credential containing a mid-token `=`/`:` followed by more text). Padded tokens (`…=`, `…==` at end) are handled.
- URL query strings after a sensitive key are over-redacted (rest of the URL swallowed) — safe direction, but log URLs as separate sanitized fields if this matters.
- Over-redaction of non-pair words following a sensitive value on the same line (e.g. `address: pickup near Main St` becomes fully redacted) — accepted; privacy wins over diagnostics.
- The guarantee is "best-effort redaction of known-shaped data", never "arbitrary text is safe".

**Verification:** `.\gradlew.bat :composeApp:testAndroidHostTest :composeApp:desktopTest ktlintCheck` (post-ADR-009 task names; runs the sanitizer regressions on both the Android host-test and desktop JVM targets).

## Approval required
| ID | Question | Owner decision | Status |
|---|---|---|---|
| Q-001 | Development Android/iOS application IDs | Implemented `com.riderapp.dev` (both platforms, "Rider App (dev)" labels) per ADR-008 proposal | Open — confirm or replace |
| Q-002 | Map SDK/provider for KMP implementation | **Google Maps selected as the initial provider by the owner (Brick 3 prompt, 2026-10-11)** — implemented per ADR-010 / log D-020/D-021: Android `maps-compose 9.0.1`, iOS planned via Google Maps iOS SDK 11.x (SPM), shared provider-free boundary, key handling in untracked `secrets.properties` | **Partially resolved** — unresolved cross-platform details remain: iOS renderer integration needs Xcode/SPM wiring + device verification (Q-004 blocker), desktop has no Google renderer (honest unavailable by design), and owner device acceptance of the map is pending |
| Q-003 | Auth provider and Firebase reuse details | Audit current implementation/security first | Open |
| Q-004 | iOS build target and distribution requirements | Minimum iOS 15.0 coded in iosApp; full Xcode validation pending (no Xcode on agent machine) | Open |
| Q-005 | Repository version control + hosting | Repo has no `.git` yet; CI workflow added but inactive until Git is initialized | Open — a remote now exists (`github.com/dixitsaini/RideWithMe`); CI run status unverified by the agent |
| Q-006 | AGP 10 structural migration: extract `:androidApp` (application entry point) and convert `composeApp` to the Android-KMP library plugin, then drop `android.builtInKotlin=false`/`android.newDsl=false` | **Resolved 2026-10-11 (delegated to technical lead):** executed as ADR-009 / log D-016. Both flags removed; build, tests, and ktlint verified on the new structure. iOS framework task unchanged; device acceptance still owner-pending | Resolved |
| Q-007 | Background location execution policy for active rides: whether to use `ACCESS_BACKGROUND_LOCATION` vs foreground service location type on Android, iOS background modes, sampling interval, and offline buffering (blueprint 05 §5 planned "background execution, sampling, buffering" policy) | **Deferred by design at brick 2** (ADR-004 §6): no background permission, service, or listener exists yet, and none may be added until the ride lifecycle (brick 4/7) defines the product behavior. Investigation recorded in ADR-004 §6 | Open — required before any background recording work |

## Decision record template
- ID:
- Date:
- Context:
- Options considered:
- Recommendation:
- Owner decision:
- Consequences:
