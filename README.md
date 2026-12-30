# Pulse Vault

A one-button rhythm platformer for Android. A small cell runs through five vaults at 120 BPM, and every jump is written into the music: tap when the track plays its pickup and you clear the obstacle.

This is the native Android edition of the web game from [ds4cc.com/magga](https://ds4cc.com/magga). The levels, the artwork and all of the music are original. Every sound is synthesised in code when a track loads, so the app ships with no audio files and the whole game is about 100 KB.

![Title](docs/title.png)

## Install

Download `pulse-vault-1.0.1.apk` from the [latest release](../../releases/latest), open it on an Android phone or tablet, and allow installs from your browser or file manager when Android asks. It needs Android 7.0 or newer, no account, no network and no permissions beyond vibration.

## How to play

- Tap anywhere to jump. That is the only control.
- Each signal is a track. Obstacles sit on the beat, and the music plays a short pickup note just before each one. Leave the ground on the pickup.
- A jump that leaves on the pickup opens a ring around the cell, and the result screen tells you how many of your jumps were on the pulse.
- **Practice** plants a flag at the start of every phrase, restarts you from the last flag, and marks every take-off pad on the floor. Medals are earned with practice off.
- Each signal has two medals: ◆ Secured for clearing it, and ★ Flawless for clearing it on the first attempt of a run.
- **Open Channel** is the endless mode. It is composed differently every time and gets harder the longer you hold on.

| | |
|---|---|
| ![Signals](docs/select.png) | ![Violet Current](docs/play.png) |
| ![Practice](docs/practice.png) | ![Result](docs/result.png) |

## The five signals

Amber Signal, Glass Circuit, Violet Current, Blue Hour and Last Transmission, in rising order of difficulty. Each has its own key, colour, melody and level, built from a shared vocabulary of twelve phrases. Later signals use the denser phrases and leave shorter timing windows.

## Settings

Music and effects volume, vibration, and an audio sync slider for Bluetooth headphones or a phone whose speaker runs late. Progress is stored on the device and can be reset from the same screen.

## iPhone and iPad

The same game runs on iOS 16 and newer from `ios/`. `ios/web/build.sh` compiles the Android app's own Kotlin to
JavaScript, with a small stand-in for the parts of Android it uses, and a small Swift app shows the result.
It is not on the App Store. Install the `.ipa` with [SideStore](https://sidestore.io), AltStore or Sideloadly, which
sign it with your own Apple ID. With a free Apple ID the signature lasts 7 days, and SideStore and AltStore renew it.

The `iOS` workflow builds the `.ipa` on a GitHub Mac (artifact `pulse-vault-ipa`), checks it and plays the game in an iPhone
simulator. It has not been tried on a physical iPhone yet.

## Building

The project is plain Kotlin with no runtime dependencies.

```
./gradlew testDebugUnitTest     # physics, level solver, synth and screenshot tests
./gradlew assembleDebug         # debug APK
./gradlew assembleRelease       # release APK
```

It needs JDK 21 and the Android SDK (platform 35). The tests include a solver that proves every phrase of every signal can be cleared, and they render each screen to `app/build/screens/`.

A release build is signed when a `signing.properties` file sits in the project root (it is git-ignored) with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`, or when the matching `PULSE_VAULT_STORE_FILE`, `PULSE_VAULT_STORE_PASSWORD`, `PULSE_VAULT_KEY_ALIAS` and `PULSE_VAULT_KEY_PASSWORD` environment variables are set. Without them the release APK is left unsigned.

## How it is put together

- `core/` is the game itself: fixed 120 Hz physics, the phrase vocabulary, the five levels and the endless generator.
- `synth/` composes and renders each track, drums and effects included, from a handful of oscillators and filters.
- `audio/` streams the music and uses the audio clock to keep the run and the track together.
- `game/` holds the screens, input and scoring, and `render/` draws everything on a canvas.
