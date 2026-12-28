# Barcode Scanner

A lightweight Android barcode scanner app: open the camera and scan, confirm the result before it goes into the list. Supports 1D/QR dual modes, out-of-frame filtering, a scan beep, plus gallery recognition, torch, bulk copy and export.

> **Note**: this version was developed for the author's own work needs — features follow personal use. If you need something different, feel free to take the source code (MIT) and adapt it.

[中文 README](README.md)

## Features

- **Live camera scanning**: camera opens on launch, point at a barcode and it auto-detects, with a "beep" on success
- **1D / 2D dual modes**: the scan frame changes shape with the mode
  - 1D mode: horizontal scan frame, for product barcodes
  - QR mode: square scan frame, for QR codes
- **Multi-barcode selection**: when several barcodes appear in the frame, a dialog lists all detected values — pick the one you want
- **Confirm before saving**: after recognition, a dialog shows the result; tap "Add" to add it to the list, or "Cancel" to discard
- **Result list with per-item delete**: every scan appends a row; tap the ✕ on any row to delete just that item
- **Copy all / Clear / Save**: one-tap copy of everything, clear to rescan, or export as a txt file to `Downloads/BarcodeScanner`
- **Gallery recognition**: pick a photo of a barcode from the gallery and recognize it (multi-barcode selection supported)
- **Torch**: one-tap fill light in dim environments

## Installation

1. Download [`app-debug.apk`](https://github.com/Jupiter1028/barcode-scanner/releases/latest) from the latest [Release](https://github.com/Jupiter1028/barcode-scanner/releases)
2. Transfer it to your phone (WeChat / QQ / USB cable all work), tap to install
3. If the system blocks installation: Settings → allow installing apps from unknown sources → allow
4. Open the app and grant camera permission

> This APK is a debug-signed build without code shrinking — larger file size, but fully functional; mainstream phones in China install it directly.

## Build from source

### Cloud build (recommended)

Pushing to the `main` branch automatically triggers a GitHub Actions build. The result is:

- Uploaded as a build artifact (downloadable from the Actions page)
- Committed to `build/app-debug.apk` on the `apk` branch

### Local build

Requires JDK 17 and Android SDK (platform 34, build-tools 34):

```bash
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk
```

## Project structure

```
barcode-scanner/
├── app/
│   ├── build.gradle.kts          # App module build & dependencies
│   └── src/main/
│       ├── AndroidManifest.xml   # Permissions & activity declaration
│       ├── java/com/jupiter/barcodescanner/
│       │   ├── MainActivity.kt   # UI & scanning logic
│       │   └── ResultAdapter.kt  # Result list adapter with delete
│       └── res/
│           ├── drawable/         # Scan frames, torch & gallery icons
│           ├── layout/           # Main layout & result row layout
│           └── values/          # App name & theme
├── build.gradle.kts             # Root project plugin versions
├── settings.gradle.kts
└── .github/workflows/build-apk.yml  # GitHub Actions cloud build
```

## Tech stack

| Component | Description |
| --- | --- |
| Language | Kotlin, JVM 17 |
| Camera | Jetpack CameraX (Preview + ImageAnalysis) |
| Recognition engine | Google ML Kit Barcode Scanning (built-in model, works offline) |
| UI | ConstraintLayout + Material Components |

## Permissions

| Permission | Purpose |
| --- | --- |
| `CAMERA` | Live camera scanning, used only while scanning |

No data is collected or uploaded; recognition runs entirely on-device, and results stay on your phone.

## FAQ

- **"App is risky" warning at install**: this APK is not published on a store; the debug signature is normal — proceed past the warning.
- **No beep**: make sure media volume is not muted; the beep uses the system media stream.
- **Scan frame shape**: tap the "1D / QR" button in the top bar to switch modes; the frame becomes a horizontal bar or a square accordingly.
- **Multi-barcode dialog always appears**: expected behavior — it lets you pick the one you want; tapping a value adds it to the list.

## License

MIT License — free to use and modify.
