# PT-Baby Controller (Android)

A lightweight Android app built for the **PT-BABY** baby swing cradle (`JieLi BR22 / AC693N` dual-endpoint Bluetooth module).

## Why This App Exists

Live Bluetooth inspection showed that **neither** endpoint on the swing supports uploading/replacing built-in lullaby files inside the cradle's flash memory over Bluetooth:

- **`PT-BABY`** (`D3:0F:34:9E:99:D7`, Classic BT): exposes only `A2DP Sink` (SBC audio), `AVRCP Target/Controller`, and `JL_SPP` (no OBEX/FTP/mass-storage).
- **`PT-BABY app`** (`D3:0F:34:4C:74:83`, BLE): exposes only 1 primary service (`03b80e5a-ede8-4b33-a751-6ce34ec4c700`) with 3 UART/MIDI-style characteristics (`7772e5db-...`, `49535343-8841-...`, `49535343-4c8a-...`).

Instead of modifying flash firmware, this app replaces YouTube/ad-heavy streaming with a dedicated, offline-first lullaby player routed straight to **`PT-BABY`** plus a live BLE inspector/preset controller for **`PT-BABY app`**.

## Features

### 1. Lullaby Player (Tab 1)
- Import individual audio files (`MP3`, `M4A`, `WAV`, `OGG`, `FLAC`, `AAC`, `OPUS`) or an entire folder via Android Storage Access Framework (persisted across app restarts).
- Background playback with lock-screen & notification media controls (`Media3 ExoPlayer` + `MediaSessionService`).
- Loop All / Loop One / Shuffle controls.
- **Bluetooth audio routing indicator** showing whether **`PT-BABY`** is connected as the active A2DP speaker, with a one-tap shortcut to Bluetooth settings.
- **Sleep timer** (10 / 15 / 30 / 45 / 60 min) with **gentle volume fade-out** (Off / 30s / 60s / 120s).
- **Baby-safe soft volume cap** (optional 70% ceiling).

### 2. PT-BABY BLE Control & Inspector (Tab 2)
- Connects to **`PT-BABY app`** (`D3:0F:34:4C:74:83` or any matching `03b80e5a-...` BLE device).
- Automatically subscribes to notifications on both `7772e5db-3868-4112-a1a9-f2669d106bf3` and `49535343-8841-43f4-a8d4-ecbe34729bb3`.
- Displays a live timestamped hex/ASCII packet log.
- Lets you test raw hex packets and **save verified commands as labeled quick-action buttons** (no guessed/unverified motor commands are hardcoded).
- Includes an inline guide for capturing exact button commands using Android's Bluetooth HCI snoop log.

## Build & Deploy APK via GitHub Actions

This repo includes [`.github/workflows/android-build.yml`](.github/workflows/android-build.yml), which builds the APK automatically on GitHub's runners using JDK 17 and Gradle 8.10.2 (no local Android Studio or `gradle-wrapper.jar` required).

### Setup Steps
```bash
git init
git add .
git commit -m "Initial PT-Baby Controller Android app"
git branch -M main
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main
```

### Getting Your APK
- **Every push to `main`/`master`:** Go to your repo's **Actions** tab → latest workflow run → download artifact **`pt-baby-controller-debug-apk`**.
- **GitHub Release (direct phone download):**
  - Either run the workflow manually (**Actions → Build & Release Android APK → Run workflow**, check **Publish a GitHub Release with the built APK**), **or**
  - Push a version tag:
    ```bash
    git tag v1.0.0
    git push origin v1.0.0
    ```
  - Then download `PT-Baby-Controller.apk` from the **Releases** page directly on your Android phone and install it.

## Tech Stack
- Kotlin 2.0.21, Jetpack Compose (BOM `2024.12.01`), Material 3
- AndroidX Media3 (`1.5.1`) — ExoPlayer & MediaSessionService
- Android SDK `35` (`minSdk 26`, Android 8.0+)
