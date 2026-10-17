# Brick 12 verification — Compose UI test foundation & keyless UX polish

Date: 2026-10-17 · Machine: macOS host, JDK 17, Gradle 9.8.1 · Device: headless emulator `emulator-5574` (Android 17, app id `com.riderapp.dev`) · Baseline: **keyless** (no `androidApp/secrets.properties`, no `androidApp/google-services.json`) — production Firebase/keys never touched.

## 1. What was built (log D-047)

**Smallest sustainable Compose UI test convention** for the app module + the brick-12 scenarios automated + the stale About copy fixed.

| Piece | Decision | Why |
|---|---|---|
| Location | `androidApp/src/androidTest/kotlin/com/riderapp/app/ui/` (classic `androidTest`) | Under AGP 9 `androidInstrumentedTest` is `NO-SOURCE`; the classic directory compiles (`built_in_kotlinc/debugAndroidTest` artifacts) |
| Rule | `createAndroidComposeRule<MainActivity>()` + `AndroidJUnitRunner` | Tests drive the **real** production activity/shell — no synthetic activity, no `ui-test-manifest`, so the harness can never hide an app defect |
| Determinism | Keyless baseline; `filesDir/trips.json` cleared before Trips checks | Every honest unavailable state is guaranteed offline; no production account/key/cost |
| Versions | `ui-test-junit4` 1.12.1 (CMP 1.12.1 line), `androidx.test:runner` 1.7.0, `androidx.test.ext:junit` 1.3.0, **`espresso-core` 3.7.0 override** | `ui-test-junit4`'s transitive espresso 3.5.0 cannot run on current emulators (see defect context below); test-only override |
| Sync | `waitUntil` on semantic conditions, 10 s budget; never `Thread.sleep` | "Searching…" indicators may animate indefinitely; sleeps flake |
| Geometry | `boundsInRoot` overlap assertions between the notice text node and the two opaque planner cards | Pins the brick-11 occlusion contract (defect 2) structurally instead of by pixel guesswork |
| Back | Real `onBackPressedDispatcher` via `activityRule.scenario` | Exercises the app's actual system-Back path |

## 2. Scenario → test mapping (10/10 green)

| # | Scenario (brick-11 device finding) | Test | Class |
|---|---|---|---|
| 1 | Keyless boot shows the honest Home state | `keylessBaselineBootsIntoHonestHome` (title, notice title/body mentions `secrets.properties`) | MapSetupNoticeTest |
| 2 | Brick-11 defect 2 contract: notice never covered by planner cards | `setupNoticeTextStaysOutsideThePlannersOpaqueCards` (geometry overlap) | MapSetupNoticeTest |
| 3 | Search pre-config honest reason, field stays usable | `typedSearchReportsTheHonestSetupReasonAndStaysUsable` ("Destination search isn't set up in this build." + input keeps "test") | KeylessSearchTest |
| 4 | Closing the search returns the notice, no trip created | `closingTheSearchReturnsTheNoticeAndCreatesNoTrip` (IME dismissed → geometry re-check → `filesDir/trips.json` cleared → "No trips yet") | KeylessSearchTest |
| 5 | About reports fresh development status; brick-11 stale wording gone | `aboutReportsTheDevelopmentStatusInsteadOfStaleWording` ("in early development", "owner configuration" present; "are connected yet" `assertDoesNotExist`) | KeylessScreensTest |
| 6 | Trips real empty state (device-local only, nothing uploaded) | `tripsShowTheRealEmptyStateWithoutAnyRecordedTrip` ("No trips yet" + "never uploaded") | KeylessScreensTest |
| 7 | Sign-in unconfigured shows the honest typed failure | `signInWithoutConfigurationReportsAnHonestTypedFailure` (banner `assertTextEquals("Authentication is not configured. Contact support.")`, form intact) | KeylessScreensTest |
| 8 | Light/dark flip: notice stays readable + unobscured | `darkThemeKeepsTheSetupNoticeReadableAndUnobscured` (`uimode night yes` via UiAutomation, geometry re-asserted, reset in `@After`) | MapNoticeThemeTest |
| 9 | Back returns to Home | `systemBackReturnsFromTripsToHome` (real dispatcher; Home tags displayed again) | KeylessScreensTest |
| 10 | Groups signed-out honesty without Firebase | `navigatingToGroupsStaysHonestWithoutFirebaseConfiguration` ("Sign in to see your groups") | MapSetupNoticeTest |

Scenario 10 of the brick-12 brief (active ride must survive Back/off-route) remains a **configured-build manual step** (there is no active ride in the keyless baseline; documented gap, not automated).

## 3. Harness defects found during authoring (all fixed, kept as convention learnings)

1. **Instrumentation crash on every test** — `NoSuchMethodException: android.hardware.input.InputManager.getInstance []` from Espresso idle sync. Root cause: `ui-test-junit4 1.12.1` pins **espresso-core 3.5.0** transitively; its injection strategy reflectively calls the removed hidden API. Fixed by explicit `androidTestImplementation(libs.androidx.test.espresso.core)` (3.7.0) — overridden only for instrumentation, production deps untouched.
2. **Below-the-fold clicks silently no-oped**: Home's bottom buttons (Trips, About) live in a scrollable Column under the map; `performClick` on an off-screen node did not navigate (tests timed out at the next wait). Fixed with `onNode(hasScrollAction()).performScrollToNode(hasTestTag(...))` before clicking.
3. **`assertTextContains` default is exact item equality** (`substring = false` in the androidx API) — prefix assertions must pass `substring = true`.
4. **Transient IME layout is not an app defect**: after closing the search the card had shrunk, but with the keyboard still open the window compresses and cards can overlap the notice (verified on device via bounds). The occlusion contract describes the **idle window**; the test now dismisses the IME (as the user does) before asserting. App behavior deliberately unchanged.
5. `assertDoesNotExist`/`fetchSemanticsNode`/`waitUntil`/`onAllNodes…` are rule/node members — an `import androidx.compose.ui.test.…` for them does not even compile.

## 4. Files changed (brick 12 only; all earlier uncommitted brick work untouched)

Production (4 files, minimal):
- `composeApp/src/commonMain/kotlin/com/riderapp/app/feature/shell/ShellInfoScreen.kt` — About copy replaced.
- `composeApp/src/commonMain/kotlin/com/riderapp/app/feature/destination/ui/DestinationPlannerOverlay.kt` — `PlannerCard` optional `tag` param; `SEARCH_CARD`/`ORIGIN_CARD` tags; doc wording fix.
- `androidApp/build.gradle.kts` — `testInstrumentationRunner`; `androidTestImplementation` deps (runner, ext-junit, ui-test-junit4, espresso-core override).
- `gradle/libs.versions.toml` — `androidxComposeUi`, `androidxTestRunner`, `androidxTestExtJunit`, `androidxTestEspressoCore` versions + 4 test library aliases (with brick-12 rationale comments).

New test code (`androidApp/src/androidTest/kotlin/com/riderapp/app/ui/`):
- `KeylessUiTestDefaults.kt` — constants (notice title, body suffix, test credentials).
- `NoticeOcclusionContract.kt` — `Rect.overlaps` helper shared by the geometry assertions.
- `MapSetupNoticeTest.kt` (3 tests), `KeylessSearchTest.kt` (2), `KeylessScreensTest.kt` (4), `MapNoticeThemeTest.kt` (1).

Docs: `docs/PROJECT_STATUS.md` (Brick 12 section), `docs/DECISION_LOG.md` (D-047), this report.

## 5. Commands & evidence

| Command | Result |
|---|---|
| `./gradlew :androidApp:assembleDebugAndroidTest` | BUILD SUCCESSFUL (test APK compiles) |
| `./gradlew :androidApp:connectedDebugAndroidTest` | **BUILD SUCCESSFUL, 10/10** (`TEST-Medium_Phone(AVD) - 17.xml`: `tests: 10 failures: 0 errors: 0`) — full run ~30 s |
| `./gradlew :composeApp:ktlintFormat :composeApp:ktlintCheck` | BUILD SUCCESSFUL (one spacing-rule violation fixed in new code) |
| `./gradlew --rerun-tasks :composeApp:ktlintCheck :composeApp:testAndroidHostTest :composeApp:desktopTest :composeApp:compileAndroidMain :androidApp:assembleDebug :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64` | BUILD SUCCESSFUL — Android host **622/622**, desktop **506/506** (unchanged vs brick 11 — zero regression), both iOS klibs compiled |
| `npm test` (Firestore rules, no rules changed) | **22/22 pass** |

## 6. Observations & remaining gaps

- **Occlusion contract wording** — the notice/cards coexistence is now pinned both at idle and after the light/dark flip; IME-open compression is documented as transient, not a violation.
- **Keyless-only harness today** — the 10 tests run on the unconfigured build by design; configured-build scenarios (real map, real search results, real sign-in, live ride) still await owner `secrets.properties` + `google-services.json` and stay covered by the per-brick manual matrices.
- **Live ride Back survival (brief scenario 10)** not automatable keyless — documented as configured-build manual step.
- **Device pick dependence** — tags/assertions are screen-relative and validated on one reference emulator (Medium Phone, Android 17, 1080×2400); CI device-farm coverage is a future owner decision.
- Static-analysis/deep accessibility audits (TalkBack ordering, font-scale sweeps) remain a separate owner request; the theme flip test already re-asserts the geometry under `-night`.

## 7. Verification chain summary

`ktlint green` → `assembleDebugAndroidTest green` → `connectedDebugAndroidTest 10/10 green` (3 rerun loops: crash-fixed, 9/10, 10/10) → fresh full native suite `622/622 + 506/506 + iOS klibs + assemble` → Firestore regression `22/22`. No commits made (owner review pending).
