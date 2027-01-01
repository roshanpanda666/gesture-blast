# Gesture Blast

Run actions on an Android phone with the volume keys, by moving the phone, or by tapping a rhythm on its back. Press both volume keys together twice, and a tiny dot-matrix widget opens next to the front camera, over whatever app is open. Enter a pattern with volume up and down, make a motion or tap a rhythm, and its action runs. Motions and rhythms can also work without opening the widget first; it then appears by itself while you make them.

Built for a Nothing Phone (2a) with Android 17; the minimum is Android 11. See [What has been tested](#what-has-been-tested).

This is an independent project. It is not made or endorsed by Nothing, and it uses none of their logos or fonts. The dot-matrix letters and the icon were drawn for this app.

## Setup

1. Build the APK (see [Building](#building)) and install `app/build/outputs/apk/release/app-release.apk`.
2. Open Gesture Blast. The setup screen leads through the rest:
   - **Accessibility service** (needed). If Android says the setting is restricted, which is usual for an app from outside a store, open the app's App info, tap the menu in the top corner, choose **Allow restricted settings**, and try again.
   - **Leave the "Gesture Blast shortcut" switch off.** Android's volume key shortcut blocks the widget (see [below](#ordinary-volume-presses-and-the-accessibility-shortcut)). The app warns you if it is on.
   - **Do Not Disturb access** (optional). Only for the Silent sound mode.
   - **Practice**. Shows what the app sees and runs nothing.

Android 17's Advanced Protection blocks accessibility services that are not declared as accessibility tools. This one is not, so it cannot run while Advanced Protection is on.

## Use

1. Press volume up and volume down **together, twice**. Short presses: let go each time.
2. The widget opens. Enter a pattern with the volume keys. Each press appears as a dot: high for up, low for down.
3. As soon as the pattern matches, the action runs and the widget closes.

The widget also closes when no pattern can match any more, 3 seconds after the last press, on a touch anywhere on the screen, or when you hold both keys. After that the keys change the volume again.

The widget is a black pill as high as a status bar icon. It shows one red dot when it opens, then your steps, taps or the strength of your movement, and last the icon of the action, or a red cross if nothing matched. In portrait it sits left of the camera; with the screen turned, below it. The practice screen shows the same in full size.

| Default pattern | Action |
|---|---|
| ▲ ▲ ▲ | Flashlight on or off |
| ▼ ▼ ▼ | Next sound mode: ring, vibrate, silent |
| ▲ ▼ ▲ | Play / pause |
| ▲ ▼ ▼ | Next track |
| ▼ ▲ ▼ | Screenshot |

You can also choose: open an app, set one sound mode, lock the screen, and open battery saver settings. Add, edit, delete and switch presets on the main screen.

A pattern has 2 to 8 steps. Two presets cannot have the same pattern, and no pattern can be the start of another: the shorter one would always run first. Disabled presets count too, so enabling one never causes a conflict. The patterns that start with ▲▲▼, ▼▲▲ or ▼▼▲ are free next to the defaults.

### Motions

Add a preset and choose one of these as its gesture:

| Motion | How |
|---|---|
| Shake twice | Fast there and back, in any direction: three or more a second |
| Chop twice | Two separate chops with your forearm, slower than a shake: about two a second |
| Twist twice | Turn your wrist and back, like a key in a lock |
| My own movement | Record a movement in any direction by making it three times |

- **Works any time** decides whether a motion works whenever the screen is on, or only while the widget is open. It starts on for the built-in motions, and off for your own, which are easier to make by accident.
- For your own movement, hold the phone still before and after, and hold it the way you held it while recording. A movement takes up to 2.5 seconds.
- The app refuses a motion that another preset has, a recording that is too much like another one, and a recording that is really a shake, chop or twist.
- The app reacts to a shake or twist after about a second if you keep going, or a third of a second after you stop. A chop always counts when you stop.
- While you make a shake, chop or twist that works any time, the widget shows its strength live. A recorded movement can only be told from ordinary handling when it is over, so the widget appears at its end.
- The practice screen shows what the app recognises, and sets how much effort shake, chop and twist take.
- If it mixes up your shake, chop and twist, use **Teach my motions** on the practice screen. You make each one three times, and the app then goes by yours.

### Taps on the back

Choose **Taps on the back** as the gesture of a preset, and record a rhythm such as `-- --- --` or `--- -- --- -`:

1. Hold the phone as you usually do and tap its back with a finger. The screen shows each tap.
2. Make a clear pause between groups. Only the number of taps in each group counts, not how fast you tap.
3. Wait a second, then tap the same rhythm again. It is saved when both agree.

- A rhythm has 3 to 12 taps. Longer ones with two or more groups are safer: three even taps can happen by accident.
- **Works any time** starts off. With it on, the widget appears from the second tap and shows the rhythm so far.
- The action runs about half a second after the last tap, or a second if a longer preset could still follow.
- Touching the screen cancels a rhythm, so that typing is not taken for tapping. So do the volume keys, and moving the phone about.
- If soft taps are missed, set the sensitivity on the practice screen to High.

### Rose macros

If the separate Rose Voice app is installed and accepts this app, an action can be one of its macros, such as sending your location to a contact. Rose Voice does the talking; Gesture Blast still has no internet permission. Rose may ask for a fingerprint first.

A macro that sends, calls or deletes something waits 3 seconds before it runs: the phone vibrates, and three red dots beside the icon count down. Touch the screen to stop it.

### Safety

- **Pocket guard:** motions and taps are ignored while something covers the proximity sensor beside the earpiece, and for a moment after. An open widget still gets them, and the volume keys always work. Switch the guard off on the practice screen if your phone's sensor is unreliable.
- **Lock screen:** each preset has the switch **Works on the lock screen**. It starts off for macros that send, call or delete something, and on for everything else.
- **Pause:** the switch at the top of the main screen, or the **Gestures** tile in Quick Settings, turns every gesture off and on. The volume keys are then left alone. Pausing also stops an action that is counting down.
- **History:** the clock on the main screen lists the last 50 actions with their time and gesture, and whether you stopped them or they failed at once. Touch one to change its gesture. For a Rose macro it tells only that Rose Voice got it.

### Timing

| | Limit |
|---|---|
| Between the two keys of one press | 150 ms |
| Longest press of both keys | 450 ms |
| Between the first and the second press of both keys | 500 ms |
| For each step of a pattern | 3 s |
| Pause that ends a rhythm of taps | 1 s |

## Ordinary volume presses and the accessibility shortcut

- **While the widget is closed, the app never holds a key back.** Android passes each press on as soon as the app has looked at it, so there is no waiting for a possible second key.
- For this reason the presses that open the widget also reach Android. The volume panel may appear, and the volume may move by a step; the app puts it back a quarter of a second after the widget opens.
- **The widget and Android's volume key shortcut cannot be used together.** That shortcut (hold both volume keys) can be set to any accessibility service or feature. While it is set to anything, Android keeps every press of both keys to itself, short ones too, and no app can see them. Android also waits up to 150 ms before each ordinary volume press then.
- To use the widget, clear the shortcut: **Settings > Accessibility**, open the entry that uses it, tap its shortcut, and turn off the volume keys. Other ways to start a feature, such as the accessibility button, are not affected.
- With no shortcut set, holding both keys does what Android does without this app: the volume keeps moving.

## Limits

- **Battery saver:** an ordinary app cannot switch it. The action opens the settings screen, and you tap the switch.
- **Silent** turns on Do Not Disturb, because Android ties the two together, and needs Do Not Disturb access. Without it, *Next sound mode* switches between ring and vibrate.
- **Sound on Android 17:** Android 17 ignores sound changes from most apps in the background. Going by its source code, a running accessibility service is allowed to make them. The app checks each change and tells you if Android ignored it.
- Motions and taps work only while the screen is on. Those that work any time keep their sensors running then, which uses some battery; taps need 200 readings a second. With none of them, the sensors run only while the widget is open.
- Lively use of the phone, such as running with it in your hand, may look like a motion or a tap. Lower the sensitivity, or turn off **Works any time**.
- The widget cannot open while the screen is off. Android also keeps the volume keys from accessibility services in some other cases, such as silencing an incoming call.
- It works on the lock screen, for anyone who holds the phone. An app opened there normally stays behind the lock until you unlock. Switch off **Works on the lock screen** for presets you do not want there.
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
- The motion sensors are read only for the gestures, and nothing is kept apart from the movements and rhythms you record. They stay on the phone, and so does the history of the last 50 actions. The last 20 movements and the last half minute of the accelerometer are held in memory for troubleshooting, where only adb can read them.
- For rhythms that work any time, one invisible pixel on the screen tells the app that the screen was touched. Android does not tell it where.
- The permissions are `ACCESS_NOTIFICATION_POLICY`, which is the optional Do Not Disturb access, and `RUN_MACRO` of the Rose Voice app, which does nothing unless that app is installed and lists this app's certificate.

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
| Shake, chop, twist and recorded movements | `core/Motion.kt`, `core/MotionClassifier.kt` |
| Taps on the back: detecting, rhythms, recording | `core/Taps.kt` |
| Presets, their rules and how they are saved | `core/Preset.kt`, `core/PresetCodec.kt` |
| Pocket guard and history | `core/PocketGuard.kt`, `core/History.kt` |
| Key events, the widget window and the actions | `service/` |
| Dot-matrix letters and icons | `core/DotFont.kt`, `core/DotIcons.kt` |
| Screens | `ui/` |

## What has been tested

Unit tests cover everything in `core/`: the timing limits to the millisecond, lost and cancelled key releases, which keys are consumed (also with random input), matching, preset rules and saving. Motions and taps are tested with computed signals. The limits for motions come from measurements of real movements on the phone; those for taps are estimates.

On a Nothing Phone (2a) with Android 17:

- By hand: shake, chop and twist were told apart, and each ran its own preset (1.5); a recorded rhythm of taps opened an app (1.6).
- Version 1.1, with key presses from a virtual key device: opening the widget, the timeout, screenshot, next sound mode (ring and vibrate), putting the volume back, and ordinary volume presses.
- Version 1.0 only, the same way: flashlight, play / pause, a pattern that matches nothing, and a tap outside.

Not tested on a phone yet: Rose macros, set one sound mode, Silent, lock screen, battery saver settings, the lock screen, and the warning about the volume key shortcut.
