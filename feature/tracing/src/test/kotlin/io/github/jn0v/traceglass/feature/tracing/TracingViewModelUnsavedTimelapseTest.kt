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
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * A finished timelapse not yet saved or discarded is offered again when the app is
 * ended and opened again; one saved or discarded is not; a new recording holds its
 * own frames only.
 *
 * "The app ended and opened again": the first view model saves on ON_STOP
 * (saveOnStop) and its scope ends; a new view model is built on the same session
 * repository, snapshot folder and cache folder, and restoreSession() runs as the
 * screen calls it on start.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingViewModelUnsavedTimelapseTest {

    @TempDir
    lateinit var tempDir: File

    private val testDispatcher = StandardTestDispatcher()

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

    /** Writes, as the video, the bytes of its frames in order, and remembers each video's frames. */
    private class RecordingCompiler : TimelapseCompiler {
        val videos = mutableListOf<List<String>>()
        override suspend fun compile(
            snapshotFiles: List<File>, outputFile: File, fps: Int, onProgress: (Float) -> Unit
        ): CompilationResult {
            videos.add(snapshotFiles.map { "${it.name}:${it.readBytes().first()}" })
            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(snapshotFiles.map { it.readBytes().first() }.toByteArray())
            return CompilationResult.Success(outputFile)
        }
    }

    private class GalleryExporter : VideoExporter {
        val saved = mutableListOf<File>()
        override suspend fun exportToGallery(videoFile: File, displayName: String): ExportResult {
            saved.add(videoFile)
            return ExportResult.Success(mockk<Uri>())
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

    private fun viewModel(
        repo: FakeSessionRepository,
        compiler: TimelapseCompiler,
        exporter: VideoExporter = GalleryExporter()
    ) = TracingViewModel(
        flashlightController = Flashlight(),
        sessionRepository = repo,
        settingsRepository = FakeSettingsRepository(),
        frameAnalyzer = analyzer,
        timelapseOps = TimelapseOperations(
            snapshotStorage = DiskStorage(snapshotDir),
            compiler = compiler,
            exporter = exporter,
            sharer = mockk(relaxed = true),
            cacheDir = cacheDir
        ),
        ioDispatcher = testDispatcher,
        mainDispatcher = testDispatcher
    )

    /** Starts a new timelapse, hands it [frames] frames carrying [tag], stops: the video is compiled. */
    private fun record(vm: TracingViewModel, frames: Int, tag: Byte) {
        vm.startTimelapse()
        repeat(frames) {
            testDispatcher.scheduler.runCurrent()
            val deliver = checkNotNull(analyzer.snapshotCallback) { "the timelapse asked for no camera frame" }
            analyzer.snapshotCallback = null
            deliver(byteArrayOf(tag))
            testDispatcher.scheduler.advanceTimeBy(5000)
        }
        vm.stopTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
    }

    /** The app ends: ON_STOP saves, then the view model's scope ends with the process. */
    private fun endApp(vm: TracingViewModel) {
        vm.saveOnStop()
        testDispatcher.scheduler.advanceUntilIdle()
        vm.viewModelScope.cancel()
    }

    /** The app opened again: a new view model on the same storage, restoring as the screen does. */
    private suspend fun openAgain(
        repo: FakeSessionRepository,
        compiler: TimelapseCompiler,
        exporter: VideoExporter = GalleryExporter()
    ): TracingViewModel {
        val vm = viewModel(repo, compiler, exporter)
        testDispatcher.scheduler.advanceUntilIdle()
        vm.restoreSession()
        testDispatcher.scheduler.advanceUntilIdle()
        return vm
    }

    // Video not chosen yet
    // Given "Timelapse ready!" on screen with no choice made
    // When the app is ended and opened again
    // Then it offers that timelapse again and nothing is deleted
    // Clauses:
    //  - "Timelapse ready!" on screen: 3 frames recorded and compiled, the first view
    //    model shows the post-compilation dialog with a compiled video path
    //  - no choice made: neither exportTimelapse, shareTimelapse nor discardTimelapse
    //    is called; the exporter saved nothing
    //  - ended and opened again: saveOnStop, the scope ends, a new view model on the
    //    same repository, snapshot and cache folders runs restoreSession()
    //  - offers it again: the new view model shows the post-compilation dialog
    //  - that timelapse: the offered video path holds the very bytes of the first video
    //    (frames 1, 1, 1), not another one
    //  - nothing deleted: the offered file exists, with those bytes
    // Cheapest wrong change: show the dialog on start with no video -> the path is null, red;
    // offer it then delete it -> the file is missing, red.
    @Test
    fun `a timelapse ready with no choice made is offered again after the app is ended`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val compiler = RecordingCompiler()
        val exporter = GalleryExporter()
        val first = viewModel(repo, compiler, exporter)
        first.restoreSession()
        record(first, frames = 3, tag = 1)
        assertTrue(first.uiState.value.showPostCompilationDialog)
        val firstPath: String? = first.uiState.value.compiledVideoPath
        assertNotNull(firstPath)
        val firstBytes = File(firstPath!!).readBytes()
        assertArrayEquals(byteArrayOf(1, 1, 1), firstBytes)
        endApp(first)

        val again = openAgain(repo, compiler, exporter)

        assertTrue(again.uiState.value.showPostCompilationDialog,
            "the ready timelapse should be offered again after the app is ended")
        val offeredPath: String? = again.uiState.value.compiledVideoPath
        assertNotNull(offeredPath, "the offered timelapse should point at its video")
        val offered = File(offeredPath!!)
        assertTrue(offered.exists(), "the offered video should not be deleted")
        assertArrayEquals(firstBytes, offered.readBytes(), "the offered video should be the first one")
        assertEquals(0, exporter.saved.size)
        again.viewModelScope.cancel()
    }

    // Already saved or discarded, the saved path (kept as today)
    // Given a video I saved to the gallery
    // When the app is ended and opened again
    // Then it is not offered
    // Clauses:
    //  - saved: exportTimelapse, the exporter got the video, the dialog closed
    //  - ended and opened again: as above
    //  - not offered: no post-compilation dialog, no compiled video path
    // Cheapest wrong change: offer whatever video file the cache folder still holds ->
    // the saved video stays there today, the dialog is shown, red.
    @Test
    fun `a saved timelapse is not offered after the app is ended`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val compiler = RecordingCompiler()
        val exporter = GalleryExporter()
        val first = viewModel(repo, compiler, exporter)
        first.restoreSession()
        record(first, frames = 3, tag = 1)
        first.exportTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, exporter.saved.size)
        assertFalse(first.uiState.value.showPostCompilationDialog)
        endApp(first)

        val again = openAgain(repo, compiler, exporter)

        assertFalse(again.uiState.value.showPostCompilationDialog,
            "a saved timelapse should not be offered again")
        assertNull(again.uiState.value.compiledVideoPath)
        again.viewModelScope.cancel()
    }

    // Already saved or discarded, the discarded path (kept as today)
    // Given a video I discarded
    // When the app is ended and opened again
    // Then it is not offered
    // Clauses:
    //  - discarded: discardTimelapse, the dialog closed
    //  - ended and opened again: as above
    //  - not offered: no post-compilation dialog, no compiled video path
    // Cheapest wrong change: offer again from the kept state without clearing it on
    // discard -> the dialog is shown, red.
    @Test
    fun `a discarded timelapse is not offered after the app is ended`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val compiler = RecordingCompiler()
        val first = viewModel(repo, compiler)
        first.restoreSession()
        record(first, frames = 3, tag = 1)
        first.discardTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertFalse(first.uiState.value.showPostCompilationDialog)
        endApp(first)

        val again = openAgain(repo, compiler)

        assertFalse(again.uiState.value.showPostCompilationDialog,
            "a discarded timelapse should not be offered again")
        assertNull(again.uiState.value.compiledVideoPath)
        again.viewModelScope.cancel()
    }

    // New recording (kept as today)
    // Given a new recording, in an app opened again after an earlier one of 4 frames was saved
    // When it is compiled
    // Then its video holds its own frames only
    // Clauses:
    //  - an earlier recording: 4 frames carrying byte 1, compiled and saved
    //  - a new recording: after the app is ended and opened again, 2 frames carrying byte 2
    //  - its own frames only: the second video is exactly snapshot_0000 and snapshot_0001,
    //    both carrying byte 2
    // Cheapest wrong change: keep the earlier frames on disk across a restart and no longer
    // empty the folder on start -> 4 frames in the video, red.
    @Test
    fun `a new recording after the app is opened again holds its own frames only`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val compiler = RecordingCompiler()
        val exporter = GalleryExporter()
        val first = viewModel(repo, compiler, exporter)
        first.restoreSession()
        record(first, frames = 4, tag = 1)
        first.exportTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, exporter.saved.size)
        endApp(first)

        val again = openAgain(repo, compiler, exporter)
        record(again, frames = 2, tag = 2)

        assertEquals(
            listOf("snapshot_0000.jpg:2", "snapshot_0001.jpg:2"), compiler.videos[1],
            "frames of the new video (name:recording)"
        )
        again.viewModelScope.cancel()
    }
}
