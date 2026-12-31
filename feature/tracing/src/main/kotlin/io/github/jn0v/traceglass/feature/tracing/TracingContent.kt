package io.github.jn0v.traceglass.feature.tracing

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.util.Log
import android.view.WindowManager
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.tooling.preview.Preview
import coil3.compose.rememberAsyncImagePainter
import io.github.jn0v.traceglass.core.camera.CameraManager
import io.github.jn0v.traceglass.core.overlay.MatrixUtils
import io.github.jn0v.traceglass.feature.tracing.components.ExpandableMenu
import io.github.jn0v.traceglass.feature.tracing.components.ExpandableMenuItem
import io.github.jn0v.traceglass.feature.tracing.components.LockButton
import io.github.jn0v.traceglass.feature.tracing.components.OpacityFab
import io.github.jn0v.traceglass.feature.tracing.components.TrackingIndicator
import io.github.jn0v.traceglass.feature.tracing.components.VisualModeControls

@Composable
internal fun TracingContent(
    cameraManager: CameraManager,
    frameAnalyzer: FrameAnalyzer?,
    isTorchOn: Boolean,
    hasFlashlight: Boolean,
    onToggleTorch: () -> Unit,
    overlayImageUri: Uri?,
    overlayOpacity: Float,
    isOpacitySliderVisible: Boolean,
    onToggleOpacitySlider: () -> Unit,
    onOpacityChanged: (Float) -> Unit,
    colorTint: ColorTint,
    isInvertedMode: Boolean,
    onColorTintChanged: (ColorTint) -> Unit,
    onToggleInvertedMode: () -> Unit,
    renderMatrixState: State<FloatArray?>,
    onOverlayGesture: (centroid: Offset, pan: Offset, zoom: Float, rotation: Float) -> Unit,
    onSetViewDimensions: (Float, Float) -> Unit,
    isSessionActive: Boolean,
    keepScreenOn: Boolean,
    areControlsVisible: Boolean,
    onToggleSession: () -> Unit,
    onToggleControlsVisibility: () -> Unit,
    trackingState: TrackingState,
    previousTrackingState: TrackingState = TrackingState.INACTIVE,
    showBreakReminder: Boolean,
    audioFeedbackEnabled: Boolean,
    onBreakReminderDismissed: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onPickImage: () -> Unit,
    isOverlayLocked: Boolean = false,
    viewportZoom: Float = 1f,
    viewportPanX: Float = 0f,
    viewportPanY: Float = 0f,
    showUnlockConfirmDialog: Boolean = false,
    onToggleLock: () -> Unit = {},
    onRequestUnlock: () -> Unit = {},
    onConfirmUnlock: () -> Unit = {},
    onDismissUnlockDialog: () -> Unit = {},
    onViewportZoom: (Float) -> Unit = {},
    onViewportPan: (Offset) -> Unit = {},
    showLockSnackbar: Boolean = false,
    onLockSnackbarShown: () -> Unit = {},
    showImageUnreadableMessage: Boolean = false,
    imageUnreadablePicks: Int = 0,
    onImageUnreadableMessageShown: () -> Unit = {},
    isTimelapseRecording: Boolean = false,
    isTimelapsePaused: Boolean = false,
    snapshotCount: Int = 0,
    onStartTimelapse: () -> Unit = {},
    onPauseTimelapse: () -> Unit = {},
    onResumeTimelapse: () -> Unit = {},
    onStopTimelapse: () -> Unit = {},
    isCompiling: Boolean = false,
    compilationProgress: Float = 0f,
    compiledVideoPath: String? = null,
    compilationError: String? = null,
    onCompilationErrorShown: () -> Unit = {},
    onCompilationCompleteShown: () -> Unit = {},
    showPostCompilationDialog: Boolean = false,
    isExporting: Boolean = false,
    exportSuccessMessage: String? = null,
    exportError: String? = null,
    onExportToGallery: () -> Unit = {},
    onShare: () -> Unit = {},
    onDiscard: () -> Unit = {},
    onDismissPostCompilationDialog: () -> Unit = {},
    onExportSuccessShown: () -> Unit = {},
    onExportErrorShown: () -> Unit = {},
    cameraError: String? = null,
    onCameraErrorShown: () -> Unit = {}
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val audioPlayer = remember { AudioFeedbackPlayer(context) }
    DisposableEffect(Unit) {
        onDispose { audioPlayer.release() }
    }

    val breakReminderText = stringResource(R.string.break_reminder_message)
    LaunchedEffect(showBreakReminder) {
        if (showBreakReminder) {
            if (audioFeedbackEnabled) {
                audioPlayer.playBreakReminderTone()
            }
            snackbarHostState.showSnackbar(
                message = breakReminderText,
                duration = SnackbarDuration.Long
            )
            onBreakReminderDismissed()
        }
    }

    // Show snackbar only on explicit lock action (not on session restore)
    val overlayLockedText = stringResource(R.string.overlay_locked_message)
    LaunchedEffect(showLockSnackbar) {
        if (showLockSnackbar) {
            snackbarHostState.showSnackbar(overlayLockedText)
            onLockSnackbarShown()
        }
    }

    val imageUnreadableText = stringResource(R.string.image_unreadable_message)
    // Keyed on the count of unreadable picks, not on the field alone: the field can go
    // true, false and true while the app is stopped, which would not start the effect again.
    LaunchedEffect(imageUnreadablePicks) {
        showImageUnreadableMessageOnce(showImageUnreadableMessage, onImageUnreadableMessageShown) {
            snackbarHostState.showSnackbar(imageUnreadableText)
        }
    }

    val compilationFailedText = compilationError?.let { stringResource(R.string.compilation_failed, it) } ?: ""
    LaunchedEffect(compilationError) {
        if (compilationError != null) {
            snackbarHostState.showSnackbar(compilationFailedText)
            onCompilationErrorShown()
        }
    }

    val exportSuccessText = stringResource(R.string.export_success)
    LaunchedEffect(exportSuccessMessage) {
        if (exportSuccessMessage != null) {
            snackbarHostState.showSnackbar(exportSuccessText)
            onExportSuccessShown()
        }
    }

    val exportFailedText = exportError?.let { stringResource(R.string.export_failed, it) } ?: ""
    LaunchedEffect(exportError) {
        if (exportError != null) {
            snackbarHostState.showSnackbar(exportFailedText)
            onExportErrorShown()
        }
    }

    val cameraErrorText = cameraError?.let { stringResource(R.string.camera_error_message, it) } ?: ""
    LaunchedEffect(cameraError) {
        if (cameraError != null) {
            snackbarHostState.showSnackbar(cameraErrorText)
            onCameraErrorShown()
        }
    }

    LaunchedEffect(trackingState) {
        if (audioFeedbackEnabled) {
            when {
                previousTrackingState == TrackingState.TRACKING && trackingState == TrackingState.LOST ->
                    audioPlayer.playTrackingLostTone()
                previousTrackingState == TrackingState.LOST && trackingState == TrackingState.TRACKING ->
                    audioPlayer.playTrackingGainedTone()
            }
        }
    }

    val window = context.findActivity()?.window
    DisposableEffect(keepScreenOn, lifecycleOwner) {
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Post-compilation dialog: Save to Gallery / Share / Discard
    val exportingDesc = stringResource(R.string.content_desc_exporting)
    if (showPostCompilationDialog) {
        AlertDialog(
            onDismissRequest = onDismissPostCompilationDialog,
            title = { Text(stringResource(R.string.timelapse_dialog_title)) },
            text = {
                if (isExporting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(24.dp)
                                .semantics { contentDescription = exportingDesc }
                        )
                        Text(stringResource(R.string.timelapse_saving))
                    }
                } else {
                    Text(stringResource(R.string.timelapse_dialog_message))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onExportToGallery,
                    enabled = !isExporting
                ) {
                    Text(stringResource(R.string.timelapse_save_to_gallery))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onDiscard,
                        enabled = !isExporting
                    ) {
                        Text(stringResource(R.string.timelapse_discard))
                    }
                    TextButton(
                        onClick = onShare,
                        enabled = !isExporting
                    ) {
                        Text(stringResource(R.string.timelapse_share))
                    }
                }
            }
        )
    }

    // Unlock confirmation dialog (Task 5)
    if (showUnlockConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissUnlockDialog,
            title = { Text(stringResource(R.string.unlock_dialog_title)) },
            text = { Text(stringResource(R.string.unlock_dialog_message)) },
            confirmButton = {
                TextButton(onClick = onConfirmUnlock) {
                    Text(stringResource(R.string.unlock_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissUnlockDialog) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        )
    }

    Box(modifier = Modifier
        .fillMaxSize()
        .onSizeChanged { size ->
            onSetViewDimensions(size.width.toFloat(), size.height.toFloat())
        }
    ) {
        // Viewport container: camera + overlay zoom/pan together (Task 6)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .graphicsLayer {
                    scaleX = viewportZoom
                    scaleY = viewportZoom
                    translationX = viewportPanX
                    translationY = viewportPanY
                }
        ) {
            AndroidView(
                factory = { context ->
                    PreviewView(context).also { previewView ->
                        if (frameAnalyzer == null) {
                            Log.w("TracingContent", "frameAnalyzer is null — marker detection disabled")
                        }
                        cameraManager.bindPreview(lifecycleOwner, previewView.surfaceProvider, frameAnalyzer)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (overlayImageUri != null) {
                val effectiveOpacity = if (isInvertedMode) 1f - overlayOpacity else overlayOpacity
                // Cache objects to avoid per-draw allocations
                val matrixObj = remember { android.graphics.Matrix() }
                val identityValues = remember { MatrixUtils.identity() }
                Image(
                    painter = rememberAsyncImagePainter(model = overlayImageUri),
                    contentDescription = stringResource(R.string.content_desc_overlay_image),
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            drawIntoCanvas { canvas ->
                                // Read State.value here (draw phase only) — no recomposition triggered
                                matrixObj.setValues(renderMatrixState.value ?: identityValues)
                                canvas.nativeCanvas.save()
                                canvas.nativeCanvas.concat(matrixObj)
                                drawContent()
                                canvas.nativeCanvas.restore()
                            }
                        }
                        .alpha(effectiveOpacity),
                    contentScale = ContentScale.Fit,
                    colorFilter = colorTint.toColorFilter()
                )
            }
        }

        // Gesture detection layer — routes to viewport or overlay based on lock state (Task 3)
        if (overlayImageUri != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isOverlayLocked) {
                        detectTransformGestures { centroid, pan, zoom, rotation ->
                            if (isOverlayLocked) {
                                // After lock: gestures control viewport (no rotation for viewport)
                                if (zoom != 1f) onViewportZoom(zoom)
                                onViewportPan(pan)
                            } else {
                                // Before lock: gestures control overlay image positioning
                                onOverlayGesture(centroid, pan, zoom, rotation)
                            }
                        }
                    }
            )
        }

        // TrackingIndicator always visible (AC3: visible even when controls hidden)
        TrackingIndicator(
            trackingState = trackingState,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(16.dp)
        )

        if (areControlsVisible) {
            if (overlayImageUri != null) {
                OpacityFab(
                    opacity = overlayOpacity,
                    isSliderVisible = isOpacitySliderVisible,
                    onToggleSlider = onToggleOpacitySlider,
                    onOpacityChanged = onOpacityChanged,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(16.dp)
                )

                VisualModeControls(
                    colorTint = colorTint,
                    isInvertedMode = isInvertedMode,
                    onColorTintChanged = onColorTintChanged,
                    onToggleInvertedMode = onToggleInvertedMode,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 16.dp, top = 80.dp)
                )

                // Lock button (Task 7) — above session FAB
                LockButton(
                    isLocked = isOverlayLocked,
                    onLockClick = onToggleLock,
                    onUnlockClick = onRequestUnlock,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 84.dp)
                )

                FloatingActionButton(
                    onClick = onToggleSession,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .size(56.dp),
                    containerColor = if (isSessionActive)
                        MaterialTheme.colorScheme.error
                    else
                        MaterialTheme.colorScheme.primary
                ) {
                    Text(stringResource(if (isSessionActive) R.string.session_stop else R.string.session_start))
                }

                // Timelapse controls — only visible when session is active
                if (isSessionActive || isCompiling) {
                    TimelapseControls(
                        isRecording = isTimelapseRecording,
                        isPaused = isTimelapsePaused,
                        snapshotCount = snapshotCount,
                        onStart = onStartTimelapse,
                        onPause = onPauseTimelapse,
                        onResume = onResumeTimelapse,
                        onStop = onStopTimelapse,
                        isCompiling = isCompiling,
                        compilationProgress = compilationProgress,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(16.dp)
                    )
                }

                val settingsLabel = stringResource(R.string.settings_title)
                ExpandableMenu(
                    items = buildList {
                        add(ExpandableMenuItem(
                            icon = Icons.Filled.Settings,
                            label = settingsLabel,
                            onClick = onNavigateToSettings
                        ))
                        if (hasFlashlight) {
                            add(ExpandableMenuItem(
                                icon = if (isTorchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                                label = if (isTorchOn) stringResource(R.string.flashlight_turn_off) else stringResource(R.string.flashlight_turn_on),
                                onClick = onToggleTorch
                            ))
                        }
                        add(ExpandableMenuItem(
                            icon = Icons.Filled.Add,
                            label = stringResource(R.string.pick_reference_image),
                            onClick = onPickImage
                        ))
                    },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .padding(16.dp)
                )
            } else {
                FloatingActionButton(
                    onClick = onPickImage,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.pick_reference_image)
                    )
                }
            }
        }

        if (!areControlsVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { onToggleControlsVisibility() }
                    }
            )
        }

        // Clear of every button at the bottom (issue #105): above the lock button
        // (84 dp + 48 dp high, then 8 dp), and between the bottom-left menu and the
        // right-hand buttons (16 dp + 48 dp wide, then 8 dp, on each side).
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    start = SnackbarSideClearance,
                    end = SnackbarSideClearance,
                    bottom = SnackbarBottomClearance
                )
                .testTag(SNACKBAR_HOST_TAG)
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraManager.unbind()
        }
    }
}

/** The message bar's test tag, for the tests of where it sits. */
internal const val SNACKBAR_HOST_TAG = "tracing_snackbar_host"

/** Lock button's bottom padding (84 dp) + its height (48 dp) + a gap of 8 dp. */
private val SnackbarBottomClearance = 140.dp

/** Bottom-left menu's padding (16 dp) + its buttons' width (48 dp) + a gap of 8 dp. */
private val SnackbarSideClearance = 72.dp

@Composable
private fun TimelapseControls(
    isRecording: Boolean,
    isPaused: Boolean,
    snapshotCount: Int,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    isCompiling: Boolean = false,
    compilationProgress: Float = 0f,
    modifier: Modifier = Modifier
) {
    val isActive = isRecording || isPaused
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
        tonalElevation = 4.dp
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            if (isCompiling) {
                Text(
                    text = stringResource(R.string.compiling_progress, (compilationProgress * 100).toInt()),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                LinearProgressIndicator(
                    progress = { compilationProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isActive) {
                        // Recording indicator (red dot) or paused indicator
                        if (isRecording) {
                            Icon(
                                imageVector = Icons.Filled.FiberManualRecord,
                                contentDescription = stringResource(R.string.content_desc_recording),
                                tint = Color.Red,
                                modifier = Modifier.size(12.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Pause,
                                contentDescription = stringResource(R.string.content_desc_paused),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        // Snapshot count badge
                        Text(
                            text = "$snapshotCount",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        // Pause / Resume button
                        IconButton(
                            onClick = if (isRecording) onPause else onResume,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(if (isRecording) R.string.content_desc_pause_timelapse else R.string.content_desc_resume_timelapse)
                            )
                        }
                        // Stop button
                        IconButton(
                            onClick = onStop,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = stringResource(R.string.content_desc_stop_timelapse)
                            )
                        }
                    } else {
                        // Start recording button — disabled while compiling
                        IconButton(
                            onClick = onStart,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FiberManualRecord,
                                contentDescription = stringResource(R.string.content_desc_start_timelapse),
                                tint = Color.Red
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
internal fun PermissionDeniedContent(onRequestPermission: () -> Unit = {}) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Text(
                text = stringResource(R.string.camera_permission_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.camera_permission_message),
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onRequestPermission) {
                Text(stringResource(R.string.grant_permission))
            }
        }
    }
}

private fun Context.findActivity(): android.app.Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * Shows the unreadable-picture message once for a pick: nothing when [show] is false; else
 * [onShown] first, so a screen built again (the phone turned) does not show it a second
 * time, then [showSnackbar].
 */
internal suspend fun showImageUnreadableMessageOnce(
    show: Boolean,
    onShown: () -> Unit,
    showSnackbar: suspend () -> Unit
) {
    if (!show) return
    onShown()
    showSnackbar()
}
