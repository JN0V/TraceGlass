# TraceGlass

[![CI](https://github.com/JN0V/TraceGlass/actions/workflows/ci.yml/badge.svg)](https://github.com/JN0V/TraceGlass/actions/workflows/ci.yml)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL%203.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-31%2B-green.svg)](https://developer.android.com/about/versions/12)

A free, open-source Android app that overlays a semi-transparent reference image on the live camera feed, enabling users to trace drawings on paper in augmented reality.

**Works offline. No ads. No trackers. No accounts.** The app makes one network call: it asks GitHub whether a newer version is out ([what it asks, and when](#network-use)).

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
- **Update offer** — Says when a newer version is out, never during a drawing

## Network use

Everything works without a network, and the app sends your pictures nowhere. It makes one network call, to offer its own updates:

- **What**: `https://api.github.com/repos/JN0V/TraceGlass/releases/latest`, the public page of the latest release.
- **To whom**: GitHub, and no one else. The app trusts no other host.
- **When**: when the app starts or comes back to the screen, at most once a day. Any answer from GitHub counts for the day, even an error or one the app cannot use. Only an ask that got no answer (no network, or nothing complete within 30 seconds) is made again the next time.
- **What GitHub learns**: your IP address, as any site you visit does, and that the request comes from TraceGlass. The app sends no identifier, no phone model, no version and nothing about your use.

When that release is newer and holds `TraceGlass.apk`, a banner offers it:

- **Where**: on the tracing screen while it is empty, and in Settings. Never over the traced picture, nor while a session runs.
- **Download** opens the file's address in your browser. The browser downloads it, then Android asks whether to install it. The app itself installs nothing.
- **Later** offers nothing, and asks nothing, for seven days.

A debug build, or one made without a release version, never asks.

## Install

On a phone with Android 12 or later:

1. Download [TraceGlass.apk](https://github.com/JN0V/TraceGlass/releases/latest/download/TraceGlass.apk), the latest [release](https://github.com/JN0V/TraceGlass/releases/latest).
2. Open the downloaded file. The first time, Android asks to allow your browser to install apps: allow it.
3. Tap **Install**.

A newer version installs the same way, over the old one: your settings stay.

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

MVVM with Jetpack Compose, CameraX, and Koin DI. The project is organized into 10 focused modules:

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
| `:feature:update` | Asks GitHub for a newer version, and the banner that offers it |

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
