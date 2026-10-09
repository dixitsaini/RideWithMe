# ADR-008: Development Application Identity (Proposed)

- Status: Proposed — awaiting owner approval (open question Q-001)
- Date: 2026-10-09
- Decision owner: Product owner
- Related decision IDs: D-008 (separate dev identity confirmed), Q-001

## Context
The blueprint (D-008) requires a separate development application identity so the KMP client can be installed side-by-side with the existing React Native app. Production identity, signing, store continuity, and data migration are deliberate future decisions. The React Native reference app is not in this repository, so its exact package/bundle ID could not be verified here.

## Options
1. `com.riderapp.dev` for both Android `applicationId` and iOS `PRODUCT_BUNDLE_IDENTIFIER` (current implementation in composeApp/build.gradle.kts and iosApp pbxproj). Neutral, clearly development-scoped; no collision risk with a `com.seeme.*`-style production ID if one exists.
2. Derive from the production ID with a `.dev` suffix — requires knowing the production ID first (unverified in this repo).
3. Use the same ID as the RN app — rejected: breaks side-by-side install and risks dev data hitting production backend.

## Recommendation
Option 1 as the development identity until the owner defines production identity. Display names are "Rider App (dev)" (Android label) and "Rider App (dev)" (iOS bundle display name) to make installs unambiguous.

## Owner decision
Pending — please confirm or replace `com.riderapp.dev` (Q-001). No production identity has been set or changed anywhere.

## Consequences
- Positive: safe side-by-side installs; easy to find and uninstall; no production identity entanglement.
- Negative/trade-offs: changing the ID later (before release) resets app data on devices; acceptable for dev-only.
- Follow-up work: define production package/bundle IDs, signing, and migration plan before any release work (blueprint 05 §2).
