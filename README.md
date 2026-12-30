# Clips

Windows-style clipboard history (Win+V) for Android. Keeps your last copies, text and images, and pastes the one you pick into the field you were typing in. Works offline: the app requests no permissions, not even internet.

| Setup | History | Search |
| --- | --- | --- |
| <img src="docs/setup.png" width="240" alt="Setup screen"> | <img src="docs/history.png" width="240" alt="Clipboard history panel"> | <img src="docs/search.png" width="240" alt="Searching the history"> |

[Watch the demo video](docs/demo.mp4) (Android 17 emulator; the two coloured blocks are test pictures).

## Features

- Text and image history: the last 25 items, plus anything you pin
- Tap an item to paste it
- Pinned items stay at the top and survive Clear all
- Search text items, share pictures, undo Delete and Clear all
- Open it with Android's accessibility shortcut, or an optional edge tab shown while the keyboard is up
- History encrypted with a key held in the Android Keystore, excluded from backups
- Items marked sensitive (as password managers should) are not saved

## Roadmap

- **Sync between phone and desktop:** copy something on the phone and view it on the PC. Not built yet. It needs network access, which the app deliberately does not have today, so it should be opt-in and end-to-end encrypted.

## Requirements

Android 10 or newer.

## Install

1. Build the APK (below) and install it.
2. Open Clips, tap **Open accessibility settings** and turn Clips on.
3. Turn on the Clips accessibility shortcut, or switch on **Show edge handle** in the app.

If Android says the setting is restricted: App info → ⋮ → **Allow restricted settings**.

## How it works, and its limits

Android only lets the focused app or the keyboard read the clipboard. Clips is an accessibility service that:

1. guesses that something was copied, from "Copy"/"Cut" taps and "copied" messages,
2. takes focus for an instant with an invisible window and reads the clipboard,
3. pastes into the focused field when you pick an item.

So:

- A copy made through an unlabelled icon can be missed. Opening the history still picks up the current clipboard.
- Detection of "Copy image" style labels and "copied" messages assumes English; system Copy and Cut work in any language.
- Images paste only into apps that accept them. Images over 20 MB are skipped.

Android 12 and newer shows a "Clips pasted from your clipboard" notice when Clips saves a copy. That is the system telling you the clipboard was read; you can turn it off for all apps under Settings > Security & privacy > Privacy controls > Show clipboard access.

Release builds block screenshots and screen recording of the history.

Tested on an Android 17 emulator. The minimum is Android 10, but older versions have not been run.

An accessibility service can read what is on screen. Clips uses it only to notice copies and to paste, and has no way to send anything off the phone.

## Credits

Yes, this app was made partially using [Claude](https://claude.com/claude-code), Anthropic's AI assistant.

## Build

Needs JDK 17 and the Android SDK (platform 37). Point `local.properties` at the SDK with `sdk.dir=...`.

```sh
./gradlew testDebugUnitTest lintRelease assembleDebug
```

For a signed release, create a keystore and a `keystore.properties` (both are ignored by git):

```properties
storeFile=release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

```sh
./gradlew assembleRelease
```

Keep the keystore backed up. Without it you cannot update an installed copy without uninstalling it, which deletes its history.

## License

[MIT](LICENSE)
