# Sift

[![CI](https://github.com/celeroncoder/sift/actions/workflows/ci.yml/badge.svg)](https://github.com/celeroncoder/sift/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

A read-only SMS app for Android that sorts your texts so promotions and spam stay out of sight. It's built in Kotlin and Jetpack Compose with a custom design system that uses Material 3 for native controls (switches, menus, progress, snackbars, ripples).

- **Sorts every message** into Personal, Transactions, OTP, Updates, Promotions, Spam, or tags you create.
- **Inbox** shows only the tags you choose. Promotions and Spam keep their own tabs.
- **Live one-time codes:** each code gets its own notification with a countdown and a Copy button, and shows at the top of the inbox until it expires (read from "valid for 10 mins", "expires in 2 minutes", "valid till 10:45 PM"; 10 minutes if unstated) or you remove it.
- **Per-tag notifications:** Loud, Silent or Off. OTP notifications have a **Copy code** button.
- **Learns from you:** re-tag a sender once and its past and future messages follow.
- **Rules from a sentence:** "Swiggy and Zomato go to a new tag Food" becomes editable rules, with a live count of matching messages before you save. Rules run first and always win.
- **Money view** on the Transactions tab: spent, received, net, spending by day, top merchants, accounts and cards, and payment modes, month by month with a comparison to last month.
- **Bills and dues:** credit card statements, phone and postpaid bills, recharge expiry, utilities, EMIs and premiums are found in your messages, close themselves when a payment message arrives, and remind you two days before and on the day.
- **Themes:** Material You (follows your wallpaper on Android 12+), Sift, Ocean, Catppuccin, Dracula, Nord, Gruvbox, Tokyo Night, Rosé Pine and Solarized, each dark and light. The logo and (optionally) the launcher icon follow the theme.
- **Gestures:** swipe right to mark read or unread, swipe left to archive (with Undo; archived conversations come back when a new message arrives), long-press for quick actions.
- **Logos and photos:** contact photos for people; company logos for businesses from logo.dev (key built in at compile time via `LOGO_DEV_PK` or `logodev.pk=` in `local.properties`). Only the company's website name is looked up, never a message. Builds without a key fetch no logos. Turn logos off in **Settings → Advanced**.
- **One activity bar** for everything running in the background: import, AI sorting, reading bill dates, re-sorting.
- **Optional AI** (NVIDIA build) only for messages the rules can't decide, with private details removed first. **What was sent** shows every request grouped by sender, and **Usage** shows requests and tokens.

- **Send SMS** to people from any conversation or the new-message button, without replacing your default SMS app (no RCS).

Sift doesn't delete or edit messages, and it doesn't replace your default SMS app.

## Install

> **Used a pre-release build (0.6.0 or earlier)?** Uninstall it first. Public releases are signed with a different key, so Android won't update over it. Uninstalling clears Sift's tags, rules and settings; your messages stay on the phone and are sorted again.

Google Play Protect blocks sideloaded apps that ask for SMS access, with no "install anyway" button. Turn off **Play Store → profile → Play Protect → ⚙️ → Scan apps with Play Protect**, install, then turn it back on. Alternatively, install from a laptop with `adb install`.

1. On your phone, open the [latest release](https://github.com/celeroncoder/sift/releases/latest) and download `sift-<version>-arm64.apk`. Use `sift-<version>-universal.apk` if your phone is older than about 2017.
2. Open it and allow your browser or file manager to install unknown apps.
3. Open Sift → **Allow SMS access**.
   On Android 13+, a sideloaded app may be blocked from SMS permissions ("Restricted setting"). To fix that, open **Settings → Apps → Sift → ⋮ → Allow restricted settings**, then grant SMS again.
4. Optional: to avoid getting every message notified twice, turn off notifications for your default messaging app (Settings → Apps → Messages → Notifications). Sift then decides what's loud, what's silent and what's hidden.

## How messages are sorted

Each step runs in order, and the first confident answer wins:

1. **Your rules**
2. **OTP detection.** The code is extracted for the copy button.
3. **Senders you've re-tagged**
4. **People you know:** anyone in your contacts or anyone you've texted → Personal
5. **Sender ID + keywords.** Indian DLT headers carry a TRAI category: `-P` promotional, `-S` service, `-T` transactional, `-G` government. Combined with keyword signals (amounts, debit/credit, offer language, scam phrases), this sorts most business SMS on its own.
6. **AI (optional):** anything still uncertain goes to the AI step if you've enabled it. Otherwise it keeps its best guess.

## AI tagging and privacy

AI is off until you add a free API key from [build.nvidia.com](https://build.nvidia.com) in **Settings → AI tagging**; use **Test** to check it. The default model is `nvidia/nemotron-3.5-bolt-e4b` (fast, about 1 s per batch). Many catalog models answer "not found for account" on the free tier, so if your chosen model isn't available, Sift switches to the next working suggestion by itself.

The AI is used for three things, all optional:
- sorting messages the rules couldn't decide;
- reading due dates from bill messages the built-in parser couldn't date (dates are kept, amounts and numbers aren't);
- drafting rules from a sentence (only your sentence, tag names and business sender IDs are sent, no message text).

- Only undecided messages are sent. Messages from contacts or people you've texted never are, and neither are the messages you re-tag by hand from them. A message from an unknown phone number can be sent if the rules can't decide it.
- Before sending, OTPs, numbers, amounts, account numbers, UPI IDs, links and emails become placeholders (`<OTP>`, `<AMT>`, `<ACCT>`…), and a person's phone number becomes `<PHONE>`.
- The provider still sees the remaining words. Repeat promos are cached, so each template is sent at most once.
- **Settings → What was sent** shows every request and reply.

Storage: Sift keeps its own copy in an SQLCipher-encrypted database. The key is random and wrapped by a non-exportable Android Keystore key. App backups are disabled, and the API key is stored the same way.

## Limits

- **RCS is partial.** Sift reads the shared SMS/MMS store. RCS business messages that Google Messages saves there show up with their brand name and card text; RCS chats it keeps privately don't.
- **Read state is Sift's own.** It can't mark messages read in your default app.
- **Long-press a message** to re-tag it.

## Crash reports

Builds made with a `SENTRY_DSN` environment variable (or `sentry.dsn=` in `local.properties`), including the published releases, send reports to Sentry. They're **on by default** and cover crashes, errors, app-not-responding reports, an app-start session ping (device model, Android version, an anonymous install ID) and AI monitoring traces (model, tokens, timing; never prompt text). They never include message text, numbers, keys or personal data. Turn them off in **Settings → Advanced**. Builds without a DSN send nothing.

## What leaves the phone

| What | Where to | When |
| --- | --- | --- |
| Undecided messages, redacted | NVIDIA (build.nvidia.com) | Only with AI sorting on and your API key added |
| Company website names | logo.dev | Business senders, when logos are on and the build has a key |
| Crash reports and session pings | Sentry | Builds with a DSN, until you turn them off |
| Messages you write | Your carrier, as SMS | When you tap send |

## Build

Requires JDK 17 and the Android SDK (platform 35). No API keys are needed: without them, senders show initials instead of logos and nothing is sent to Sentry. Optional keys and release signing are listed in [CONTRIBUTING.md](CONTRIBUTING.md#getting-set-up).

```bash
./gradlew testDebugUnitTest   # classifier, redactor, prompt parser tests
./gradlew assembleRelease     # APKs per ABI in app/build/outputs/apk/release/
```

Code map:

- `classify/` — pure-Kotlin classifier, transaction and bill parsers, RCS rich cards, redactor, AI prompts (unit tested)
- `ingest/` — provider import, SMS/MMS receivers, sync + WorkManager jobs, the shared pipeline, transaction/bill extraction, the activity tracker
- `ai/` — NVIDIA client with model fallback, the batched and cached AI worker, the rule drafter
- `notify/` — per-tag notifications, Copy OTP / Mark read actions, bill reminders
- `data/` — Room entities/DAO on SQLCipher, Keystore vault, prefs
- `ui/` — the design system (`Theme`, `Themes`, `Components`, `Gestures`, `Logo`, `Icons`) and screens; rules in `.claude/skills/sift-design/SKILL.md`

## Contributing

Bug reports, misclassified messages and pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first, and never paste real messages: rewrite them with made-up details. Everyone taking part follows the [Code of Conduct](CODE_OF_CONDUCT.md).

## Security

Please report vulnerabilities privately as described in [SECURITY.md](SECURITY.md), not in public issues.

## License

[MIT](LICENSE) © 2026 Khushal Bhardwaj
