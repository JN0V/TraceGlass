# TraceGlass

[![CI](https://github.com/JN0V/TraceGlass/actions/workflows/ci.yml/badge.svg)](https://github.com/JN0V/TraceGlass/actions/workflows/ci.yml)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL%203.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-31%2B-green.svg)](https://developer.android.com/about/versions/12)

A free, open-source Android app that overlays a semi-transparent reference image on the live camera feed, enabling users to trace drawings on paper in augmented reality.

**100% offline. No ads. No trackers. No accounts.**

## Features

- **Live camera overlay** — Import any image and display it semi-transparently over the camera feed
- **ArUco marker tracking** — 4 markers at paper corners for automatic overlay positioning
- **Perspective correction** — Homography-based transform corrects for phone tilt angles
- **Progressive degradation** — Graceful fallback from 4→3→2→1→0 visible markers
- **Opacity control** — Adjustable vertical slider with real-time preview
- **Visual modes** — Color tint filters (Red, Green, Blue, Grayscale) and inverted transparency
- **Drag & pinch** — Reposition and resize the overlay with gestures
- **Overlay lock + viewport zoom** — Lock overlay position, then zoom/pan the viewport
- **Timelapse capture** — Periodic snapshot → H.264 MP4 compilation → Gallery export/share
- **Session persistence** — Auto-save/restore via DataStore (survives app restart)
- **Flashlight toggle** — Built-in torch control for low-light tracing
- **Break reminders** — Configurable timer with notification tone
- **Onboarding** — 3-page carousel + interactive camera walkthrough + setup guides

## Install

On a phone with Android 12 or later:

1. Download [TraceGlass.apk](https://github.com/JN0V/TraceGlass/releases/latest/download/TraceGlass.apk), the latest [release](https://github.com/JN0V/TraceGlass/releases).
2. Open the downloaded file. The first time, Android asks to allow your browser to install apps: allow it.
3. Tap **Install**.

A newer version installs the same way, over the old one: your settings stay.

### Latest debug build

No Android tooling needed either: every push to `main` also publishes a debug APK, the code as it is on `main`, ahead of the latest release.

1. Open the [Actions tab](https://github.com/JN0V/TraceGlass/actions/workflows/ci.yml), pick the latest passing run on `main`.
2. Download the `traceglass-debug-apk` artifact (kept 7 days) and unzip it to get `app-debug.apk`.
3. Copy `app-debug.apk` to your phone, open the file and tap Install (allow installs from unknown sources if asked), or run `adb install app-debug.apk`.

## Build

```bash
# Debug build
./gradlew assembleDebug

# Run unit tests
./gradlew test

# Run lint
./gradlew lint

# Install the debug build on a connected device
adb install app/build/outputs/apk/debug/app-debug.apk
```

**Requirements:**
- JDK 17+
- Android SDK (API 36, Build Tools 34.0.0)

## Architecture

MVVM with Jetpack Compose, CameraX, and Koin DI. The project is organized into 9 focused modules:

| Module | Responsibility |
|--------|---------------|
| `:app` | Application entry point, navigation, DI wiring |
| `:core:camera` | CameraX preview, zoom, flashlight control |
| `:core:cv` | OpenCV JNI wrapper (ArUco marker detection) |
| `:core:overlay` | Homography solver, tracking, perspective correction |
| `:core:session` | Session & settings persistence with DataStore |
| `:core:timelapse` | Timelapse interfaces (storage, compiler, exporter) |
| `:feature:tracing` | Main tracing screen, ViewModel, UI components |
| `:feature:onboarding` | First-launch onboarding flow & setup guides |
| `:feature:timelapse` | Timelapse implementations (MediaCodec, MediaStore) |

See the [Documentation](#documentation) section below for detailed references.

## Tech Stack

- **Language:** Kotlin
- **UI:** Jetpack Compose + Material 3
- **Camera:** CameraX
- **DI:** Koin
- **Image loading:** Coil
- **State management:** StateFlow + MVVM
- **Min SDK:** 31 (Android 12)
- **Target SDK:** 36

## Roadmap

- [x] **Epic 1** — Project foundation, CI, camera feed, flashlight
- [x] **Epic 2** — Image overlay, opacity, visual modes, gestures, sessions
- [x] **Epic 3** — Fiducial marker tracking (OpenCV)
- [x] **Epic 4** — Time-lapse capture & sharing
- [x] **Epic 5** — Session persistence
- [x] **Epic 6** — Onboarding & setup guides
- [x] **Epic 7** — Settings & comfort features
- [x] **Epic 8** — Advanced tracking & perspective correction
- [x] **Epic 9** — Robustness & code health

## Documentation

**Reference docs** — [docs/index.md](docs/index.md)

| Document | Content |
|----------|---------|
| [Project Overview](docs/project-overview.md) | Features, tech stack, target devices |
| [Architecture](docs/architecture.md) | Module design, data flows, algorithms, DI graph |
| [Source Tree](docs/source-tree-analysis.md) | Annotated directory structure |
| [Component Inventory](docs/component-inventory.md) | All interfaces, classes, ViewModels, composables |
| [Development Guide](docs/development-guide.md) | Build, test, CI/CD, known gotchas |

**Planning artifacts:**

- [Product Requirements](_bmad-output/planning-artifacts/prd.md)
- [Architecture Decisions](_bmad-output/planning-artifacts/architecture.md)
- [UX Design Specification](_bmad-output/planning-artifacts/ux-design-specification.md)
- [Epics & Stories](_bmad-output/planning-artifacts/epics.md)

## License

This project is licensed under the [GNU General Public License v3.0](LICENSE).

Copyright (C) 2026 JN0V
