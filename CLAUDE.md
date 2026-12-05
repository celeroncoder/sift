# Sift

Read-only SMS sorter for Android (Kotlin + Jetpack Compose, custom design system on a few Material 3
controls). See README.md.

- Build: `./gradlew testDebugUnitTest lintDebug assembleRelease` (JDK 17, Android SDK 36).
- UI work: follow `.claude/skills/sift-design/SKILL.md` — the fixed design system for every screen.
- Database: Room on SQLCipher; bump the version and add a migration for schema changes, exporting
  the schema to `app/schemas/`. Never ship a changed schema under an already-released version.
- Parsers in `classify/` are pure Kotlin with unit tests, including false-positive corpora; add a
  test case for every misclassification fixed.
