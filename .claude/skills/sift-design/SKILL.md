---
name: sift-design
description: Use when adding or changing any screen, component, color, animation or gesture in the Sift Android app (app/src/main/java/dev/khushal/sift/ui). Defines the fixed UI system every screen must follow.
---

# Sift UI system

Sift is Kotlin + Jetpack Compose with its own design system, built on a few **Material 3**
controls so it feels native to Android. Every visible piece comes from `ui/Theme.kt`, `ui/Themes.kt`,
`ui/Components.kt`, `ui/Gestures.kt`, `ui/Logo.kt`. Reuse these; never hard-code a color, and never
draw a one-off version of something listed here.

## Material 3

`SiftTheme` wraps the app in `MaterialTheme` with a colour scheme mapped from `Sift.colors`
(`primary` = `accent`, `surface*` = `surface`/`surfaceHi`, `inverseSurface` = `text`, …) and a ripple
coloured from `text`. Material 3 is used **only inside the wrappers in `Components.kt` / `Gestures.kt`**:

| Wrapper | Material 3 piece |
| --- | --- |
| `Toggle` | `Switch` (accent track, check in the thumb) |
| `PickerRow` | `DropdownMenu` + `DropdownMenuItem` |
| `Spinner`, `ActivityButton` ring | `CircularProgressIndicator` |
| `ProgressBar` | `LinearProgressIndicator` |
| `UndoBar` | `Snackbar` (inverse pill) + `TextButton` |
| `Modifier.press` | `ripple()` indication |

Screens never import `androidx.compose.material3` directly; add a wrapper here first. Don't use
Material's `Text`, `Surface`, `Scaffold`, `TopAppBar`, `TextField`, `Card` or typography: Sift's
`T`, `TopBar`, `Field`, `Group` and type scale stay. Pass Sift colours to every M3 `*Defaults.colors`.

## Color

- Read colors from `Sift.colors` only. Roles: `bg` (page), `chrome` (top bar), `surface` (cards,
  inbound bubbles), `surfaceHi` (controls, pressed rows, chips at rest), `line` (hairlines, borders),
  `text` / `muted` / `faint` (three text levels), `accent` (primary action, outbound bubbles,
  progress), `accent2` (secondary brand: logo back bubble, archive), `onAccent`, `danger`.
- Themes live in `Themes.all`, plus `Themes.material(context)` (Material You, from the wallpaper on
  Android 12+); always resolve with `Themes.resolve(context, key)`. Each has a dark and light `SiftColors`. Adding a theme means adding a
  `Palette` there and regenerating launcher icons (see "Logo"). Don't branch on theme names in UI code.
- Tag colors are the fixed pastel palette in `DefaultTags`. Draw tag text with `ink(color)` so it
  stays readable on light themes. New tags take `DefaultTags.freeColor()`.

## Type and icons

- Platform font (`FontFamily.Default`: Roboto / Google Sans). No bundled web fonts.
- Four sizes: large title 32 (`display`, top-level tabs only), row title 17 semibold (`heading`), body 15
  (`body`, `bodyStrong`, `label`), meta 13 (`caption`, `overline`). Sub-screen titles are 26
  (`title`) and never share a screen with `display`. No other sizes.
- Hierarchy is size + weight + one label colour at three opacities: `text`, `muted` (~62%),
  `faint` (~40%). Never invent extra greys.
- Icons are stroke icons from `Icons` (Lucide geometry). 19–20dp in buttons, 16–18dp in rows,
  12–14dp inline with captions. Don't import icon packs.
- AI is always shown with `Icons.Chip`. No sparkles.

## Spacing (do this first)

Use `Space` tokens on a 4dp grid: `gutter` 20 (all horizontal screen padding), `gap` 12 (between
header blocks), `rowV` 12 (list row padding; rows land at 76–96dp), `control` 36 (chip height),
`touch` 48 (minimum tap area for anything pressable, even when the visual is smaller), `avatar` 48.
Rows are separated by space, not lines; hairlines only inside grouped cards, inset to the text column.

## Layout

- **Every screen** starts with `TopBar { … }`: chrome background, rounded bottom (28dp), status bar
  inside it. Top-level tabs (Inbox, Money, Bills, Settings) put a `LargeTitle(title, subtitle) { actions }`
  in it; pushed screens use `ScreenHeader(title, onBack) { actions }`: round filled back
  button, centred 17pt title, actions on the right.
- **Bottom navigation:** top-level tabs share the floating `NavBar` (icon tabs on a raised pill, the
  current one on `glass(true)`) with the `ComposeFab` beside it, drawn once in `App.kt`. Tabs switch
  with `vm.selectTab(...)` and a 200ms crossfade; back from any tab returns to the inbox. Pushed screens
  hide the bar. Tab lists already get the bar's height through `LocalActivityInset`.
- Section labels are sentence case, `label` size, `muted`, inset 16dp to line up with the text
  inside the card below; footnotes (`Note`) use the same 16dp inset. Rows are ≥56dp.
  The inbox top bar also holds search, the tag chips and the money segmented control.
- Page content sits on `bg` below the top bar. Lists get bottom padding of
  nav bar + 16dp + `LocalActivityInset.current` so the activity/undo bars never cover content.
- Grouped settings-style content: `SectionLabel` + `Group { rows separated by Hairline(start) }`
  + `Note(…)` for one or two sentences of explanation underneath.
- Interactive controls are pills (radius = height / 2): buttons, chips, fields, segmented
  controls, toggles, undo bar. Cards and groups 24dp, bubbles 20dp with a 6dp "tail" corner,
  sheets 30dp top, top bar 28dp bottom.

## Colour discipline

- One accent, used rarely: the single primary action (`Button(primary = true)`, send, the compose
  button), the unread dot, outgoing bubbles, active toggles and progress. Nothing else is accent-filled.
- Selected states are neutral: `glass(selected = true)` (text at 13%); resting controls use
  `glass()` (text at 6%). This is the "material" for icon buttons, fields and floating UI.
  Filter chips are the exception: the selected chip is inverted (`text` fill, `bg` label) so the
  active filter reads at a glance; resting chips stay `glass()`.
- Unread is a dot in the left margin, never a count badge on a row. Chip counts are `faint` text.
- Tags appear as a coloured `Dot` (rows) or a neutral `TagPill` with a dot; never a tinted pill
  on every row.

## Components (use, don't re-create)

| Need | Use |
| --- | --- |
| Primary / secondary action | `Button(primary = true/false, icon = …)` |
| Round icon action | `IconButton` (filled at rest in top bars, `filled = false` for back/close) |
| Top-level navigation | `NavBar` + `ComposeFab` (in `App.kt`), `LargeTitle` in each tab's `TopBar` |
| Tabs / filters | `Chip` in a `LazyRow` with `fadingEdgesX` |
| 2–3 way switch | `Segmented` |
| On/off | `Toggle` (Material 3 switch) |
| Text input | `Field` (`minLines > 1` for multi-line, `secret = true` for keys) |
| Modal choice or form | `Sheet` via `SheetState` + `Sheets.kt` (title with `SheetTitle`) |
| Person / company picture | `SenderAvatar` (contact photo → logo → neutral initials/person glyph, 1dp ring); `Avatar` only as its fallback |
| Loading content | A skeleton in the shape of the real layout (see `MoneySkeleton`), not a centred spinner |
| Background work | `Activity.update/end/track`; shown by `ActivityButton` (progress ring in the top bar, tap = jobs sheet) and `ActivityLine` — never a custom spinner screen or bottom pill |
| Writing a message | `Composer` (multi-line `Field` + round accent send button); outgoing bubbles show Sending… / Not sent · tap to retry |
| Undoable action | `offerUndo(label) { revert }` in `AppViewModel` (shown as the `UndoBar` snackbar) |
| Loading inline | `Spinner`; progress `ProgressBar(fraction or null)` |

**Tag pills** (`TagPill`) belong in lists (inbox rows, search results, rule cards). Inside a
conversation the category is a quiet `Dot` + name in the header subtitle, and per-message
categories appear only in the bubble footer when they differ from the conversation's.

## Motion

Physical, quiet, fast. Every pressable uses `Modifier.press` (scale 0.97–0.99, 140ms, plus the
platform ripple). Pass the visual's `shape` so the ripple stays inside pills, cards and bubbles; when
the 48dp touch area is bigger than the visual (chips, icon buttons), set `ripple = false` and put
`Modifier.indication(source, ripple())` on the visual with a shared `interactionSource`.
Allowed durations: press 120–180ms, chip/colour changes 150ms, screen/page shifts 200–240ms,
sheets 300ms in / 200ms out, theme colour crossfade 350ms, reveal animations ≤560ms (first launch
only). Ease-out (`FastOutSlowInEasing`) for anything entering; springs only for gesture settle and
small "pop" feedback (badges, armed swipe icon). Lists use `Modifier.animateItem()`.
Scrollable regions always use `fadingEdges(state)` (`reverse = true` for the conversation).
Respect "Remove animations": decorative loops check `animationsOff()`.

## Gestures and haptics

- Conversation rows: swipe right = read/unread, swipe left = archive (`SwipeRow`; threshold 28%,
  haptic tick on arming). Long-press = quick actions sheet. Bills and transactions: long-press =
  "Not a bill / Not a transaction".
- Haptics: `TextHandleMove` for selection-type ticks (chips, swipe arming), `LongPress` for
  toggles and long-press menus. Nothing else vibrates.

## Logo

Two overlapping bubbles: back bubble `accent2`, glassy front bubble `accent` with a top gloss.
Paths are in `LogoPaths` (`ui/Logo.kt`). In-app: `LogoMark` / `LogoGlyph`. Launcher icons are
generated per theme into `res/drawable/ic_launcher_fg_<key>.xml`, `ic_launcher_bg_<key>.xml` and
`res/mipmap-anydpi/ic_launcher_<key>.xml`, with one `activity-alias` per theme in the manifest;
`LauncherIcon.apply` switches them only in `MainActivity.onStop`.

## Settings

Settings is a short menu of grouped rows. Each opens its page as a **tall drawer**
(`SheetState.Page(page)` → `SettingsDrawer`): page-colour background so cards stand out,
`DrawerHeader` (round back button, centred 17pt title). Child sheets opened from a drawer use
`vm.pushSheet(...)`, so closing them returns to the drawer. Pages: Appearance, Tags &
notifications, Swipe actions, Rules, AI sorting, Advanced (Bills stays a full screen).
"Pick one of a few" settings are a `PickerRow` (value + ⌃⌄ on the right, compact pop-up menu),
not a cycling pill or a separate screen. List rows show name + current value; details open on tap.
New options go on the matching page; rarely used or technical ones go in Advanced. Rows say what
they are in a word or two; at most one short note per page, only for privacy.

## Copy

Plain, short, sentence case. Say what happens ("Archived SWIGGY · Undo"), not how it works.
Privacy notes name exactly what leaves the phone. Use "messages", not "SMS", in UI text.

## Checklist for any UI change

- [ ] Spacing from `Space` tokens only; 20dp gutter; 48dp touch targets; 4dp grid
- [ ] At most four type sizes; platform font; hierarchy via `text` / `muted` / `faint`
- [ ] Accent only on the primary action, unread dot, outgoing bubble, toggles/progress; selected = neutral `glass(true)` (filter chips: inverted)
- [ ] No emoji or text glyphs as icons; Lucide-style `Icons` only
- [ ] Screen starts with `TopBar`; content on `bg`; insets include `LocalActivityInset` (undo bar)
- [ ] Section actions sit on the section row (`SectionLabel` + right-aligned caption action), never crammed into the header
- [ ] Colors only from `Sift.colors` / tag palette with `ink()`; works in a light and a dark theme
- [ ] Reused a component from the table above
- [ ] Pressables use `press`; scrollers use `fadingEdges`; lists `animateItem()`
- [ ] Durations within the bands above; Material 3 only through the wrappers above, themed from `Sift.colors`
- [ ] Checked on the emulator in at least two themes
