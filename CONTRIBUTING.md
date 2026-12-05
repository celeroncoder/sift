# Contributing to Sift

Thanks for helping. Sift reads people's text messages, so privacy and correctness come first in every change.

## Ground rules

- **Never paste real messages.** Not in issues, tests, screenshots or commit messages. Rewrite them with
  made-up names, numbers, amounts and account digits (use obviously fake phone numbers such as
  `9876543210` or `9000012345`). Keep the wording and structure, since that's what the parsers see.
- **Nothing leaves the phone by default.** New network calls need a clear reason, must be opt-in, and
  must say exactly what they send. Anything sent to an AI provider goes through `classify/Redactor.kt`.
- **Read-only.** Sift never deletes or edits messages in the system store, and doesn't replace the
  default SMS app.
- Report security problems privately. See [SECURITY.md](SECURITY.md).

## Getting set up

You need JDK 17 and the Android SDK (platform 36). No API keys are needed to build or run.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Install `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` on a phone (or the `x86_64` one on an
emulator). Optional build-time settings go in `local.properties` (git-ignored) or the environment:

| Setting | `local.properties` | Environment | Effect |
| --- | --- | --- | --- |
| Company logos | `logodev.pk=` | `LOGO_DEV_PK` | logo.dev publishable key; without it, senders get initials |
| Crash reports | `sentry.dsn=` | `SENTRY_DSN` | Sentry DSN; without it, nothing is reported |
| Release signing | — | `SIFT_KEYSTORE`, `SIFT_KEYSTORE_PASSWORD`, `SIFT_KEY_ALIAS`, `SIFT_KEY_PASSWORD` | Signs `assembleRelease`; without them it uses the debug key |

To try the app on an emulator without a SIM, insert test messages with
`adb shell content insert --uri content://sms/inbox --bind address:s:VM-HDFCBK --bind body:s:"..."`
(run `adb shell appops set com.android.shell WRITE_SMS allow` first).

## Making a change

1. Open an issue first for anything bigger than a small fix, so we can agree on the approach.
2. Branch from `main` and keep the pull request focused on one thing.
3. Run `./gradlew testDebugUnitTest lintDebug assembleRelease` before pushing. CI runs the same.
4. Fill in the pull request template, with before and after screenshots for UI changes.

### Where things live

- `classify/`: pure Kotlin, no Android imports. Every parser has unit tests, including
  false-positive corpora (`*FalsePositiveTest.kt`). **Add a test case for every misclassification
  you fix.**
- `data/`: Room on SQLCipher. Schema changes bump the database version, add a migration, and export the
  schema to `app/schemas/`. Never change the schema of a released version.
- `ui/`: Jetpack Compose with Sift's own design system. Follow
  [`.claude/skills/sift-design/SKILL.md`](.claude/skills/sift-design/SKILL.md): spacing tokens, the
  four type sizes, colours only from `Sift.colors`, and Material 3 only through the wrappers in
  `Components.kt`. Check a light and a dark theme.
- UI copy is short, plain and in sentence case. Say "messages", not "SMS".

## Reporting a misclassified message

Use the **Message sorted wrong** issue form. Include the sender ID (for example `VM-HDFCBK`), a
rewritten version of the text, what Sift chose and what it should have been.

## Licence

By contributing, you agree that your contributions are licensed under the [MIT License](LICENSE).
