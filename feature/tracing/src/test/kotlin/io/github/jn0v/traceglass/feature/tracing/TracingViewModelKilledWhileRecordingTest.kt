package io.github.jn0v.traceglass.feature.tracing

import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import io.github.jn0v.traceglass.core.cv.MarkerResult
import io.github.jn0v.traceglass.core.timelapse.CompilationResult
import io.github.jn0v.traceglass.core.timelapse.SnapshotStorage
import io.github.jn0v.traceglass.core.timelapse.TimelapseCompiler
import io.github.jn0v.traceglass.core.timelapse.VideoExporter
import io.github.jn0v.traceglass.core.timelapse.VideoSharer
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The app stopped suddenly (by Android or a crash) while a timelapse records: a first view
 * model records, its scope is cancelled as the process dies, and a second view model,
 * built on the same session repository and snapshot folder, opens the screen again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingViewModelKilledWhileRecordingTest {

    private val testDispatcher = StandardTestDispatcher()
    private val picture: Uri = mockk(name = "tracedPicture")

    private class StubFlashlight : FlashlightController {
        override val isTorchOn: StateFlow<Boolean> = MutableStateFlow(false)
        override val hasFlashlight: Boolean = true
        override fun toggleTorch() {}
    }

    /** A snapshot folder holding the given number of frames on disk. */
    private class StubSnapshotStorage(private val count: Int) : SnapshotStorage {
        override fun saveSnapshot(jpegData: ByteArray, index: Int): File = File("/fake/snap_$index.jpg")
        override fun getSnapshotFiles(): List<File> = (0 until count).map { File("/fake/snap_$it.jpg") }
        override fun getSnapshotCount(): Int = count
        override fun clear() {}
    }

    private class StubCompiler : TimelapseCompiler {
        override suspend fun compile(
            snapshotFiles: List<File>,
            outputFile: File,
            fps: Int,
            onProgress: (Float) -> Unit
        ): CompilationResult = CompilationResult.Success(outputFile)
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns picture
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        Dispatchers.resetMain()
    }

    private fun createViewModel(repo: FakeSessionRepository, storage: SnapshotStorage): TracingViewModel {
        val analyzer = FrameAnalyzer(markerDetector = object : MarkerDetector {
            override fun detect(
                frameBuffer: java.nio.ByteBuffer, width: Int, height: Int,
                rowStride: Int, rotation: Int
            ) = MarkerResult(emptyList(), 0L)
        })
        return TracingViewModel(
            flashlightController = StubFlashlight(),
            sessionRepository = repo,
            settingsRepository = FakeSettingsRepository(),
            frameAnalyzer = analyzer,
            timelapseOps = TimelapseOperations(
                snapshotStorage = storage,
                compiler = StubCompiler(),
                exporter = mockk<VideoExporter>(relaxed = true),
                sharer = mockk<VideoSharer>(relaxed = true),
                cacheDir = kotlin.io.path.createTempDirectory("killed_recording").toFile()
            ),
            ioDispatcher = testDispatcher,
            mainDispatcher = testDispatcher
        )
    }

    /** Given: a picture shown and a timelapse recording 5 frames (one each 5 s, from 0 s to 20 s). */
    private suspend fun recordFiveFrames(vm: TracingViewModel) {
        vm.restoreSession()
        vm.onImageSelected(picture)
        testDispatcher.scheduler.runCurrent()
        vm.startTimelapse()
        testDispatcher.scheduler.runCurrent()
        // Frames at 0, 5, 10, 15, 20 s; the 6th would be at 25 s
        testDispatcher.scheduler.advanceTimeBy(22_000)
        testDispatcher.scheduler.runCurrent()
        assertTrue(vm.uiState.value.isTimelapseRecording, "setup: the timelapse records")
        assertEquals(5, vm.uiState.value.snapshotCount, "setup: 5 frames recorded")
    }

    /** When: the app is opened again, on the same saved session; "Resume session?" accepted. */
    private suspend fun openAgain(repo: FakeSessionRepository, storage: SnapshotStorage): TracingViewModel {
        val vm = createViewModel(repo, storage)
        vm.restoreSession()
        vm.onResumeSessionAccepted()
        testDispatcher.scheduler.advanceUntilIdle()
        return vm
    }

    // Stopped while recording
    // Given a timelapse of 5 frames being recorded (a picture shown, 5 frames on disk)
    // When the app is stopped without leaving its screen (no saveOnStop, the view model's
    //   scope cancelled as the process dies) and opened again
    // Then it offers the 5 frames: the timelapse restore dialog shown, with 5 frames
    // Clauses:
    //  - being recorded: recordFiveFrames asserts recording and a count of 5
    //  - without leaving its screen: saveOnStop is never called
    //  - stopped: the first view model's scope cancelled before the second reads the repository
    //  - offered: showTimelapseRestoreDialog is true
    //  - the 5 frames: pendingTimelapseSnapshotCount is 5
    // Cheapest wrong change: save only when leaving the screen (today) -> the saved session says
    // nothing records, no dialog, red.
    @Test
    fun `a recording stopped without leaving the screen is offered again`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val storage = StubSnapshotStorage(5)
        val recording = createViewModel(repo, storage)
        recordFiveFrames(recording)

        recording.viewModelScope.cancel()

        val reopened = openAgain(repo, storage)
        assertTrue(reopened.uiState.value.showTimelapseRestoreDialog, "the recorded frames are offered again")
        assertEquals(5, reopened.uiState.value.pendingTimelapseSnapshotCount, "the 5 frames offered")
        reopened.viewModelScope.cancel()
    }

    // Through the home screen (kept as today)
    // Given the same recording of 5 frames
    // When I go to the home screen (saveOnStop), the app is ended (scope cancelled) and opened again
    // Then it offers the frames: the restore dialog shown, with 5 frames
    // Clauses:
    //  - home screen: saveOnStop called and run
    //  - ended: the first view model's scope cancelled
    //  - offered, 5 frames: dialog true, pending count 5
    // Cheapest wrong change: drop the save on stop in favour of a broken periodic one -> red.
    @Test
    fun `a recording stopped through the home screen is offered again`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val storage = StubSnapshotStorage(5)
        val recording = createViewModel(repo, storage)
        recordFiveFrames(recording)

        recording.saveOnStop()
        testDispatcher.scheduler.runCurrent()
        recording.viewModelScope.cancel()

        val reopened = openAgain(repo, storage)
        assertTrue(reopened.uiState.value.showTimelapseRestoreDialog, "the recorded frames are offered again")
        assertEquals(5, reopened.uiState.value.pendingTimelapseSnapshotCount, "the 5 frames offered")
        reopened.viewModelScope.cancel()
    }

    // Nothing recorded (kept as today)
    // Given no recording: a picture shown and a session started, no timelapse ever started,
    //   though 5 stale frames lie in the snapshot folder (so only the saved state decides)
    // When the app is stopped (scope cancelled, no saveOnStop) and opened again
    // Then no recording is offered: no timelapse restore dialog, no frames pending
    // Clauses:
    //  - no recording: startTimelapse never called, isTimelapseRecording false
    //  - stopped: scope cancelled after time passes
    //  - not offered: showTimelapseRestoreDialog false, pending count 0
    // Cheapest wrong change: save the recording flag as true always -> dialog shown, red.
    @Test
    fun `no recording is offered when nothing was recorded`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val storage = StubSnapshotStorage(5)
        val first = createViewModel(repo, storage)
        first.restoreSession()
        first.onImageSelected(picture)
        first.onToggleSession()
        testDispatcher.scheduler.advanceTimeBy(22_000)
        testDispatcher.scheduler.runCurrent()
        assertFalse(first.uiState.value.isTimelapseRecording, "setup: nothing records")

        first.viewModelScope.cancel()

        val reopened = openAgain(repo, storage)
        assertFalse(reopened.uiState.value.showTimelapseRestoreDialog, "no recording offered")
        assertEquals(0, reopened.uiState.value.pendingTimelapseSnapshotCount, "no frames offered")
        reopened.viewModelScope.cancel()
    }
}
