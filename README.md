# Clips

Windows-style clipboard history (Win+V) for Android. Keeps your last copies, text and images, and pastes the one you pick into the field you were typing in. Works offline: the app requests no permissions, not even internet.

**[Download the latest release](https://github.com/MusaibShaikh/clips/releases/latest)** or see [all releases](https://github.com/MusaibShaikh/clips/releases). Testers and suggestions are welcome: [open an issue](https://github.com/MusaibShaikh/clips/issues).

## Features

- Text and image history: the last 25 items, plus anything you pin
- Tap an item to paste it
- Copy a picture from apps with no Copy option: tap Share, then **Copy with Clips**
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

1. Download the `.apk` file from the [latest release](https://github.com/MusaibShaikh/clips/releases/latest), open it on your phone and allow the install when Android asks.
2. Open Clips, tap **Open accessibility settings** and turn Clips on.
3. Turn on the Clips accessibility shortcut, or switch on **Show edge handle** in the app.

To update, install the newer file over the old one. Your history is kept.

If Android says the setting is restricted: App info → ⋮ → **Allow restricted settings**.

## Copying pictures

If the app has its own **Copy** or **Copy image** option, use it and Clips saves the picture. If it does not:

1. Open the picture and tap **Share**.
2. Choose **Clips** (labelled **Copy with Clips**). You may need to scroll the list of apps.
3. Wait for **Copied to Clips**.

To paste it, tap the text box where you want it, open Clips and tap the picture. This works only in apps that accept pictures, such as most chat apps.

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
