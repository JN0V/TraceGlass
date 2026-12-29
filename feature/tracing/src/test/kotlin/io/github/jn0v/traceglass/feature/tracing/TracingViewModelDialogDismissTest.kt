package io.github.jn0v.traceglass.feature.tracing

import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import io.github.jn0v.traceglass.core.cv.MarkerResult
import io.github.jn0v.traceglass.core.session.SessionData
import io.github.jn0v.traceglass.core.timelapse.CompilationResult
import io.github.jn0v.traceglass.core.timelapse.SnapshotStorage
import io.github.jn0v.traceglass.core.timelapse.TimelapseCompiler
import io.github.jn0v.traceglass.feature.tracing.settings.FakeSettingsRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * A tap beside a dialog, or Back, reaches the function its onDismissRequest is wired to:
 * onResumeSessionDialogDismissed() for "Resume session?", onTimelapseRestoreDialogDismissed()
 * for "Timelapse snapshots found", onDismissPostCompilationDialog() for "Timelapse ready!".
 * Each must change nothing: the dialog stays and nothing is deleted.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingViewModelDialogDismissTest {

    @TempDir
    lateinit var tempDir: File

    private val testDispatcher = StandardTestDispatcher()
    private val savedPicture: Uri = mockk(name = "savedPicture")
    private val saved = SessionData(
        imageUri = "file:///data/user/0/io.github.jn0v.traceglass/files/reference_image.jpg",
        overlayScale = 1.4f, overlayOffsetX = 120f, isOverlayLocked = true, isSessionActive = true,
        isTimelapseRecording = true, timelapseSnapshotCount = 240
    )

    private class Flashlight : FlashlightController {
        override val isTorchOn: StateFlow<Boolean> = MutableStateFlow(false)
        override val hasFlashlight: Boolean = true
        override fun toggleTorch() {}
    }

    /** Same rules as FileSnapshotStorage: one file per index, listed sorted, kept until clear(). */
    private class DiskStorage(private val dir: File) : SnapshotStorage {
        override fun saveSnapshot(jpegData: ByteArray, index: Int): File =
            File(dir, "snapshot_%04d.jpg".format(index)).also { it.writeBytes(jpegData) }
        override fun getSnapshotFiles(): List<File> =
            dir.listFiles { f -> f.extension == "jpg" }?.sorted() ?: emptyList()
        override fun getSnapshotCount(): Int = getSnapshotFiles().size
        override fun clear() { dir.listFiles()?.forEach { it.delete() } }
    }

    private class Compiler : TimelapseCompiler {
        override suspend fun compile(
            snapshotFiles: List<File>, outputFile: File, fps: Int, onProgress: (Float) -> Unit
        ): CompilationResult {
            outputFile.writeBytes(byteArrayOf(0))
            return CompilationResult.Success(outputFile)
        }
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns savedPicture
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        Dispatchers.resetMain()
    }

    private fun storageWith(frames: Int): DiskStorage {
        val storage = DiskStorage(File(tempDir, "timelapse").apply { mkdirs() })
        repeat(frames) { storage.saveSnapshot(byteArrayOf(1), it) }
        return storage
    }

    private fun viewModel(repo: FakeSessionRepository, storage: SnapshotStorage) = TracingViewModel(
        flashlightController = Flashlight(),
        sessionRepository = repo,
        settingsRepository = FakeSettingsRepository(),
        frameAnalyzer = FrameAnalyzer(markerDetector = object : MarkerDetector {
            override fun detect(
                frameBuffer: java.nio.ByteBuffer, width: Int, height: Int, rowStride: Int, rotation: Int
            ) = MarkerResult(emptyList(), 0L)
        }),
        timelapseOps = TimelapseOperations(
            snapshotStorage = storage,
            compiler = Compiler(),
            exporter = mockk(relaxed = true),
            sharer = mockk(relaxed = true),
            cacheDir = tempDir
        ),
        ioDispatcher = testDispatcher,
        mainDispatcher = testDispatcher
    )

    // Resume session?
    // Given a saved session with a picture and 240 timelapse snapshots on disk
    // When "Resume session?" is shown and I tap beside it or press Back
    //   (its dismissal reaches onResumeSessionDialogDismissed)
    // Then the dialog stays, the session is still saved and the 240 snapshots are still on disk
    // Clauses:
    //  - Given a saved session with a picture: repo holds `saved`, its imageUri set
    //  - Given 240 snapshots: 240 files written in the snapshot folder
    //  - the dialog stays: showResumeSessionDialog still true
    //  - the session still saved: clearCount 0, the saved data unchanged
    //  - the 240 snapshots on disk: storage counts 240 files
    //  - the dialog still answers: Resume afterwards restores the saved picture
    // Cheapest wrong change: keep the dismissal on the decline path -> dialog false, red.
    @Test
    fun `tap beside Resume session keeps the dialog, the saved session and its snapshots`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository().apply { save(saved) }
        val storage = storageWith(240)
        val vm = viewModel(repo, storage)
        vm.restoreSession()
        assertTrue(vm.uiState.value.showResumeSessionDialog)

        vm.onResumeSessionDialogDismissed()
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(vm.uiState.value.showResumeSessionDialog, "Resume session? still shown after the tap beside it")
        assertEquals(0, repo.clearCount, "saved session cleared by the tap beside the dialog")
        assertEquals(saved, repo.lastSavedData(), "saved session after the tap beside the dialog")
        assertEquals(240, storage.getSnapshotCount(), "timelapse snapshots left after the tap beside the dialog")

        vm.onResumeSessionAccepted()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(savedPicture, vm.uiState.value.overlayImageUri, "Resume still restores the saved picture")
        vm.viewModelScope.cancel()
    }

    // Timelapse snapshots found
    // Given 240 snapshots found at restart (session resumed, its timelapse was recording)
    // When the dialog is shown and I tap beside it or press Back
    //   (its dismissal reaches onTimelapseRestoreDialogDismissed)
    // Then the dialog stays and the 240 snapshots are still on disk
    // Clauses:
    //  - Given 240 found: dialog shown with pendingTimelapseSnapshotCount 240
    //  - the dialog stays: showTimelapseRestoreDialog still true, its count still 240
    //  - the snapshots on disk: storage counts 240 files
    //  - nothing else cleared: clearCount 0
    // Cheapest wrong change: keep the dismissal on the discard path -> files deleted, red.
    @Test
    fun `tap beside Timelapse snapshots found keeps the dialog and the snapshots`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository().apply { save(saved) }
        val storage = storageWith(240)
        val vm = viewModel(repo, storage)
        vm.restoreSession()
        vm.onResumeSessionAccepted()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.showTimelapseRestoreDialog)
        assertEquals(240, vm.uiState.value.pendingTimelapseSnapshotCount)

        vm.onTimelapseRestoreDialogDismissed()
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(vm.uiState.value.showTimelapseRestoreDialog, "Timelapse snapshots found still shown after the tap beside it")
        assertEquals(240, vm.uiState.value.pendingTimelapseSnapshotCount, "the dialog still counts the snapshots")
        assertEquals(240, storage.getSnapshotCount(), "timelapse snapshots left after the tap beside the dialog")
        assertEquals(0, repo.clearCount, "saved session cleared by the tap beside the dialog")
        vm.viewModelScope.cancel()
    }

    // Timelapse ready!
    // Given a compiled video and its dialog
    // When I tap beside it or press Back (its dismissal reaches onDismissPostCompilationDialog)
    // Then the dialog stays with "Save to Gallery", "Share" and "Discard"
    // Clauses:
    //  - Given a compiled video: compiledVideoPath set, its file on disk, the dialog shown
    //  - the dialog stays: showPostCompilationDialog still true
    //  - its buttons offered: not exporting (the buttons are enabled), the same video still there
    // Cheapest wrong change: leave the dismissal hiding the dialog -> dialog false, red.
    @Test
    fun `tap beside Timelapse ready keeps the dialog and its video`() = runTest(testDispatcher) {
        val vm = viewModel(FakeSessionRepository(), storageWith(0))
        vm.startTimelapse()
        testDispatcher.scheduler.runCurrent()
        // A new recording starts on an empty folder (#86): the video is made of the frame it captures
        checkNotNull(vm.frameAnalyzer?.snapshotCallback) { "the timelapse asked for no camera frame" }
            .invoke(byteArrayOf(1))
        vm.stopTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.showPostCompilationDialog)
        val videoPath = vm.uiState.value.compiledVideoPath
        assertNotNull(videoPath)

        vm.onDismissPostCompilationDialog()
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(vm.uiState.value.showPostCompilationDialog, "Timelapse ready! still shown after the tap beside it")
        assertEquals(videoPath, vm.uiState.value.compiledVideoPath, "the compiled video is still the one offered")
        assertTrue(File(videoPath!!).exists(), "the compiled video is still on disk")
        assertFalse(vm.uiState.value.isExporting, "Save to Gallery, Share and Discard stay enabled")
        vm.viewModelScope.cancel()
    }
}
