# ADR-011: Firebase Foundation & Authentication (Brick 4)

## Status
Accepted

## Context
The Rider App requires a robust authentication and user profile foundation for the map-first riding platform. Firebase was selected as the initial backend provider based on the owner's decision (Q-003) and the existing Firebase project `see-me-c2979` audit. The implementation must:

- Keep Firebase SDK types out of domain models and UI/ViewModels
- Support email/password authentication with clean extension points
- Provide a minimal Firestore-backed user profile foundation
- Allow future replacement with a custom REST backend
- Work across Android, iOS, and desktop targets with honest unavailable states
- Keep actual Firebase configuration out of Git

## Decision
Implement Firebase Authentication and Firestore user profiles using a clean architecture with domain contracts, platform-specific implementations, and expect/actual for UI screens.

### Architecture
```
commonMain (domain)
├── feature/auth/domain/
│   ├── AuthModels.kt          # User, AuthState, AuthError, UserProfile
│   ├── AuthRepository.kt      # AuthRepository, UserProfileRepository contracts
│   ├── AuthUseCases.kt        # Validation, AuthUseCases, ProfileUseCases
│   └── ValidationUseCases.kt  # ValidateEmail/Password/DisplayName
├── feature/auth/ui/
│   ├── AuthViewModel.kt       # ViewModel with StateFlow-based UI state
│   └── AuthScreens.kt         # expect declarations for platform screens

androidMain (data/impl)
├── feature/auth/data/
│   ├── FirebaseAuthRepository.kt      # Firebase Auth implementation
│   ├── FirebaseUserProfileRepository.kt # Firestore implementation
├── feature/auth/ui/
│   ├── SignInScreen.android.kt
│   ├── RegisterScreen.android.kt
│   ├── ResetPasswordScreen.android.kt
│   └── EmailVerificationScreen.android.kt

desktopMain/iosMain (honest unavailable)
├── feature/auth/data/
│   ├── UnavailableAuthRepository.desktop/ios.kt
│   └── UnavailableUserProfileRepository.desktop/ios.kt
├── feature/auth/ui/
│   └── AuthScreens.desktop/ios.kt     # actual implementations showing unavailable state
```

### Key Design Decisions

1. **Domain-first contracts**: `AuthRepository` and `UserProfileRepository` interfaces in commonMain with no Firebase dependencies.

2. **AuthError as Exception**: `AuthError` sealed class extends `Exception` to work with Kotlin's `Result.failure()`.

3. **Platform-specific implementations**: Firebase Auth/Firestore only in androidMain; desktop/ios get honest unavailable implementations.

4. **Expect/actual for UI screens**: Auth screens use expect/actual pattern so navigation in commonMain works across platforms.

5. **Firebase configuration via google-services.json**: Android uses the standard google-services plugin; iOS uses GoogleService-Info.plist; both are git-ignored with tracked example templates.

6. **Firestore security rules**: Default deny with narrow allow rules for user profiles (own document only, specific fields).

7. **Email/password only**: Initial provider is email/password; clean extension points for future providers.

8. **Kotlin's Result for error handling**: Repository methods return `Result<T>` with `AuthError` exceptions.

### Firebase Configuration Strategy
- `secrets.properties` (git-ignored) for Maps API key only
- `androidApp/google-services.json` (git-ignored) for Firebase Android config
- `iosApp/GoogleService-Info.plist` (git-ignored) for Firebase iOS config
- Tracked example templates document setup steps
- Build succeeds without config; app shows honest "not configured" state
- Google Services plugin applied conditionally (only when google-services.json exists)

### Firestore Security Rules
```javascript
match /users/{uid} {
  allow create: if request.auth != null && request.auth.uid == uid
    && request.resource.data.keys().hasOnly(['uid', 'displayName', 'createdAt', 'updatedAt'])
    && request.resource.data.uid == uid;
  allow read: if request.auth != null && request.auth.uid == uid;
  allow update: if request.auth != null && request.auth.uid == uid
    && request.resource.data.keys().hasOnly(['uid', 'displayName', 'createdAt', 'updatedAt'])
    && request.resource.data.uid == uid
    && request.resource.data.createdAt == resource.data.createdAt
    && request.resource.data.displayName is string
    && request.resource.data.displayName.size() <= 50;
  allow delete: if false;
}
```

### Dependencies Added (Hardened)
- Firebase BOM **34.18.0** (updated from 33.12.0), **firebase-auth**, **firebase-firestore** main module artifacts (androidMain) — KTX artifacts removed in BoM v34.0.0
- Google Services Gradle plugin **4.5.0** (updated from 4.4.3)
- kotlinx-datetime **0.6.1** (pinned; 0.7.1+ has breaking API changes: Clock.System removed, Instant class structure changed) — enforced via resolution strategy
- google-services Gradle plugin **4.5.0** (androidApp), applied conditionally only when google-services.json exists

### Testing
- Unit tests for validation use cases, AuthError, UserProfile creation
- AuthUseCases tests with fake repositories
- DI module tests verifying auth bindings resolve
- ktlint formatting passes
- Desktop compilation succeeds with honest unavailable states
- Desktop tests pass (132/132; email validation test fixed)
- Email validation regex fixed to require at least one dot in domain part

### Android Verification (2026-10-13, corrected)
- **Android build**: ✅ `./gradlew :androidApp:assembleDebug` → `BUILD SUCCESSFUL`, `androidApp-debug.apk` produced.
- **Android KMP compile**: ✅ `./gradlew :composeApp:compileAndroidMain` → `BUILD SUCCESSFUL`.
- **Android host tests**: ✅ `./gradlew :composeApp:testAndroidHostTest` → **143 tests, 0 failures** (19 classes).
- **Desktop tests**: ✅ **132 tests, 0 failures** (18 classes).
- **iOS klib compile**: ✅ `compileKotlinIosArm64` + `compileKotlinIosSimulatorArm64` → `BUILD SUCCESSFUL`.
- **ktlint**: ✅ all source sets pass (tool 1.8.0, `ktlint_official`).

**Proven root cause (the earlier "Compose Multiplatform vs AndroidX API conflict" report was wrong):** the call sites passed a named argument `isEnabled`, which does not exist on `androidx.compose.material3.OutlinedTextField` — the parameter is `enabled`. Overload resolution therefore failed with `NONE_APPLICABLE`, and Kotlin printed the `TextFieldValue` candidate as collateral damage. This was purely a source-level defect: `org.jetbrains.compose.material3:material3-android` ships an **empty** `classes.jar` (metadata only) and delegates entirely to `androidx.compose.material3:material3:1.5.0-alpha22`, which supplies `String`, `TextFieldValue` **and** `TextFieldState` overloads — all taking `enabled`. No duplicate classes, no version conflict, no toolchain change was needed. Full evidence: `docs/VERIFICATION_RESULTS_BRICK4.md`.

**Fix applied (smallest sustainable change):** corrected the 7 `isEnabled` call sites across three Android auth screens and removed a duplicate `isPasswordVisible` declaration. No dependency, module, or toolchain change was required for the build itself.

**Functionality restored** (it had been removed to work around the misdiagnosis): password masking via `PasswordVisualTransformation()`, the password visibility toggle (48dp `IconButton` with `contentDescription`; glyph is a text fallback per brick 4's no-icon-dependency convention), `KeyboardOptions`/`KeyboardActions` with `FocusRequester` field progression and IME-action submission guarded by `canSubmit`, and `Modifier.size(20.dp)` on the in-button progress indicator.

**Also fixed while verifying:**
- `commonTest` referenced `UnavailableAuthRepository`/`UnavailableUserProfileRepository`, which existed only as duplicated `desktopMain` + `iosMain` files. Moved to `commonMain`, matching the existing `UnavailableLocationProvider`/`UnavailableMapPlatformSupport` pattern; deletes ~71 lines of duplication and requires no change to the platform composition roots (same package, explicit reason strings already passed at the call sites).
- `AuthScreens.ios.kt` still carried default arguments on `actual` functions (illegal — defaults belong on `expect`) and was missing the `fillMaxWidth` import.
- `androidx.compose.*` catalog entries added by the earlier failed workaround were unreferenced and have been removed.

- **Scenario A (no Firebase config)**: ✅ Conditional google-services plugin allows build without `google-services.json`; app shows honest unavailable state.
- **Scenario B (valid Firebase config)**: ⚠️ Compile path verified (dependencies resolve, repositories compile, google-services plugin is now on the build classpath — it previously was not, and would have failed on first use). Not runtime-verified: needs an owner-provided `google-services.json` for `com.riderapp.dev`. No credentials fabricated.
- **Live Firebase Auth/Firestore**: ❌ Not tested (requires Scenario B + a device/emulator).
- **Firestore security rules**: ✅ Documented in `firestore.rules`, not deployed.

### Firebase dependency management
Per Firebase's official setup guide the **BoM is the single source of truth**, so `firebase-auth`/`firebase-firestore` no longer carry explicit versions. The BoM is applied as a platform dependency:

```kotlin
dependencies { "androidMainImplementation"(platform(libs.firebase.bom)) }
```

`platform(...)` is not reachable inside `kotlin { sourceSets { ... dependencies { } } }` (the Kotlin source-set dependency DSL has no `platform` member), hence the top-level block. Against BoM 34.18.0 this resolves **firebase-auth 24.2.0** and **firebase-firestore 26.6.0** — the previously pinned 23.1.0 / 25.1.0 were stale and older than the BoM; both repositories compile unchanged against the managed versions.

### Known Limitations
- iOS Firebase Auth/Firestore not implemented (honest unavailable state)
- Desktop Firebase not available (honest unavailable state)
- Email verification flow UI implemented but backend verification depends on Firebase config
- Password reset email flow UI implemented; actual email delivery depends on Firebase config
- **iOS app cannot be linked/run**: only Apple CommandLineTools are installed, no Xcode (Q-004). Kotlin/Native klib compilation does pass.
- **`ResetPasswordScreen.onResetSent` is never invoked** — the screen has no "reset sent" confirmation state; wiring it is a UX decision, not taken here (pre-existing).

## Consequences
- Positive: Clean separation of domain from Firebase; future backend replacement feasible; honest cross-platform behavior; privacy-safe logging; deterministic builds without Firebase config.
- Negative: Additional boilerplate for expect/actual screens; Firebase config required for full functionality; iOS/desktop show unavailable state until implemented.

## Hardening & Verification Notes (2026-10-12)
- **Firebase BoM upgraded** from 33.12.0 to 34.18.0; KTX artifacts removed per BoM v34.0.0 migration; now using `firebase-auth` and `firebase-firestore` main module artifacts.
- **Google Services plugin** upgraded from 4.4.3 to 4.5.0 and applied conditionally in androidApp/build.gradle.kts only when `androidApp/google-services.json` exists, enabling builds without Firebase config; the plugin alias was additionally placed on the root build classpath (`apply false`) on 2026-10-13 so that the conditional apply can actually resolve once a config file is present.
- **kotlinx-datetime pinned to 0.6.1** via Gradle resolution strategy (0.7.1+ removed `Clock.System` and changed `Instant` class structure, breaking existing code).
- **Email validation regex** fixed to require at least one dot in domain part (changed `*` to `+` for domain labels), fixing a false-positive for "missing@tld".
- **Desktop tests pass** (132/132; email validation test fixed).
- **ktlint passes** on all source sets.
- **Desktop compilation** successful with honest unavailable Firebase implementations.
- **Android build, Android host tests (143), iOS klib compilation and ktlint all pass** as of 2026-10-13 — see "Android Verification (2026-10-13, corrected)" above and `docs/VERIFICATION_RESULTS_BRICK4.md`.