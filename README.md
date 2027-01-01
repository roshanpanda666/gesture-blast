# Gesture Blast

Run actions on an Android phone with the volume keys. Press both volume keys together twice, and a small dot-matrix widget opens over whatever app is open. Enter a pattern with volume up and down, and its action runs.

Built for a Nothing Phone (2a) with Android 17; the minimum is Android 11. Version 1 has been built and unit-tested, but **not yet tried on a phone**: see [What has been tested](#what-has-been-tested).

This is an independent project. It is not made or endorsed by Nothing, and it uses none of their logos or fonts. The dot-matrix letters and the icon were drawn for this app.

## Setup

1. Build the APK (see [Building](#building)) and install `app/build/outputs/apk/release/app-release.apk`.
2. Open Gesture Blast. The setup screen leads through the rest:
   - **Accessibility service** (needed). If Android says the setting is restricted, which is usual for an app from outside a store, open the app's App info, tap the menu in the top corner, choose **Allow restricted settings**, and try again.
   - **Do Not Disturb access** (optional). Only for the Silent sound mode.
   - **Practice**. Shows what the app sees and runs nothing.

Android 17's Advanced Protection blocks accessibility services that are not declared as accessibility tools. This one is not, so it cannot run while Advanced Protection is on.

## Use

1. Press volume up and volume down **together, twice**. Short presses: let go each time.
2. The widget opens. Enter a pattern with the volume keys. Each press appears as an arrow.
3. As soon as the pattern matches, the action runs and the widget closes.

The widget also closes when no pattern can match any more, 3 seconds after the last press, on a tap outside it, or when you hold both keys.

| Default pattern | Action |
|---|---|
| ▲ ▲ ▲ | Flashlight on or off |
| ▼ ▼ ▼ | Next sound mode: ring, vibrate, silent |
| ▲ ▼ ▲ | Play / pause |
| ▲ ▼ ▼ | Next track |
| ▼ ▲ ▼ | Screenshot |

You can also choose: open an app, set one sound mode, lock the screen, and open battery saver settings. Add, edit, delete and switch presets on the main screen.

A pattern has 2 to 8 steps. Two presets cannot have the same pattern, and no pattern can be the start of another: the shorter one would always run first. Disabled presets count too, so enabling one never causes a conflict. The patterns that start with ▲▲▼, ▼▲▲ or ▼▼▲ are free next to the defaults.

### Timing

| | Limit |
|---|---|
| Between the two keys of one press | 150 ms |
| Longest press of both keys | 450 ms |
| Between the first and the second press of both keys | 500 ms |
| For each step of a pattern | 3 s |

## Ordinary volume presses and the accessibility shortcut

- **While the widget is closed, the app never holds a key back.** Android passes each press on as soon as the app has looked at it, so there is no waiting for a possible second key.
- For this reason the presses that open the widget also reach Android. The volume panel may appear, and the volume may move by a step; the app puts it back a quarter of a second after the widget opens.
- **Holding both volume keys is still Android's accessibility shortcut.** Android looks for it before any accessibility service gets the keys, and a press of both keys longer than 450 ms never counts for the widget.

## Limits

- **Battery saver:** an ordinary app cannot switch it. The action opens the settings screen, and you tap the switch.
- **Silent** turns on Do Not Disturb, because Android ties the two together, and needs Do Not Disturb access. Without it, *Next sound mode* switches between ring and vibrate.
- **Sound on Android 17:** Android 17 ignores sound changes from most apps in the background. Going by its source code, a running accessibility service is allowed to make them. The app checks each change and tells you if Android ignored it.
- The widget cannot open while the screen is off. Android also keeps the volume keys from accessibility services in some other cases, such as silencing an incoming call.
- It works on the lock screen, for anyone who holds the phone. An app opened there normally stays behind the lock until you unlock. Disable presets you do not want there.
- An app that uses the volume keys itself, such as a camera or a reader, also gets the presses that open the widget.
- If you cast to another device, the presses that open the widget may change the volume there, and the app does not put it back.
- A screenshot taken right after opening the widget may show Android's volume panel. The widget itself is removed first.

## Using it with Eye control

The [Eye control](https://github.com/roshanpanda666/interactive-interaction-with-phone-with-eyeball) app also filters volume keys. Android sends every key to every such service, whether or not another one uses it. So while both are on and your eyes move the cursor:

- each short ▼ of a pattern is also a tap where you are looking, which can press something in the app below and close the widget;
- an ordinary press of volume down taps instead of changing the volume, as Eye control intends.

Turn off **Volume down clicks** in Eye control, or stop Eye control, while you use Gesture Blast. The main screen warns you about any other enabled service that can filter keys.

## Privacy

- No internet permission, no analytics, no libraries besides the Kotlin standard library.
- The accessibility service asks for key events only. It requests no screen content and no accessibility events. Android hands it all keys; it returns every key other than the two volume keys at once, and stores none.
- The only permission is `ACCESS_NOTIFICATION_POLICY`, which is the optional Do Not Disturb access.

## Building

Needs a JDK 17 or later (a full JDK, not only a runtime) and the Android SDK with platform 36.

```sh
echo "sdk.dir=$HOME/Android/sdk" > local.properties
export JAVA_HOME=$HOME/Android/jdk
./gradlew testReleaseUnitTest assembleRelease
```

The release build is signed with the local debug key, for installing on your own phone. It is not meant for a store.

### Where things are

| | |
|---|---|
| Both keys together, twice | `core/ChordDetector.kt` |
| Steps, matching and timeouts | `core/PatternSession.kt` |
| The whole behaviour, without Android | `core/BlastEngine.kt` |
| Presets, their rules and how they are saved | `core/Preset.kt`, `core/PresetCodec.kt` |
| Key events, the widget window and the actions | `service/` |
| Screens and dot-matrix drawing | `ui/` |

## What has been tested

Unit tests cover everything in `core/`: the timing limits to the millisecond, lost and cancelled key releases, which keys are consumed (also with random input), matching, preset rules and saving.

Version 1 installs on a Nothing Phone (2a) with Android 17. Not tested there yet: the service, the overlay, each action, putting the volume back, the screens, and how the timing limits feel. Things to check first:

1. Volume up and down with the widget closed, and held down.
2. Opening the widget with music playing: does the volume end where it was?
3. Holding both keys with the accessibility shortcut set up, with the widget closed and open.
4. The sound mode actions, which Android 17 may restrict.
