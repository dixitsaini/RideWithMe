# Verification Results — Brick 11: MVP Integration Hardening & Android Acceptance

Date: 2026-10-17
Environment: macOS (darwin), Gradle 9.8.1, JDK 26 (launcher) / JDK 17 (compile), Android SDK 37, AGP 9.4.1, CMP 1.12.1, Kotlin 2.4.21. Device: headless emulator `emulator-5574` (AVD `Medium_Phone_API_17_AOSP`-class, Android 17, 1080×2400), app `com.riderapp.dev` via `:androidApp:installDebug`.

## Scope

Brick 11 is a **verification-only brick**: no new features. It exercised the integrated Bricks 4–10 app end-to-end on a real emulator in the **keyless baseline** (no `secrets.properties`, no `androidApp/google-services.json` — the owner has not provided either), found and fixed only **demonstrated defects** (each with a root cause and a pinned regression test), re-ran the whole check suite from scratch, and ran the privacy audit. Per project rules, the brick never fakes data, routes, GPS, persistence, or completion; where live cloud services are unconfigured, only their honest unavailable/unconfigured surfaces were verified.

## Defects found and fixed during verification (all reproduced on device first)

1. **Keyless launch crash (Places binding resolved eagerly).** On a fresh keyless install the app force-closed on open: `Places.createClient(...)` was invoked at Koin graph resolution regardless of SDK configuration. Fix in `InitKoin.android.kt`: the `DestinationSearchRepository` binding now goes through a decision function that reads the configured flag from the resolved key source and binds `UnavailableDestinationSearchRepository` with the static payload-free `PLACES_SEARCH_UNAVAILABLE_REASON` when the Places SDK is not configured. Regression: `AndroidDestinationSearchBindingTest` (4 tests) — unconfigured → typed `PlacesError.PlatformUnavailable` with the exact reason present; configured → the real gateway is constructed; reasons never carry key material.
2. **Map setup notice invisible on device (brick-8 regression).** The dashboard of earlier bricks claimed the honest "Map setup required" notice was always reachable, but on a keyless device the whole map region appeared blank. Instrumented verification proved the state machinery was correct all along (`SetupRequired`, `AndroidMapPlatformSupport.hasUsableApiKey()=false`, the notice composable composing with the right text and measured sizes) — the notice was `fillMaxSize` **top-aligned** inside the map box and sat *behind* the brick-8 `DestinationPlannerOverlay`, whose opaque cards (search card, origin card) covered the notice region at the keyless gap state. Fix in `MapSection.kt`: child order unchanged (renderer states first, planner overlay last), the notice content is now **vertically centered** so it renders through the visible gap between the overlay cards when the planner is idle; while a search is active, the expanded search card surfaces its own honest unavailable reason instead (a "notice above the overlay" alternative was tried and rejected — it collides with the actively-typed search card + IME, also on device). The documented layering comment in `MapSection.kt` was updated.
3. **Keyless crash on Groups (Firebase chain resolved eagerly).** Tapping Groups force-closed the app: `GroupUseCases → AuthRepository → FirebaseAuth` singleton resolution threw `IllegalStateException: "Default FirebaseApp is not initialized in this process com.riderapp.dev"` (`FirebaseInitProvider: FirebaseApp initialization unsuccessful` — no `google-services.json`). Fix in `InitKoin.android.kt`: `firebaseConfigured(app)` (`FirebaseApp.getApps(app).isNotEmpty()`) plus a generic `firebaseDependent(configured, reason, unavailable, configuredGateway)` decision mirroring the Places one; **all six** Firebase-touching bindings (`AuthRepository`, `UserProfileRepository`, `GroupRepository`, `InvitationRepository`, `RideRepository`, `LiveLocationRepository`) now resolve the configured Firebase implementations only when Firebase is actually initialized, and the payload-free `Unavailable*Repository` implementations (the same classes iOS/desktop already bind) with per-feature `FIREBASE_*_UNAVAILABLE_REASON` constants otherwise. `FirebaseAuth`/`FirebaseFirestore` singletons remain bound but can only resolve on the configured path. Regression: `AndroidFirebaseBindingTest` (5 tests) — unconfigured → typed honest failures with the exact static reasons (no `YOUR_` placeholders, `google-services.json` guidance present); configured → the real gateway branch runs exactly once.
4. **Aspect kept honest in the auth UI:** with Firebase unconfigured the sign-in attempt surfaces the screen's friendly "Authentication is not configured. Contact support." message mapped from the typed `ConfigurationError`; the platform setup guidance carried in the error's details is for the developer log/`About` layering, not the sign-in banner (verified on device — no crash, no fabricated success).

## Device/emulator flow verified (keyless baseline, all states seen on screen)

- Fresh install → app opens, Home renders, **no crash** (defect 1 fix).
- Home map region: **"Map setup required"** + the same guidance shown on the desktop/target surface, centered and visible through the open planner gap (defect 2 fix; uiautomator dump shows the notice strings present in the visible band, y≈684–882).
- Location education card → **Continue** → app's own "Waiting for your response to the system prompt…" state → system permission dialog → **While using the app** → "Getting your current location…" → fix settled: "Current location — Accurate to about 5 m · updated just now · source: fused", **no coordinates rendered anywhere**; **Refresh** re-acquires.
- **Use my location as start** → "Finding your starting point…" → "Start: My current location".
- Search overlay: tapping into search, typing "test" → honest Places-unavailable reason surfaced by the search card (no fabricated suggestions).
- **Groups** → no crash (defect 4 fix) → honest signed-out empty state ("Sign in to see your groups" / "Groups let you plan rides with people you trust."). **Sign in** → form renders (email/password, masked entry, eye toggle, disabled until filled, Sign Up / Forgot links). Filled with a throwaway test credential and tapped Sign In → the honest unconfigured-error banner, form intact, no crash.
- **Trips** → honest empty state ("Your trips — No trips yet — Trips you record while navigating are saved on this device. They are never uploaded."). **About this build** → renders.
- System Back chains: Groups → Home; sign-in → Groups; no dead ends observed.
- Dark mode: `cmd uimode night yes` on Home + Trips — dark surfaces, readable text, mint accents retained, notice still visible. Restored to day.
- Crash check: `logcat -d` after the full flow → **0 FATAL exceptions**, app stayed foreground (`topResumedActivity` = `com.riderapp.dev MainActivity`) across every navigation listed above.

## Privacy audit (device logcat, full flow above)

`adb logcat -d` over the whole session: **no coordinates, no place names, no API keys, no tokens, no message bodies** in any app-related line; `grep FATAL EXCEPTION` → 0 (post-fix). The typed test e-mail appears only in the `adbd` line for the automation's own `input text` injection — not app logging. Matches D-015/D-019/D-037 posture on a real device.

## Full fresh check suite (all tasks `--rerun-tasks`, 2026-10-17)

| Check | Command | Result |
|---|---|---|
| ktlint | `./gradlew :composeApp:ktlintCheck` | BUILD SUCCESSFUL |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest` | **622 tests, 0 failures, 0 errors** (brick 10: 613 → +9: 4 places-binding + 5 firebase-binding) |
| Desktop tests | `./gradlew :composeApp:desktopTest` | **506 tests, 0 failures** (unchanged) |
| Android main compile | `./gradlew :composeApp:compileAndroidMain` | BUILD SUCCESSFUL |
| Android debug build | `./gradlew :androidApp:assembleDebug` | BUILD SUCCESSFUL |
| iOS arm64 klib | `./gradlew :composeApp:compileKotlinIosArm64` | BUILD SUCCESSFUL |
| iOS simulator klib | `./gradlew :composeApp:compileKotlinIosSimulatorArm64` | BUILD SUCCESSFUL |
| Firestore rules regression | `npm test` | **22/22 PASS** (brick 11 touched no rules; demo project `demo-rider-rules-test` only) |

**Files changed by brick 11** (all compiled to the fixed defects; no feature-scoped changes):
- `composeApp/src/androidMain/kotlin/com/riderapp/app/di/InitKoin.android.kt` — keyless-safe Places + Firebase bindings, `firebaseConfigured` / `firebaseDependent`, payload-free `PLACES_*` and `FIREBASE_*_UNAVAILABLE_REASON` constants.
- `composeApp/src/commonMain/kotlin/com/riderapp/app/feature/map/ui/MapSection.kt` — setup-notice layering fix (vertically centered; documented comment) + stale-`Ready`-branch cleanup removed.
- `composeApp/src/androidHostTest/kotlin/com/riderapp/app/feature/destination/platform/AndroidDestinationSearchBindingTest.kt` — new (4 tests).
- `composeApp/src/androidHostTest/kotlin/com/riderapp/app/di/AndroidFirebaseBindingTest.kt` — new (5 tests).

## Honest gaps (documented, not silently deferred)

- **Live flows remain BLOCKED without owner config** (unchanged from earlier bricks, now device-proved as honest rather than assumed): Places search results, route preview lines, navigation/recording, live sign-in/groups/rides/live-map beyond the first honest screen — all need `secrets.properties` keys and `androidApp/google-services.json` (owner setup steps live in `docs/blueprint/03-firebase.md`, `secrets.properties.example`, and the per-brick manual-device-acceptance sections in `docs/PROJECT_STATUS.md`).
- **The layering fix (defect 2) is device-verified but has no automated pin.** There is no Compose UI screen-test harness in this repo yet (all Screen behavior is pinned through ViewModel/state-machine tests); adding one is a new testing convention that needs its own brick/decision. The device-verified behavior is an acceptance artifact, not a regression test.
- About screen copy still says "No accounts, maps, or ride features are connected yet." — stale wording written in brick 0 (map, groups, rides, trips UI now exist in the app). Flagged for the owner; not edited in a verification brick without approval since it is user-visible product copy.
- Trip detail `NotFound` could not be reached on device (empty trip store; the brick never fabricates a trip to hit it) — it remains pinned by unit tests + brick 10 device steps 93.
- Share-sheet manual steps (brick 10; needs a recorded trip) remain owner-run; Android automation can drive the app but the share-sheet receiver side is intentionally outside this brick.
- APK meta-data confirms `com.google.android.geo.API_KEY` value is the placeholder (empty) in this baseline, so `AndroidMapPlatformSupport` correctly reports SetupRequired — the fail-closed key path is verified; the usable-key path still needs a real owner key.

## Acceptance matrix ( Brick 11 evidence; PASS = seen on this emulator)

| Area | Result | Evidence |
|---|---|---|
| Install/launch, keyless | PASS — Home renders, no crash | Defect 1 + regression; `logcat` 0 FATAL |
| Map honest setup notice reachable | PASS — centered, visible, correct strings | Defect 2 fix; uiautomator text dump `y≈684–882` |
| Location permission education → prompt → grant → fix | PASS — full honest flow, no coords rendered | Device flow; `source: fused`, "Accurate about 5 m" |
| Origin assignment (current location) | PASS | Device flow |
| Destination search live results | BLOCKED — owner Places key missing | Honest unavailable reason seen (typing "test") |
| Route preview / navigation / recording live | BLOCKED — Places + Routes keys missing | Device shows honest setup/preview states |
| Groups (keyless) | PASS — signed-out states, no crash | Defect 4 + regression; device walk |
| Sign-in live | BLOCKED (honest surfaces verified: form + typed unconfigured failure) | Device walk |
| Trips empty state | PASS | Device walk; unit suite |
| Trips detail/NotFound on device | BLOCKED (no stored trip; never fabricated) | Unit tests pin NotFound |
| About screen | PASS (copy flagged stale) | Device walk |
| Dark mode | PASS (Home + Trips) | Device walk |
| Privacy (logcat) | PASS | `adb logcat -d` audit above |
| Full fresh check suite | PASS | Table above (622 + 506 + 22/22 + builds/klibs green) |

## Owner follow-ups

1. Decide the About-screen copy refresh (brick 0 wording is stale).
2. Provide `secrets.properties` (Maps/Places/Routes keys) — the full brick 8–10 device matrices in `docs/PROJECT_STATUS.md` step sections 72–105 can then run.
3. Provide `androidApp/google-services.json` (or confirm the `see-me-c2979` audit outcome) — then the brick 5–7 ride/live-device steps (46–71) run.
4. Decide whether to introduce a Compose UI screen-test convention in a later brick to pin layering/notice behaviors like defect 2.
