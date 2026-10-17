# Verification Results — Brick 10: Trip Management & Sharing

Date: 2026-10-17
Environment: macOS (darwin), Gradle 9.8.1, JDK 26 (launcher) / JDK 17 (compile), Android SDK 37, AGP 9.4.1, CMP 1.12.1, Kotlin 2.4.21.

## Scope

Brick 10 extends the brick-9 trip slice with owner-approved trip management and privacy-defaulted local sharing (log D-045):

- **Rename/archive (trips domain + data):** `RecordedTrip.displayName` (≤50, `TripNameRules`) and `archived: Boolean`, additive with the codec schema **staying at `v=1`** (tolerant in both directions; no migration). `TripStore.update(trip): Result<Boolean>` — replace-by-id that preserves list order/position, never resurrects or expands the list, `false` for unknown ids. `TripUseCases.renameTrip`/`setTripArchived` propagate storage failures typed (never folded into a fake false). `JsonTripStore.update` persists through the same mutex + durability read-back model.
- **History/detail UI:** archived trips hidden by default with an explicit rider-controlled filter; per-row Rename/Archive/Delete; auto-clearing notices ("Trip renamed.", "Trip archived.", "Trip unarchived.", "Trip deleted.", typed failure messages, "That trip isn't on this device anymore."); detail rename/archive/delete wired (the brick-9 detail delete stub is now real: success → close, typed failure → stay with a notice).
- **Replay:** `TripReplaySelector.decide` applies the brick-8 `MapCameraFit.positionFor` exactly once per screen entry through `MapViewModel`'s existing camera buffering (`animated = false`) — no second camera authority; the recorded path draws as the single `Selected` polyline with "Recorded start"/"Recorded end" markers; an empty path honestly draws nothing and moves no camera.
- **Export (feature/trips/export, new):** `TripExporter.summary()` — the privacy default, a metadata-only plain-text body that never contains coordinates (planned values only when genuinely known; privacy note embedded in the body); `TripExporter.gpxTrack()` — GPX 1.1 opt-in with the real recorded path, `<time>` fix timestamps, accuracy as `<extensions><accuracyMeters xmlns="urn:riderapp:trips:1">`, xsd-safe `fixedDecimal` 7-digit rendering (no scientific notation), escaped titles, and an honest empty track when the path is empty.
- **Share handoff:** common contract `TripShareHandoff` → `TripShareOutcome.Opened`/`Unavailable(reason)`. Android `AndroidTripShareHandoff` (thin glue over a pure, host-testable `AndroidTripShareSpec`): summary via `EXTRA_TEXT`; GPX written to `cacheDir/exports/` and shared through a FileProvider URI (`com.riderapp.app.shared.trips.fileprovider`, `exported=false`, `grantUriPermissions=true`, `<cache-path name="trip_exports" path="exports/">`), one-shot read grant + `ACTION_SEND` chooser; honest `Opened` only when a chooser launched; static payload-free unavailability message; `CancellationException` rethrown. Desktop/iOS bind `UnavailableTripShareHandoff` with per-platform reason constants.
- **Wiring:** `TripShareHandoff` singleton bound in all three Koin containers; `TripHistoryViewModel` gains an archive filter + rename/archive/delete cores; `TripDetailViewModel` gains rename/archive/share/delete cores (suspend-core test seams as before).
- **No backend, no Firestore change:** no new schemas, no rules edits, no upload, no hosted links — local export through the OS share sheet only (owner decision).

## Honest gaps (documented, not deferred-to-nowhere)

- **The share-sheet launch itself cannot run in a Gradle test JVM** — the handoff's pure decision logic is unit-tested (`AndroidTripShareSpecTest` + `TripExporterTest`), the android.* glue (Intent/file/URI/chooser) is device-step covered (owner steps 101–103 in `docs/PROJECT_STATUS.md`).
- **Desktop/iOS sharing is unavailable by design** (`UnavailableTripShareHandoff`); desktop/iOS trip *storage* remains unavailable per brick 9.
- Replay is a one-time camera fit; there is no scrubbing/animation of the path (recorded data is static; nothing is interpolated).
- Export filenames carry the trip id token (sanitized); no user-provided file naming in this brick.
- The GPX is untrusted input to other apps: validity verified by construction + tests, not by round-tripping through a third-party tool.

## Verification evidence

All commands run from the repo root (Android SDK resolved via `local.properties` → `/Users/dixit/Library/Android/sdk`; git-ignored).

| Check | Command | Result |
|---|---|---|
| ktlintFormat | `./gradlew ktlintFormat` | BUILD SUCCESSFUL |
| ktlintCheck | `./gradlew ktlintCheck` | BUILD SUCCESSFUL |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest` | **613 tests, 0 failures** (brick 9 baseline 556 → +57) |
| Desktop tests | `./gradlew :composeApp:desktopTest` | **506 tests, 0 failures** (brick 9 baseline 452 → +54) |
| Android debug build | `./gradlew :androidApp:assembleDebug` | BUILD SUCCESSFUL |
| Android main compile | `./gradlew :composeApp:compileAndroidMain` | BUILD SUCCESSFUL |
| iOS arm64 compile | `./gradlew :composeApp:compileKotlinIosArm64` | BUILD SUCCESSFUL |
| iOS simulator compile | `./gradlew :composeApp:compileKotlinIosSimulatorArm64` | BUILD SUCCESSFUL |
| Firestore rules regression | `npm test` | **22/22 PASS** (demo project `demo-rider-rules-test` only; brick 10 touched no rules) |

New/updated Brick 10 test suites (all green on every applicable target):

- `TripExporterTest` (13) — summary never contains coordinates; metadata-only honest body (mode/outcome/metrics/planned/UTC/no-location line/privacy footer); planned line omitted when truly absent; interrupted outcome never reads as completed; display-name title fallback; GPX track content (`<gpx version="1.1">`, trkpt count, timestamps, accuracy extension, closing `</gpx>`), XML escaping (`&apos;` included), honest empty track, `fixedDecimal` cases (0.0 / 12.9738 / -77.5962 / 0.99999996→1.0 / 12.9738001 / 13.0), `fileToken` sanitization, `toString` redaction (`lat=`/`<trkpt` absent, length reported).
- `TripUseCasesTest` (11) — rename persists only `displayName` (payload untouched); blank/oversized names → typed `InvalidTrip` with no write; unknown id → success(false); storage failure → typed `StorageFailure` propagation (both rename and archive); archive/unarchive persist only the flag; idempotent re-set without a rewrite; unknown id false.
- `TripViewModelsTest` (+16) — archived hidden by default / filter toggle pure display / filter restored; rename notice carried through the reload; not-found notices (rename + archive of a missing id); rename-failure notice; archive/unarchive with notices and counts; delete with confirmation notice; detail rename/archive reload with notice; detail delete true-on-success / false-on-storage-failure with a notice; share → exactly one handoff request, summary privacy default (`text/plain`, `containsPath=false`), revocability wording present; GPX opt-in carries the path only when chosen; unavailable reason surfaced; handoff exception → static generic message (never the exception text); share with nothing loaded is a no-op (no fabricated success).
- `TripReplaySelectorTest` (5, new) — no fit before a measured viewport; apply-once after the first fit; empty path never moves the camera; single point → centre at `SINGLE_POINT_ZOOM`; multi-point fit lands inside the recorded extremes with zoom within the `MapCameraFit` bounds.
- `TripNameRulesTest` (new, in `feature/trips/domain`) — blank/whitespace rejected, trim accepted, ≤50 accepted, >50 rejected.
- `TripJsonCodecTest` (+4) — legacy payload without the new keys decodes to defaults; `displayName`/`archived` round-trips; blank `displayName` in the file normalizes to null; codec regression intact.
- `JsonTripStoreTest` (+5) — update replaces in place (newest-first order preserved, verified against the store's real prepend order), no resurrection / no list expansion, missing id → false with the store untouched, write failure → typed `StorageFailure`, corrupt store → typed failure, never silent.
- `AndroidTripShareSpec` tests (3, android host) — summary → text/plain + text extras, GPX → gpx mime + file stream path, `toString` never carries the body.
- `AppModulesTest` (+2) — `TripShareHandoff` resolves single in the platform module; `TripDetailViewModel` constructible with the handoff bound.
- Updated fakes/constructors in `RideViewModelTest`, `NavigationViewModelTest`, `NavigationSessionTest`, `TripViewModelsTest` (`TripStore.update` override) — no existing test weakened.

## Defects found and fixed during verification

1. **Use-case dishonesty (caught by tests before commit):** `renameTrip`/`setTripArchived` initially folded a store write-failure into `false` — a storage failure would have surfaced as the NOT_FOUND notice instead of propagating typed. Fixed to propagate the failure; both regression tests pin it.
2. **Notice lost on reload:** mutation confirmations were set, then the forced post-rename reload wiped them. `forceReloadPreservingFilter(notice)` now carries the notice through the reload and never flips the rider's archive filter.
3. **Renamed trip order assumption:** the store keeps newest-first insertion order (save prepends); the first update test assumed FIFO and would have pinned in-place replacement to the wrong order. Test corrected against the store's real documented behavior.
4. **Expected-date arithmetic:** export fixture timestamps (epoch 1_760_600_000_000) are 2025-10-16, not the assumed 2025-12-16; test assertions corrected to the actual values (production always uses the trip's own recorded times).
5. **XML apostrophe escaping** is part of the exporter contract (`&apos;`); test expectation aligned.
6. **Detail-view delete was a brick-9 stub** (only navigated back). Now wired through `TripUseCases.deleteTrip` with honest close/failure semantics.

## Privacy / logging audit

- A GPX body is a raw GPS trace: `TripExportContent.toString()` reports format/file name/mime/body **length**/containsPath only; `AndroidTripShareSpec.toString()` reports mime + transport only. The body never reaches `AppLogger` — the share ViewModel logs only error class name + format name.
- Share errors surface as fixed strings ("Something went wrong. Please try again.", platform reason constants); the typed-error user messages are the same static strings as bricks 9.
- File names contain the sanitized trip-id token only; the share subject is a content-free constant.
- No new logging paths, no payload logging anywhere (D-015/D-019/D-037 discipline maintained; ktlint + suites green).

## Not run (honestly)

- **OS share sheet on a device/emulator** — Gradle JVM tests cannot launch startActivity; owner device steps 97–105 in `docs/PROJECT_STATUS.md` cover the chooser/file acceptance.
- **Live Places/Routes device path** — unchanged brick-8/9 blocker (D-043 route-key gate).
- **iOS runtime** — klib compiles; Xcode linking/running remains unavailable on this machine.
- **Scenario B / live Firebase** — unchanged, owner config.

## Manual device acceptance steps

See `docs/PROJECT_STATUS.md` "Manual device acceptance steps (Brick 10 — trip management & sharing)".

## Conclusion

Brick 10 is complete and verified on this machine: ktlint, Android host tests (613/613), desktop tests (506/506), Android debug build, Android + iOS klib compiles, and the Firestore rules regression (22/22) are all green. Trip management (rename/archive/filter), path replay, and local-only export with an enforced privacy default are in; the share-sheet device acceptance and the unchanged platform gaps are the owner's remaining steps. Nothing was committed; awaiting owner approval before the next brick.
