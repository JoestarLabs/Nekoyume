![App Icon](/app/src/main/res/mipmap-xxhdpi/ic_launcher_round.webp)

# Nekoyume

A modern Android ambient sound and white noise mixer built with Jetpack Compose, Material 3 Expressive, AndroidX Media3, and Hilt.

[![Tests](https://github.com/JoestarLabs/Nekoyume/actions/workflows/ci.yml/badge.svg)](https://github.com/JoestarLabs/Nekoyume/actions/workflows/ci.yml)
[![CodeQL](https://github.com/JoestarLabs/Nekoyume/actions/workflows/codeql.yml/badge.svg)](https://github.com/JoestarLabs/Nekoyume/actions/workflows/codeql.yml)

## What is this?

Nekoyume is a clean, distraction-free ambient sound mixer for sleeping, studying, and deep focus. Layer up to 8 gapless looping sound tracks simultaneously with smooth independent and master volume controls, all backed by a resilient Media3 foreground playback service.

## Features

- Concurrent multi-stream playback (up to 8 simultaneous gapless loops)
- Independent per-track volume, mute, and master volume controls with 30ms smoothing ramps
- Background playback via AndroidX `MediaSessionService` with lock screen and notification controls
- Audio focus ducking/pausing and headphone-disconnect (becoming noisy) handling
- Persistent mix restoration across restarts using Jetpack DataStore
- Material 3 Expressive UI with dynamic color and light/dark themes

## Development

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleRelease
```

1. Clone this repository
2. Open in Android Studio (JDK 17)
3. Build and run on Android 10+ (API 29+)
