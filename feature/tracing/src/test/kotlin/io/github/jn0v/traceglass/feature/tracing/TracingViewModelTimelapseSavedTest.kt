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
import io.mockk.mockk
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

/** The saved session follows the timelapse as it records, pauses and stops (#114). */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingViewModelTimelapseSavedTest {

    private val testDispatcher = StandardTestDispatcher()
    private val picture: Uri = mockk(name = "picture")

    private class StubFlashlight : FlashlightController {
        override val isTorchOn: StateFlow<Boolean> = MutableStateFlow(false)
        override val hasFlashlight: Boolean = true
        override fun toggleTorch() {}
    }

    private class StubSnapshotStorage : SnapshotStorage {
        var count = 0
        override fun saveSnapshot(jpegData: ByteArray, index: Int): File = File("/fake/snap_$index.jpg")
        override fun getSnapshotFiles(): List<File> = (0 until count).map { File("/fake/snap_$it.jpg") }
        override fun getSnapshotCount(): Int = count
        override fun clear() { count = 0 }
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun createViewModel(repo: FakeSessionRepository) = TracingViewModel(
        flashlightController = StubFlashlight(),
        sessionRepository = repo,
        settingsRepository = FakeSettingsRepository(),
        frameAnalyzer = FrameAnalyzer(markerDetector = object : MarkerDetector {
            override fun detect(
                frameBuffer: java.nio.ByteBuffer, width: Int, height: Int,
                rowStride: Int, rotation: Int
            ) = MarkerResult(emptyList(), 0L)
        }),
        timelapseOps = TimelapseOperations(
            snapshotStorage = StubSnapshotStorage(),
            compiler = object : TimelapseCompiler {
                override suspend fun compile(
                    snapshotFiles: List<File>, outputFile: File, fps: Int, onProgress: (Float) -> Unit
                ) = CompilationResult.Success(outputFile)
            },
            exporter = mockk<VideoExporter>(relaxed = true),
            sharer = mockk<VideoSharer>(relaxed = true),
            cacheDir = kotlin.io.path.createTempDirectory("timelapse_saved").toFile()
        ),
        ioDispatcher = testDispatcher,
        mainDispatcher = testDispatcher
    )

    private suspend fun record(vm: TracingViewModel) {
        vm.restoreSession()
        vm.onImageSelected(picture)
        testDispatcher.scheduler.runCurrent()
        vm.startTimelapse()
        testDispatcher.scheduler.runCurrent()
        testDispatcher.scheduler.advanceTimeBy(12_000) // frames at 0, 5, 10 s
        testDispatcher.scheduler.runCurrent()
    }

    @Test
    fun `each frame recorded is kept in the saved session`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val vm = createViewModel(repo)
        try {
            record(vm)

            val saved = repo.lastSavedData()
            assertTrue(saved.isTimelapseRecording)
            assertEquals(3, saved.timelapseSnapshotCount)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun `a pause is kept in the saved session`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val vm = createViewModel(repo)
        try {
            record(vm)

            vm.pauseTimelapse()
            testDispatcher.scheduler.runCurrent()

            val saved = repo.lastSavedData()
            assertFalse(saved.isTimelapseRecording)
            assertTrue(saved.isTimelapsePaused)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun `a stop is kept in the saved session`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val vm = createViewModel(repo)
        try {
            record(vm)

            vm.stopTimelapse()
            testDispatcher.scheduler.runCurrent()

            val saved = repo.lastSavedData()
            assertFalse(saved.isTimelapseRecording)
            assertFalse(saved.isTimelapsePaused)
            assertEquals(0, saved.timelapseSnapshotCount)
        } finally {
            vm.viewModelScope.cancel()
        }
    }
}
