# 8. Copy-ready agent kickoff prompt

You are working on Rider App. First read the complete `Rider_App_Complete_Agent_Handoff_Blueprint_v2.1.pdf`, especially the confirmed decisions, UI screen specification, MVP acceptance criteria, ride/navigation transition rules, and agent workflow.

Your first response should not ask me to repeat product context already in the blueprint. Inspect the actual repository, tests, build files, backend contracts/security rules, and available platform toolchains. Report what you verified versus what is unknown.

Product direction:
- New client: Kotlin Multiplatform with Compose Multiplatform where appropriate and native platform integrations where required.
- Keep the existing React Native project intact as reference; build the KMP app separately.
- Use a monorepo with sensible modular boundaries, but start from an official KMP template and a small working baseline. Do not create many Gradle modules prematurely.
- Build UI and functionality together in small vertical slices.
- Map-first riding platform; MVP must deliver a trustworthy end-to-end riding journey.
- Future chat transport is XMPP/MongooseIM behind provider-independent contracts, not Firestore chat.
- Reuse Firebase project `see-me-c2979` only after auditing auth, rules, schema, environment separation, and cost.
- Never fake data or success, never label stale location as live, and never silently end a ride.
- Opening map/search/route preview/vehicle selection must not create a ride. Only explicit Start Navigation/Start Ride starts/activates exactly once.

Start with Brick 0 only:
1. Inventory repository and environment; identify current source of truth and relevant RN flows without modifying/deleting the reference app.
2. Identify blockers/unknowns for Android and iOS builds.
3. Establish a separate, buildable KMP project, shared design tokens, basic app shell/navigation, common UI state primitives, error/logging conventions, and test conventions.
4. Add CI/build validation if the repository supports it.
5. Record architecture decisions and unresolved questions.
6. Run all available build/tests and report exact commands/results. Do not say a check passed unless it ran.
7. Provide device acceptance steps and stop for review before moving to the next brick.

Do not implement map, authentication, groups, or unrelated product features in Brick 0 unless a minimal stub is essential to validate the shell. Do not use placeholder screens to imply product functionality is complete. Keep the change small, testable, and reversible.
