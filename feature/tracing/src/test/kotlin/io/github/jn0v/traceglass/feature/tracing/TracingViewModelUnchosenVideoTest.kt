package io.github.jn0v.traceglass.feature.tracing

import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import io.github.jn0v.traceglass.core.cv.MarkerResult
import io.github.jn0v.traceglass.core.timelapse.CompilationResult
import io.github.jn0v.traceglass.core.timelapse.ExportResult
import io.github.jn0v.traceglass.core.timelapse.SnapshotStorage
import io.github.jn0v.traceglass.core.timelapse.TimelapseCompiler
import io.github.jn0v.traceglass.core.timelapse.VideoExporter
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * The other ways a "Timelapse ready!" ends before the app is ended: a share (which saves
 * first) is a choice, so the video is not offered again; a save that failed is no choice,
 * so it is; and an offer comes even with a saved overlay session asking to resume.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingViewModelUnchosenVideoTest {

    @TempDir
    lateinit var tempDir: File

    private val testDispatcher = StandardTestDispatcher()

    private class Flashlight : FlashlightController {
        override val isTorchOn: StateFlow<Boolean> = MutableStateFlow(false)
        override val hasFlashlight: Boolean = true
        override fun toggleTorch() {}
    }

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
            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(snapshotFiles.map { it.readBytes().first() }.toByteArray())
            return CompilationResult.Success(outputFile)
        }
    }

    private class Exporter(private val fails: Boolean = false) : VideoExporter {
        var calls = 0
        override suspend fun exportToGallery(videoFile: File, displayName: String): ExportResult {
            calls++
            return if (fails) ExportResult.Error("no room") else ExportResult.Success(mockk<Uri>())
        }
    }

    private val analyzer = FrameAnalyzer(markerDetector = object : MarkerDetector {
        override fun detect(
            frameBuffer: java.nio.ByteBuffer, width: Int, height: Int, rowStride: Int, rotation: Int
        ) = MarkerResult(emptyList(), 0L)
    })

    private val snapshotDir: File get() = File(tempDir, "timelapse").apply { mkdirs() }
    private val cacheDir: File get() = File(tempDir, "cache").apply { mkdirs() }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(repo: FakeSessionRepository, exporter: VideoExporter) = TracingViewModel(
        flashlightController = Flashlight(),
        sessionRepository = repo,
        settingsRepository = FakeSettingsRepository(),
        frameAnalyzer = analyzer,
        timelapseOps = TimelapseOperations(
            snapshotStorage = DiskStorage(snapshotDir),
            compiler = Compiler(),
            exporter = exporter,
            sharer = mockk(relaxed = true),
            cacheDir = cacheDir
        ),
        ioDispatcher = testDispatcher,
        mainDispatcher = testDispatcher
    )

    private fun record(vm: TracingViewModel) {
        vm.startTimelapse()
        repeat(2) {
            testDispatcher.scheduler.runCurrent()
            val deliver = checkNotNull(analyzer.snapshotCallback)
            analyzer.snapshotCallback = null
            deliver(byteArrayOf(7))
            testDispatcher.scheduler.advanceTimeBy(5000)
        }
        vm.stopTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.showPostCompilationDialog)
    }

    private fun endApp(vm: TracingViewModel) {
        vm.saveOnStop()
        testDispatcher.scheduler.advanceUntilIdle()
        vm.viewModelScope.cancel()
    }

    private suspend fun openAgain(repo: FakeSessionRepository, exporter: VideoExporter): TracingViewModel {
        val vm = viewModel(repo, exporter)
        testDispatcher.scheduler.advanceUntilIdle()
        vm.restoreSession()
        testDispatcher.scheduler.advanceUntilIdle()
        return vm
    }

    @Test
    fun `a shared timelapse is not offered after the app is ended`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val exporter = Exporter()
        val first = viewModel(repo, exporter)
        first.restoreSession()
        record(first)
        first.shareTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, exporter.calls)
        endApp(first)

        val again = openAgain(repo, exporter)

        assertFalse(again.uiState.value.showPostCompilationDialog)
        assertNull(again.uiState.value.compiledVideoPath)
        again.viewModelScope.cancel()
    }

    @Test
    fun `a timelapse whose save failed is offered again after the app is ended`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val exporter = Exporter(fails = true)
        val first = viewModel(repo, exporter)
        first.restoreSession()
        record(first)
        val path = first.uiState.value.compiledVideoPath
        first.exportTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, exporter.calls)
        endApp(first)

        val again = openAgain(repo, Exporter())

        assertTrue(again.uiState.value.showPostCompilationDialog)
        assertEquals(path, again.uiState.value.compiledVideoPath)
        again.viewModelScope.cancel()
    }

    @Test
    fun `an unchosen timelapse is offered beside the resume dialog of a saved overlay`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val exporter = Exporter()
        val first = viewModel(repo, exporter)
        first.restoreSession()
        testDispatcher.scheduler.advanceUntilIdle()
        first.onImageSelected(mockk<Uri>(relaxed = true))
        testDispatcher.scheduler.advanceUntilIdle()
        first.onToggleSession()
        record(first)
        endApp(first)

        val again = openAgain(repo, exporter)

        assertTrue(again.uiState.value.showResumeSessionDialog)
        assertTrue(again.uiState.value.showPostCompilationDialog)
        assertTrue(File(again.uiState.value.compiledVideoPath!!).exists())
        again.viewModelScope.cancel()
    }
}
