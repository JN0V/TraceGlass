package io.github.jn0v.traceglass.feature.tracing

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.util.Log
import android.view.WindowManager
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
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
    // Where the visual mode chips sit, in the screen's box: the message bar keeps clear of them.
    val visualModeBounds = remember { mutableStateOf<Rect?>(null) }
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
                        .onGloballyPositioned { coordinates ->
                            visualModeBounds.value = coordinates.parentLayoutCoordinates
                                ?.localBoundingBoxOf(coordinates, clipBounds = false)
                        }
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

        // Clear of every button and of the chips (issue #105): see MessageBarPlacement.
        val chipsShown = overlayImageUri != null && areControlsVisible
        MessageBarPlacement(
            hostState = snackbarHostState,
            chips = { if (chipsShown) visualModeBounds.value else null }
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

/** Bottom-left menu's padding (16 dp) + its buttons' width (48 dp) + a gap of 8 dp; the same
 *  on the right, for the opacity button and its slider. */
private val SnackbarSideClearance = 72.dp

/** From the bottom to the top of "Pick reference image", the menu's last item: the menu's
 *  padding (16 dp), its button (48 dp), a gap (8 dp) and the item (48 dp); then a gap of 8 dp. */
private val PickImageClearance = 128.dp

/** The space kept between the message bar and the chips. */
private val SnackbarChipsGap = 8.dp

/** Narrower than this, a bar beside the chips is not tried. */
private val SnackbarMinWidth = 200.dp

/**
 * Places the message bar where it covers nothing (issue #105), trying in turn (the menu and
 * the chips on the start side: the left, or the right in a right-to-left layout):
 * 1. above the lock button, between the bottom-left menu and the opacity button, as on an
 *    upright phone, if it stays below the chips;
 * 2. the same height, beside the chips on their end side, as on a phone turned on its side;
 * 3. above the chips, as on a short window;
 * then, where the whole message fits in none of them, the text comes first: over the chips,
 * then over the opacity button, then down to the bottom, then the whole width above "Pick
 * reference image". It never covers that button, the one the issue is about.
 */
@Composable
private fun MessageBarPlacement(
    hostState: SnackbarHostState,
    chips: () -> Rect?
) {
    val statusBars = WindowInsets.statusBars
    val navigationBars = WindowInsets.navigationBars
    // The message measured, held while its bar fades out, so the bar does not move then.
    val current = hostState.currentSnackbarData
    val held = remember { mutableStateOf<SnackbarData?>(null) }
    SideEffect { if (current != null) held.value = current }
    val measured = current ?: held.value

    SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight

        val top = statusBars.getTop(this)
        val bottom = height - navigationBars.getBottom(this)
        // The regions are laid out from the start side, where the menu and the chips sit
        // (BottomStart, TopStart): on the left, or on the right in a right-to-left layout.
        // placeRelative below mirrors them back there.
        val rtl = layoutDirection == LayoutDirection.Rtl
        val start = if (rtl) navigationBars.getRight(this, layoutDirection)
            else navigationBars.getLeft(this, layoutDirection)
        val end = width - if (rtl) navigationBars.getLeft(this, layoutDirection)
            else navigationBars.getRight(this, layoutDirection)
        val bottomLimit = bottom - SnackbarBottomClearance.roundToPx()
        val left = start + SnackbarSideClearance.roundToPx()
        val right = end - SnackbarSideClearance.roundToPx()
        val gap = SnackbarChipsGap.roundToPx()
        // The chips' bounds are physical: from the start side, as the regions are.
        val chipsRect = chips()?.let {
            if (rtl) Rect(width - it.right, it.top, width - it.left, it.bottom) else it
        }

        // The bar's height at a width: a copy of it, measured, never placed nor read out.
        var probes = 0
        fun heightAt(barWidth: Int): Int {
            val data = measured ?: return 0
            return subcompose("probe${probes++}") {
                Snackbar(data, modifier = Modifier.clearAndSetSemantics {})
            }.maxOfOrNull { it.measure(Constraints(maxWidth = barWidth)).height } ?: 0
        }

        fun fits(r: BarRegion): Boolean {
            val w = r.x1 - r.x0
            return w > 0 && r.y1 > r.y0 && heightAt(w) <= r.y1 - r.y0
        }

        val regions = buildList {
            val belowChips = chipsRect?.let { it.bottom.roundToInt() + gap } ?: top
            add(BarRegion(left, right, maxOf(top, belowChips), bottomLimit))
            if (chipsRect != null) {
                val besideChips = chipsRect.right.roundToInt() + gap
                if (right - besideChips >= SnackbarMinWidth.roundToPx()) {
                    add(BarRegion(besideChips, right, top, bottomLimit))
                }
                add(BarRegion(left, right, top, chipsRect.top.roundToInt() - gap))
            }
            // The text first: over the chips, then the opacity button.
            add(BarRegion(left, right, top, bottomLimit))
            add(BarRegion(left, end, top, bottomLimit))
        }
        // Then down to the bottom, still right of the menu; then the whole width, above
        // "Pick reference image". Both start at the top: they cover the fewest buttons there.
        val lastRegions = listOf(
            BarRegion(left, end, top, bottom),
            BarRegion(start, end, top, bottom - PickImageClearance.roundToPx())
        )
        val region = regions.firstOrNull(::fits)
        val chosen = region ?: lastRegions.firstOrNull(::fits) ?: lastRegions.first()
        val placeables = subcompose("bar") {
            SnackbarHost(hostState = hostState, modifier = Modifier.testTag(SNACKBAR_HOST_TAG))
        }.map {
            it.measure(
                Constraints(
                    maxWidth = maxOf(0, chosen.x1 - chosen.x0),
                    maxHeight = maxOf(0, chosen.y1 - chosen.y0)
                )
            )
        }
        layout(width, height) {
            placeables.forEach { placeable ->
                val x = chosen.x0 + (chosen.x1 - chosen.x0 - placeable.width) / 2
                val y = if (region == null) chosen.y0 else chosen.y1 - placeable.height
                placeable.placeRelative(x, y)
            }
        }
    }
}

/** A region the message bar may take: from [x0] to [x1] wide, from the start side, from [y0]
 *  to [y1] high, in px. */
private data class BarRegion(val x0: Int, val x1: Int, val y0: Int, val y1: Int)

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
