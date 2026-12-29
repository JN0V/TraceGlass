# TraceGlass — Architecture Reference

> Generated: 2026-02-21 | Source: Deep scan of all modules

## 1. High-Level Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                        app (shell)                              │
│  MainActivity → NavHost (7 routes) ← TraceGlassApp (7 Koin)    │
└────────┬──────────────────┬──────────────────┬──────────────────┘
         │                  │                  │
┌────────▼────────┐ ┌──────▼───────┐ ┌────────▼────────┐
│ feature:tracing │ │ feature:     │ │ feature:        │
│  TracingVM      │ │ onboarding   │ │ timelapse       │
│  TracingScreen  │ │ 3 ViewModels │ │ 4 impls         │
│  FrameAnalyzer  │ │ 5 Screens    │ │ (codec,export)  │
└──┬──┬──┬──┬──┬──┘ └──┬──┬───────┘ └──┬──┬───────────┘
   │  │  │  │  │        │  │            │  │
┌──▼──▼──┘  │  │    ┌───▼──▼───┐    ┌───▼──▼───┐
│core:camera│  │    │core:     │    │core:     │
│CameraXMgr │  │    │session   │    │timelapse │
│Flashlight │  │    │DataStore │    │interfaces│
└───────────┘  │    └──────────┘    └──────────┘
           ┌───▼───────┐
           │core:overlay│
           │HomographyH │◄── core:cv
           │Transform   │    MarkerDetector
           │Tracking    │    OpenCV JNI
           └────────────┘
```

`feature:update` stands apart: it depends on no other module, and `app` alone uses it.

**Architecture Pattern**: MVVM + Clean Architecture (interface-based DI)

**Key Principles**:
- Core modules expose **interfaces**, feature modules consume them
- Single `CameraXManager` provides both `CameraManager` and `FlashlightController`
- `core:timelapse` contains only interfaces; `feature:timelapse` provides implementations
- All DI via Koin module definitions; no `@Inject` annotations

## 2. Dependency Injection Graph

```kotlin
// app/TraceGlassApp.kt — Module registration order
startKoin {
    modules(cameraModule, cvModule, sessionModule,
            onboardingModule, tracingModule, timelapseModule,
            updateModule(installed))
}
```

| Module | Bindings | Scope |
|--------|----------|-------|
| `cameraModule` | `CameraXManager → CameraManager + FlashlightController` | singleton |
| `cvModule` | `OpenCvMarkerDetector → MarkerDetector` | singleton |
| `sessionModule` | `DataStoreSessionRepository → SessionRepository` | singleton |
| | `DataStoreSettingsRepository → SettingsRepository` | singleton |
| `onboardingModule` | `DataStoreOnboardingRepository → OnboardingRepository` | singleton |
| | `WalkthroughAnalyzer` | singleton |
| | `OnboardingViewModel, WalkthroughViewModel, SetupGuideViewModel` | viewModel |
| `tracingModule` | `OverlayTransformCalculator` | singleton |
| | `FrameAnalyzer` | **factory** (new per request) |
| | `TimelapseOperations` | singleton |
| | `TracingViewModel` (7 deps), `SettingsViewModel` | viewModel |
| `timelapseModule` | `FileSnapshotStorage → SnapshotStorage` | singleton |
| | `MediaCodecCompiler → TimelapseCompiler` | singleton |
| | `MediaStoreVideoExporter → VideoExporter` | singleton |
| | `IntentVideoSharer → VideoSharer` | singleton |
| `updateModule` | `DataStoreUpdateRepository → UpdateRepository` | singleton |
| | `GitHubLatestReleaseSource → LatestReleaseSource` | singleton |
| | `UpdateChecker` | singleton |
| | `UpdateViewModel` | viewModel |

**Notable**: `FrameAnalyzer` is a **factory** (new instance per request) because it holds mutable state (`latestResult`, `snapshotCallback`).

## 3. Data Flow — Camera Frame to Screen Render

```
Camera Sensor
    │
    ▼
CameraX ImageAnalysis (1280×720, STRATEGY_KEEP_ONLY_LATEST)
    │  runs on: analysisExecutor (single-threaded)
    ▼
FrameAnalyzer.analyze(ImageProxy)
    │  extracts Y-plane buffer + rowStride
    ▼
MarkerDetector.detect(buffer, w, h, rowStride, rotation)
    │  JNI → OpenCV ArUco DICT_4X4_50
    │  returns: MarkerResult(markers[], detectionTimeMs, frameW, frameH)
    ▼
FrameAnalyzer.latestResult (StateFlow<MarkerResult>)
    │  collected on: viewModelScope
    ▼
TracingViewModel.onMarkerResultReceived(result)
    │  1. TrackingStateManager.onMarkerResult() → TrackingStatus
    │  2. OverlayTransformCalculator.computeSmoothed() → OverlayTransform
    │  3. updateOverlayFromCombined() → renderMatrix: FloatArray(9)
    ▼
TracingScreen (Compose)
    │  drawWithContent { canvas.nativeCanvas.concat(Matrix(renderMatrix)) }
    ▼
Screen pixels
```

Section 4, the overlay transform pipeline, is on its own page: [Overlay Transform Pipeline](architecture-overlay.md).

Sections 5 to 7 are on their own page: [Persistence, Camera, Native/JNI Architecture](architecture-platform.md).

## 8. Navigation Architecture

**Single-Activity** with Jetpack Compose `NavHost`:

```
                    ┌──────────────────────────┐
                    │     Start Destination     │
                    │  (onboarding or tracing)  │
                    └──────────┬───────────────┘
                               │
        ┌──────────────────────┼──────────────────────┐
        │                      │                      │
   onboarding            walkthrough              tracing
   (3-page pager)     (camera + markers)      (main screen)
        │                      │                 │    │    │
        ▼                      ▼              settings │ about
   walkthrough              tracing          setup-guide │
                                           onboarding-reopen
```

**Start destination logic**:
- First launch → `onboarding`
- Subsequent → `tracing`
- Determined by `OnboardingRepository.isOnboardingCompleted` (DataStore)
- Loading spinner shown while DataStore initializes (no `runBlocking`)

## 9. Timelapse Pipeline

```
TimelapseSession (state machine: IDLE→RECORDING→PAUSED)
    │  periodic onCapture(index) every 5s
    ▼
FrameAnalyzer.snapshotCallback (one-shot, AtomicReference)
    │  captures camera frame + overlay as JPEG
    ▼
FileSnapshotStorage.saveSnapshot(jpegBytes, index)
    │  writes to filesDir/timelapse/snapshot_NNNN.jpg
    ▼
MediaCodecCompiler.compile(files, outputFile, fps=10)
    │  H.264 encoding via MediaCodec + MediaMuxer
    │  16-aligned resolution, 4Mbps, skips corrupt frames
    ▼
MediaStoreVideoExporter.exportToGallery(videoFile, displayName)
    │  Movies/TraceGlass/ via MediaStore, IS_PENDING atomic write
    ▼
IntentVideoSharer.shareVideo(uri)
    │  ACTION_SEND, video/mp4, chooser dialog
```

## 9b. Update Offer

```
MainActivity, on ON_START (start, and each return to the screen)
    │  UpdateViewModel.onAppShown()
    ▼
UpdateChecker.versionToOffer()
    │  no released version (debug, 0.1.0-dev), or "Later" within 7 days → nothing asked
    │  asked within 24 h → the kept answer; else GitHubLatestReleaseSource, 30 s at most
    │  any answer counts for the day: a refusal, or one longer than 1 MB or unreadable, offers nothing
    │  no answer (no network, not in time) is silent and not kept: asked again the next time
    │  a kept time in the future is ignored
    ▼
UpdateUiState.offeredVersion → UpdateBanner, where app/UpdateOffer.kt lets it show
```

**Where the banner shows** (`UpdateOffer.kt`): on the tracing screen while it is empty (camera allowed, no picture, no session, none waiting to be resumed), and in Settings unless a session runs. Settings opens only from a tracing screen that holds a picture, never from the empty screen. Someone who resumes the same picture at each start sees the offer there only, if they open Settings. Someone who never presses "Stop" is not told before they do.

Section 10 is on its own page: [Testing Architecture](architecture-testing.md).

Sections 11 and 12 are on their own page: [Build Architecture, Security Measures](architecture-build.md).
