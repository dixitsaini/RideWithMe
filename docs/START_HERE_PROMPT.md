# First Agent Task — Brick 0 Only

You are the lead/orchestrator for Rider App. Before acting, read `CLAUDE.md`, `AGENTS.md`, `docs/PROJECT_STATUS.md`, `docs/DECISION_LOG.md`, and the relevant blueprint files under `docs/blueprint/`.

## Scope
Complete only Brick 0: repository/environment audit and a minimal, buildable KMP foundation/app shell.

## First: inspect and report
- Confirm current directory, files, Git status, OS, Java/JDK, Gradle availability, Android SDK, Android Studio/Gradle compatibility, and whether Xcode is available.
- Identify any pre-existing files before writing.
- Do not assume the PDF is the only source; use the Markdown chapters in `docs/blueprint/`.
- List blockers and unknowns. Ask the owner only for decisions that cannot be determined by inspection.

## Then implement within approved decisions
- Create a separate Kotlin Multiplatform project with Compose Multiplatform shared UI where appropriate and native Android/iOS entry points as supported by the template.
- Prefer an official/current KMP template and verify plugin/version compatibility rather than guessing version numbers.
- Keep the module graph small. Start with the minimum project structure needed to build.
- Establish semantic design tokens, light/dark theme, basic app shell/navigation, and simple reusable loading/empty/error/offline UI primitives.
- Configure a separate development application identity so it can coexist with the existing app; show the proposed IDs in the report and do not change any production identity.
- Establish basic tests and a CI workflow if the repo supports it.
- Add/maintain architecture decision records for choices that materially affect the project.

## Non-goals
Do not implement map, authentication, groups, navigation, trip recording, chat, SOS, subscriptions, or production backend changes in this brick. Do not modify or delete the existing React Native reference app. Do not add paid services or unapproved dependencies.

## Verification
Run actual available Gradle/build/test checks. Record exact commands and results; clearly distinguish checks not run and why. Provide Android device acceptance steps. Document iOS build prerequisites; only claim iOS verification if it actually ran.

## Stop condition
After Brick 0, update `docs/PROJECT_STATUS.md`, `docs/DECISION_LOG.md`, and `docs/adr/` as needed. Report files changed, build/test evidence, remaining questions, risks, and propose Brick 1. Stop and wait for owner approval.
