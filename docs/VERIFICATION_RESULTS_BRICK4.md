# Brick 4 Android Verification Results

**Date:** 2026-10-13 (supersedes the earlier 2026-10-13 report, whose root cause was wrong)
**Machine:** macOS, Gradle 9.8.1, launcher JVM 26.0.1, Android SDK platforms `android-36` / `android-37.0`

## Summary

| Check | Command | Result |
|-------|---------|--------|
| Android debug assembly | `./gradlew :androidApp:assembleDebug` | ✅ `BUILD SUCCESSFUL` → `androidApp-debug.apk` (20,780,920 bytes) |
| Android KMP compile | `./gradlew :composeApp:compileAndroidMain` | ✅ `BUILD SUCCESSFUL` |
| Android host tests | `./gradlew :composeApp:testAndroidHostTest` | ✅ `BUILD SUCCESSFUL` — **143 tests, 0 failures, 0 errors, 0 skipped** (19 classes) |
| Desktop compile + tests | `./gradlew :composeApp:compileKotlinDesktop :composeApp:desktopTest` | ✅ `BUILD SUCCESSFUL` — **132 tests, 0 failures** (18 classes) |
| iOS klib compile | `./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64` | ✅ `BUILD SUCCESSFUL` |
| Formatting | `./gradlew ktlintCheck` | ✅ `BUILD SUCCESSFUL` (all source sets, ktlint 1.8.0 / `ktlint_official`) |
| iOS app link | — | ⚠️ Blocked: only Apple **CommandLineTools** installed, no Xcode (`xcodebuild` unavailable) |
| Live Firebase Auth/Firestore | — | ⚠️ Not run: no `google-services.json` (correctly absent, tracked example only) |

---

## 1. Proven root cause

**The previous report's hypothesis — "Compose Multiplatform Material3 shadows AndroidX Material3 and only accepts `TextFieldValue`" — is false.**

The failure was a **wrong named argument in application source code**.

### Source evidence

`androidx.compose.material3.OutlinedTextField` has no parameter named `isEnabled`; the parameter is `enabled`. The identifier was used **7 times across 3 files**:

| File | Lines |
|------|-------|
| `RegisterScreen.android.kt` | 124, 136, 148, 161 |
| `SignInScreen.android.kt` | 127, 140 |
| `ResetPasswordScreen.android.kt` | 105 |

Compiler (from `:composeApp:compileAndroidMain`):

```
e: .../SignInScreen.android.kt:127:21 No parameter with name 'isEnabled' found.
e: .../SignInScreen.android.kt:118:17 None of the following candidates is applicable:
     fun OutlinedTextField(state: TextFieldState, ... enabled: Boolean = ...)
     fun OutlinedTextField(value: String, onValueChange: (String) -> Unit, ... enabled: Boolean = ...)
     fun OutlinedTextField(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, ... enabled: Boolean = ...)
       Argument type mismatch: actual type is 'String', but 'TextFieldValue' was expected.
```

The `TextFieldValue` message is **overload-resolution fallout**, not the cause: once the named argument `isEnabled` matches no candidate, Kotlin reports `NONE_APPLICABLE` and prints each rejected candidate's most-specific mismatch. The secondary errors (`Unresolved reference 'it'`, `@Composable invocations can only happen from the context of a @Composable function`) are the same cascade — the lambdas could not be typed because no overload was selected.

The `String` overload **exists** and was the intended one.

### Dependency evidence

`./gradlew :composeApp:dependencies --configuration androidCompileClasspath`:

```
+--- org.jetbrains.compose.material3:material3:1.12.0-alpha03
|    \--- org.jetbrains.compose.material3:material3-android:1.12.0-alpha03
|         +--- androidx.compose.material3:material3:1.5.0-alpha22
|              \--- androidx.compose.material3:material3-android:1.5.0-alpha22
```

There is exactly **one** provider of `androidx.compose.material3.*` classes:

- `org.jetbrains.compose.material3:material3-android:1.12.0-alpha03` → `classes.jar` contains **only** `META-INF/` and `META-INF/material3.kotlin_module` (24 bytes of content). **Zero class files.** It is a metadata-only Android variant that delegates to AndroidX.
- `androidx.compose.material3:material3-android:1.5.0-alpha22` → `material3.aar` carries `androidx/compose/material3/OutlinedTextFieldKt.class` (73,617 bytes) and all real implementations.

`javap androidx.compose.material3.OutlinedTextFieldKt` confirms three overloads — `TextFieldState`, `String`, `TextFieldValue` — all with an `enabled` parameter, and **`grep -c isEnabled` returns 0**.

**Conclusion:** no duplicate classes, no version conflict, no shadowing, no Compose/compiler incompatibility. The resolved API is a single, internally consistent AndroidX Material3 1.5.0-alpha22 surface. The defect was purely in the calling source.

### Second, independent defect (found once the first was fixed)

`commonTest` referenced platform-source-set classes:

```
e: .../commonTest/.../AppModulesTest.kt:43:22 Unresolved reference 'UnavailableAuthRepository'.
e: .../commonTest/.../AppModulesTest.kt:47:22 Unresolved reference 'UnavailableUserProfileRepository'.
```

`UnavailableAuthRepository` / `UnavailableUserProfileRepository` existed only in `desktopMain` and `iosMain` (as two near-identical 71-line duplicates). `commonTest` compiles for **every** target, so this only surfaced once Android host tests could run. The sibling contracts already follow the correct pattern — `UnavailableLocationProvider`, `UnavailableSettingsOpener` and `UnavailableMapPlatformSupport` all live in `commonMain`.

### Third defect (found once iOS klib compilation was attempted)

`AuthScreens.ios.kt` still had `= Modifier` / `= koinViewModel()` defaults on `actual` functions (illegal: defaults belong on `expect` only) and was missing `import androidx.compose.foundation.layout.fillMaxWidth`. The desktop and Android actuals had been fixed; iOS had not.

---

## 2. Chosen fix and why it is the smallest sustainable option

Investigation order followed: **(1) correct imports/API usage → (2) align dependencies → (3) source-set/UI adjustment → (4) module separation.**

1. **`isEnabled` → `enabled`** (7 call sites). Pure call-site correction against the resolved AndroidX API. No dependency or module change.
2. **Removed the duplicate `isPasswordVisible` declaration** in `SignInScreen.android.kt` (lines 57 and 62 both declared it).
3. **Restored the functionality the previous session had stripped as a workaround for the misdiagnosis:**
   - `PasswordVisualTransformation()` on all password fields (was permanently `VisualTransformation.None` = no masking).
   - Password visibility toggle (`IconButton`, reusing the orphaned `AuthTestTags.PASSWORD_VISIBILITY_TOGGLE`). The glyph is a text fallback consistent with the brick's documented "Material Design icons via text fallbacks (no icon dependency)" and the `📧` precedent in `EmailVerificationScreen`; `contentDescription` carries accessibility so TalkBack announces "Show password"/"Hide password", not the glyph. The 48dp `IconButton` satisfies touch-target requirements.
   - `KeyboardOptions` (email/password/number keyboards + `ImeAction`) and `KeyboardActions` with `FocusRequester`-driven field progression, and IME-action submission guarded by `canSubmit`.
   - `Modifier.size(20.dp)` on the in-button `CircularProgressIndicator` (the 40dp default overflowed the 40dp button).
4. **Moved `UnavailableAuthRepository` / `UnavailableUserProfileRepository` from duplicated `desktopMain`+`iosMain` files into `commonMain`** — matching the existing `Unavailable*` pattern for location and map. This removes ~71 lines of duplication, makes `commonTest` platform-independent, and requires **no** change to `InitKoin.desktop.kt` / `InitKoin.ios.kt` (same package, explicit reason strings already passed at the call sites). No new module, no architecture change.
5. **Fixed the iOS actual signatures/imports** (same brick, trivial, previously undetected).

**Rejected options:**
- *Move all auth screens to `commonMain`* — unnecessary; the screens compile as `expect`/`actual` and the defect was a call-site typo. Would also discard the deliberate "Firebase on Android, honest unavailable elsewhere" boundary.
- *Separate Android-only module for auth UI* — no demonstrated architectural reason; explicitly excluded by the task.
- *Upgrade Kotlin/AGP/Compose toolchain* — no demonstrated need; resolved dependencies are already consistent.
- *Add `androidx.compose.*` artifacts to `androidMain`* (previous attempt) — irrelevant to the defect and would have introduced a second version axis; those now-unused catalog entries were removed.

---

## 3. Firebase dependency management (§4)

Per <https://firebase.google.com/docs/android/setup>, the **BoM is the single source of truth**; per-library versions were removed.

`composeApp/build.gradle.kts`:
```kotlin
implementation(libs.firebase.auth)
implementation(libs.firebase.firestore)
...
dependencies {
    "androidMainImplementation"(platform(libs.firebase.bom))
}
```

`gradle/libs.versions.toml`: `firebase-auth` / `firebase-firestore` now carry **no** `version.ref`; only `firebaseBom = "34.18.0"` remains. `firebaseAuth`/`firebaseFirestore` version keys deleted.

> `platform(...)` is **not** reachable inside `kotlin { sourceSets { ... .dependencies { } } }` — the Kotlin source-set dependency DSL (`KotlinDependencyHandler`) has no `platform` member (verified: `Unresolved reference 'platform'`). It is therefore declared in a top-level `dependencies { }` block against the `androidMainImplementation` configuration. This is the only place the BoM can be applied.

**This change also corrected a factual error in the previous report.** Its comment claimed "firebase-auth 23.1.0, firebase-firestore 25.1.0 are managed by this BOM". Resolving against the BoM shows the real managed versions:

```
+--- com.google.firebase:firebase-auth   -> 24.2.0
+--- com.google.firebase:firebase-firestore -> 26.6.0
+--- com.google.firebase:firebase-bom:34.18.0
```

The hardcoded pins were **stale and older than the BoM**, so removing them moved auth 23.1.0 → 24.2.0 and Firestore 25.1.0 → 26.6.0. `FirebaseAuthRepository.kt` and `FirebaseUserProfileRepository.kt` compile unchanged against both.

Also removed: the unused `androidx-compose-bom` / `androidx-compose-material3` / `-ui` / `-foundation` / `-runtime` catalog entries left behind by the earlier failed workaround (referenced by no build script).

### Google-services plugin wiring (latent Scenario B bug, fixed)

`androidApp/build.gradle.kts` calls `apply(plugin = "com.google.gms.google-services")` when `androidApp/google-services.json` exists, and the catalog declared the plugin — but **no `plugins { }` block put it on the build classpath**. The branch never executed (no config file present), so the defect was masked. With a real config the build would have failed with *plugin id not found*. Added `alias(libs.plugins.google.services) apply false` to the root `build.gradle.kts`.

---

## 4. Scenario status

### Scenario A — no Firebase configuration (current state)
- ✅ `:androidApp:assembleDebug` succeeds; conditional google-services apply is skipped.
- ✅ No fabricated credentials anywhere; only the tracked `androidApp/google-services.json.example` exists.
- ✅ Android composition root binds the real Firebase repositories; shared DI tests bind `Unavailable*` fakes — no fake sign-in path exists in production code.

### Scenario B — valid Firebase configuration
- ✅ Compile-time path verified: Firebase dependencies resolve, repositories compile, plugin now resolvable.
- ⚠️ **Not runtime-verified** — requires an owner-provided `google-services.json` for package `com.riderapp.dev`. Not fabricated here.

### Live Firebase Auth / Firestore
- ❌ Not tested. Needs Scenario B plus a device/emulator.
- ✅ `firestore.rules` present (default deny; own-document profile read/create/update, delete denied). Not deployed.

---

## 5. Authentication quality check (§6)

| Requirement | Status |
|---|---|
| Sign-in / registration form behaviour | ✅ unchanged; ViewModel contract intact |
| Email & password validation | ✅ unchanged (`AuthUseCases` validation; `commonTest` covers it) |
| Password masking | ✅ **restored** (`PasswordVisualTransformation`) |
| Keyboard behaviour | ✅ **restored** (email/password `KeyboardType`, `ImeAction`, focus progression, IME submission guarded by `canSubmit`) |
| Loading / submission states | ✅ `isLoading` disables fields + links, spinner in button; duplicate submits blocked in the ViewModel |
| User-friendly errors | ✅ `formError` rendered in every form |
| Accessible touch targets & labels | ✅ 48dp toggle with `contentDescription`; toggle glyph cleared from the a11y tree |
| Navigation after authentication | ✅ `LaunchedEffect(authState)` → `onSignedIn()` only on `AuthState.SignedIn` |
| No fake sign-in / insecure fallback | ✅ verified: no `Result.success` shortcut in `FirebaseAuthRepository`; desktop/iOS return `AuthError.ConfigurationError` |

---

## 6. Verification commands (exact)

```bash
./gradlew :androidApp:assembleDebug
./gradlew :composeApp:compileAndroidMain
./gradlew :composeApp:testAndroidHostTest
./gradlew :composeApp:compileKotlinDesktop :composeApp:desktopTest
./gradlew :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64
./gradlew ktlintCheck
```

All six → `BUILD SUCCESSFUL`.

---

## 7. Remaining limitations

1. **No Xcode** — only Apple CommandLineTools. Kotlin/Native klib compilation passes; the iOS app cannot be linked or run. iOS remains unverified on device.
2. **Scenario B / live Firebase unverified** — requires owner-provided `google-services.json`. No credentials fabricated.
3. **No device/emulator run** — Android APK assembled but not executed.
4. **Password visibility glyph** is an emoji text fallback, not a vector icon. `material-icons-extended` is deliberately disabled (dependency-resolution issue, brick 4 convention); a proper `AppIcons.Visibility`/`VisibilityOff` vector is a reasonable follow-up in `core/designsystem`.
5. **`ResetPasswordScreen.onResetSent` is never invoked** — pre-existing gap; the screen has no "reset sent" confirmation state, so navigating on success would require a deliberate UX decision. Not introduced by this change and not fixed here.
6. **`androidHostTest` covers 2 Android-specific test classes** (`AndroidLocationMappersTest`, `AndroidMapMappersTest`); there is still no Android instrumentation test for the auth screens.

## 8. Files changed

| File | Change |
|---|---|
| `composeApp/src/androidMain/.../ui/SignInScreen.android.kt` | `isEnabled`→`enabled`; removed duplicate `isPasswordVisible`; restored masking + toggle, keyboard options/actions, 20dp progress; shared `PasswordVisibilityToggle` + `AuthTestTags` |
| `composeApp/src/androidMain/.../ui/RegisterScreen.android.kt` | `isEnabled`→`enabled` (×4); restored masking + toggles, focus chain, keyboard actions, 20dp progress |
| `composeApp/src/androidMain/.../ui/ResetPasswordScreen.android.kt` | `isEnabled`→`enabled`; restored keyboard options/actions, 20dp progress |
| `composeApp/src/commonMain/.../data/UnavailableAuthRepository.kt` | **new** — both unavailable repos, moved from duplicated desktop/iOS files |
| `composeApp/src/desktopMain/.../data/UnavailableAuthRepository.desktop.kt` | **deleted** (duplicate) |
| `composeApp/src/iosMain/.../data/UnavailableAuthRepository.ios.kt` | **deleted** (duplicate) |
| `composeApp/src/iosMain/.../ui/AuthScreens.ios.kt` | removed illegal `actual` defaults; added `fillMaxWidth` import |
| `composeApp/build.gradle.kts` | Firebase BoM via `androidMainImplementation`; removed obsolete comment |
| `gradle/libs.versions.toml` | dropped `firebaseAuth`/`firebaseFirestore` versions; dropped unused `androidx-compose-*` entries |
| `build.gradle.kts` | added `alias(libs.plugins.google.services) apply false` |

## 9. Suggested commit message

```
fix(auth): correct OutlinedTextField call sites so Android builds

The Android build failed with
"Argument type mismatch: actual type is 'String', but 'TextFieldValue' was
expected" at RegisterScreen.android.kt. Root cause was not a Compose
Multiplatform/AndroidX API conflict: the call sites passed a non-existent
named argument `isEnabled` (the parameter is `enabled`), so overload
resolution failed with NONE_APPLICABLE and Kotlin reported the TextFieldValue
candidate as collateral.

Dependency evidence: org.jetbrains.compose.material3:material3-android ships
an empty classes.jar (metadata only) and delegates to
androidx.compose.material3:material3:1.5.0-alpha22, whose OutlinedTextField
offers String/TextFieldValue/TextFieldState overloads - all with `enabled`.

- isEnabled -> enabled (7 call sites, 3 screens); drop duplicate
  isPasswordVisible declaration
- restore functionality stripped for the earlier misdiagnosis: password
  masking, visibility toggle with contentDescription, keyboard options and
  IME actions with focus progression, 20dp in-button progress indicator
- move UnavailableAuthRepository/UnavailableUserProfileRepository to
  commonMain (was duplicated in desktopMain and iosMain) so commonTest
  compiles on every target, matching the existing location/map pattern
- fix iOS actual auth screens (illegal default args, missing import)
- apply Firebase BoM as a platform dependency instead of pinning
  firebase-auth/firebase-firestore (BoM 34.18.0 manages 24.2.0/26.6.0);
  drop unused androidx-compose-* catalog entries
- put the google-services plugin on the build classpath so Scenario B can
  apply it conditionally

Verified: :androidApp:assembleDebug, compileAndroidMain,
testAndroidHostTest (143 tests), desktopTest (132 tests),
compileKotlinIosArm64/SimulatorArm64, ktlintCheck - all BUILD SUCCESSFUL.
Not run: iOS app link (no Xcode), live Firebase (no google-services.json).
```
