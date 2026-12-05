# Security policy

Sift handles text messages, one-time codes and bank alerts, so security reports are very welcome.

## Reporting a vulnerability

Please **don't open a public issue.** Report it privately through
[GitHub's private vulnerability reporting](https://github.com/celeroncoder/sift/security/advisories/new)
(Security tab → Report a vulnerability).

Include the Sift version, Android version and device, the steps to reproduce, and what an attacker could
do. Please don't include real messages: rewrite them with made-up details.

You can expect a first reply within a week. Once a fix ships in a release, the advisory is published
with credit to you, unless you'd rather stay anonymous.

## Supported versions

Only the latest release gets security fixes.

## What's in scope

- Another app on the phone reading Sift's data, or triggering its components (receivers, services,
  notification actions) without permission.
- Message content, phone numbers, one-time codes or API keys leaving the device in a way the README
  doesn't describe: through the AI request, logs, crash reports, backups or logo lookups.
- Gaps in redaction (`classify/Redactor.kt`) that send private details to the AI provider.
- Weaknesses in the encrypted database or the Keystore-wrapped keys (`data/KeyVault.kt`).

Out of scope: problems that need a rooted or already-compromised device, physical access to an unlocked
phone, or a malicious build of the app.
