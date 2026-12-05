# Changelog

Notable changes to Sift.

## Unreleased: first public release

> **Used a pre-release build (0.6.0 or earlier)? Uninstall it first.** Those builds were signed with a
> development key; public releases are signed with Sift's own release key, so Android won't install over
> them. Uninstalling removes Sift's sorted copy, tags, rules and settings. Your messages stay in your
> phone's SMS store, and Sift sorts them again on first launch. Write down any rules you want to keep.

### Privacy
- Messages you re-tag by hand from contacts or people you've texted are never sent to the AI as examples.
- Contacts are checked again just before an AI request, in case someone was saved while their messages were waiting.
- Builds without a logo.dev key fetch no logos; senders keep their initials.
- App data is excluded from cloud backup and device-to-device transfer.
- The README lists everything that leaves the phone, including that crash reports are on by default.

### Project
- Contributing guide, code of conduct, security policy, issue forms (including "Message sorted wrong"),
  pull request template, CI and Dependabot.
- Release builds are signed from `SIFT_KEYSTORE` and related environment variables.
