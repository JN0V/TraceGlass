package io.github.jn0v.traceglass.feature.tracing

import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import io.github.jn0v.traceglass.core.cv.MarkerResult
import io.github.jn0v.traceglass.core.session.SessionData
import io.github.jn0v.traceglass.core.timelapse.CompilationResult
import io.github.jn0v.traceglass.core.timelapse.ExportResult
import io.github.jn0v.traceglass.core.timelapse.SnapshotStorage
import io.github.jn0v.traceglass.core.timelapse.TimelapseCompiler
import io.github.jn0v.traceglass.core.timelapse.VideoExporter
import io.github.jn0v.traceglass.feature.tracing.settings.FakeSettingsRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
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
 * A new timelapse holds only its own frames, whatever the previous one left in the
 * snapshot folder; pausing, continuing after a restart, saving and discarding keep
 * their frame counts.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingViewModelStaleFramesTest {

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

    /** Remembers which frames each video was made of, as "file name:recording byte". */
    private class RecordingCompiler(var fail: Boolean = false) : TimelapseCompiler {
        val videos = mutableListOf<List<String>>()
        override suspend fun compile(
            snapshotFiles: List<File>, outputFile: File, fps: Int, onProgress: (Float) -> Unit
        ): CompilationResult {
            videos.add(snapshotFiles.map { "${it.name}:${it.readBytes().first()}" })
            if (fail) return CompilationResult.Error("encoder failed")
            outputFile.writeBytes(byteArrayOf(0))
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

    @BeforeEach
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(
        compiler: TimelapseCompiler,
        exporter: VideoExporter = mockk(relaxed = true),
        sessionRepository: FakeSessionRepository = FakeSessionRepository(),
        ioDispatcher: CoroutineDispatcher = testDispatcher
    ) = TracingViewModel(
        flashlightController = Flashlight(),
        sessionRepository = sessionRepository,
        settingsRepository = FakeSettingsRepository(),
        frameAnalyzer = analyzer,
        timelapseOps = TimelapseOperations(
            snapshotStorage = DiskStorage(snapshotDir),
            compiler = compiler,
            exporter = exporter,
            sharer = mockk(relaxed = true),
            cacheDir = tempDir
        ),
        ioDispatcher = ioDispatcher,
        mainDispatcher = testDispatcher
    )

    /** Hands [frames] camera frames carrying [tag] to the running timelapse, one every 5 s. */
    private fun captureFrames(frames: Int, tag: Byte) {
        repeat(frames) {
            testDispatcher.scheduler.runCurrent()
            val deliver = checkNotNull(analyzer.snapshotCallback) { "the timelapse asked for no camera frame" }
            analyzer.snapshotCallback = null
            deliver(byteArrayOf(tag))
            testDispatcher.scheduler.advanceTimeBy(5000)
        }
    }

    /** Starts a new timelapse, records [frames] frames carrying [tag], stops: the video is compiled. */
    private fun record(vm: TracingViewModel, frames: Int, tag: Byte) {
        vm.startTimelapse()
        captureFrames(frames, tag)
        vm.stopTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
    }

    // After a failed compilation
    // Given a timelapse of 4 frames whose compilation failed
    // When I record 2 frames and stop
    // Then the second video is made of those 2 frames only
    // Clauses:
    //  - 4 frames: the first video was given 4 files
    //  - the compilation failed: compilationError is "encoder failed", then shown and
    //    cleared as the screen does (onCompilationErrorShown), so no pending error is left
    //  - the second video: compiler.videos[1]
    //  - those 2 frames only: exactly snapshot_0000 and snapshot_0001, both carrying byte 2
    // Cheapest wrong change: empty the folder only while an error is pending -> the error was
    // cleared, still 4 files, red
    @Test
    fun `a timelapse recorded after a failed compilation holds only its own frames`() = runTest(testDispatcher) {
        val compiler = RecordingCompiler(fail = true)
        val vm = viewModel(compiler)

        record(vm, frames = 4, tag = 1)
        assertEquals(4, compiler.videos[0].size)
        assertEquals("encoder failed", vm.uiState.value.compilationError)
        vm.onCompilationErrorShown()
        assertNull(vm.uiState.value.compilationError)
        compiler.fail = false

        record(vm, frames = 2, tag = 2)

        assertEquals(
            listOf("snapshot_0000.jpg:2", "snapshot_0001.jpg:2"), compiler.videos[1],
            "frames of the second video (name:recording)"
        )
        vm.viewModelScope.cancel()
    }

    // First frame kept (kept as today: the base clears nothing, so it keeps the first frame)
    // Given old frames on disk (4 files carrying byte 1)
    // When I start a new timelapse and record its first frame
    // Then the first frame of the new recording is in the video
    // Clauses:
    //  - old frames on disk: 4 files written in the snapshot folder before the view model
    //  - the first new frame: offered as soon as the timelapse asks for one, before and after
    //    the I/O work runs, the I/O dispatcher running on its own scheduler
    //  - is in the video: the first compiled file is snapshot_0000.jpg carrying byte 2
    // Cheapest wrong change: empty the folder on the I/O dispatcher while the session starts at
    // once -> the first frame is saved, then deleted, red
    @Test
    fun `the first frame of a new timelapse is kept when old frames are emptied`() = runTest(testDispatcher) {
        repeat(4) { File(snapshotDir, "snapshot_%04d.jpg".format(it)).writeBytes(byteArrayOf(1)) }
        val io = StandardTestDispatcher(TestCoroutineScheduler())
        val compiler = RecordingCompiler()
        val vm = viewModel(compiler, ioDispatcher = io)
        var delivered = false
        fun offerFrame() {
            val deliver = analyzer.snapshotCallback ?: return
            if (delivered) return
            analyzer.snapshotCallback = null
            deliver(byteArrayOf(2))
            delivered = true
        }

        vm.startTimelapse()
        testDispatcher.scheduler.runCurrent()
        offerFrame()
        io.scheduler.runCurrent()
        testDispatcher.scheduler.runCurrent()
        offerFrame()
        assertTrue(delivered, "the new timelapse asked for no camera frame")
        vm.stopTimelapse()
        repeat(3) {
            testDispatcher.scheduler.advanceUntilIdle()
            io.scheduler.advanceUntilIdle()
        }

        assertEquals("snapshot_0000.jpg:2", compiler.videos.single().first(),
            "first frame of the video (name:recording)")
        vm.viewModelScope.cancel()
    }

    // Pause and resume (kept)
    // Given a recording paused after 3 frames
    // When I resume, record 2 more and stop
    // Then the video has 5 frames
    // Clauses:
    //  - paused after 3: pauseTimelapse() after 3 frames, isTimelapsePaused true
    //  - resume: resumeTimelapse(), as the screen calls it
    //  - 5 frames: exactly the 3 first (byte 1) then the 2 after (byte 2), in order
    // Cheapest wrong change: empty the folder on resume too -> only 2 frames, red
    @Test
    fun `a paused timelapse resumed keeps its frames`() = runTest(testDispatcher) {
        val compiler = RecordingCompiler()
        val vm = viewModel(compiler)

        vm.startTimelapse()
        captureFrames(3, tag = 1)
        vm.pauseTimelapse()
        testDispatcher.scheduler.runCurrent()
        assertTrue(vm.uiState.value.isTimelapsePaused)

        vm.resumeTimelapse()
        captureFrames(2, tag = 2)
        vm.stopTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(
            listOf(
                "snapshot_0000.jpg:1", "snapshot_0001.jpg:1", "snapshot_0002.jpg:1",
                "snapshot_0003.jpg:2", "snapshot_0004.jpg:2"
            ),
            compiler.videos.single(),
            "frames of the video (name:recording)"
        )
        vm.viewModelScope.cancel()
    }

    // Continue after a restart (kept)
    // Given 12 frames found at restart and "Continue Recording" chosen
    // When I record 3 more and stop
    // Then the video has 15 frames
    // Clauses:
    //  - 12 frames found: 12 files on disk, a saved session that was recording, the restore
    //    dialog offering 12
    //  - Continue chosen: restoreSession(), onResumeSessionAccepted(), onTimelapseRestoreContinue()
    //  - 15 frames: the 12 old (byte 1) then the 3 new (byte 2), numbered on from 12
    // Cheapest wrong change: empty the folder when continuing -> 3 frames, red
    @Test
    fun `a timelapse continued after a restart keeps its frames`() = runTest(testDispatcher) {
        repeat(12) { File(snapshotDir, "snapshot_%04d.jpg".format(it)).writeBytes(byteArrayOf(1)) }
        val repo = FakeSessionRepository()
        repo.save(SessionData(imageUri = "file:///img", isTimelapseRecording = true, timelapseSnapshotCount = 12))
        mockkStatic(Uri::class)
        try {
            every { Uri.parse(any()) } returns mockk()
            val compiler = RecordingCompiler()
            val vm = viewModel(compiler, sessionRepository = repo)

            vm.restoreSession()
            vm.onResumeSessionAccepted()
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(12, vm.uiState.value.pendingTimelapseSnapshotCount)
            vm.onTimelapseRestoreContinue()
            captureFrames(3, tag = 2)
            vm.stopTimelapse()
            testDispatcher.scheduler.advanceUntilIdle()

            val expected = (0 until 12).map { "snapshot_%04d.jpg:1".format(it) } +
                (12 until 15).map { "snapshot_%04d.jpg:2".format(it) }
            assertEquals(expected, compiler.videos.single(), "frames of the video (name:recording)")
            vm.viewModelScope.cancel()
        } finally {
            unmockkStatic(Uri::class)
        }
    }

    // Saved or discarded (kept), the saved path
    // Given a first video (5 frames) saved to the gallery
    // When I record 2 frames and stop
    // Then the second video has 2 frames
    // Clauses:
    //  - saved: the exporter got the first video, the dialog closed
    //  - 2 frames: the second video is exactly snapshot_0000 and snapshot_0001 carrying byte 2
    // Cheapest wrong change: stop emptying the folder after a save -> 5 frames, red
    @Test
    fun `a timelapse recorded after the first was saved holds 2 frames`() = runTest(testDispatcher) {
        val compiler = RecordingCompiler()
        val exporter = GalleryExporter()
        val vm = viewModel(compiler, exporter = exporter)

        record(vm, frames = 5, tag = 1)
        vm.exportTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, exporter.saved.size)
        assertNotNull(vm.uiState.value.exportedVideoUri)

        record(vm, frames = 2, tag = 2)

        assertEquals(
            listOf("snapshot_0000.jpg:2", "snapshot_0001.jpg:2"), compiler.videos[1],
            "frames of the second video (name:recording)"
        )
        vm.viewModelScope.cancel()
    }

    // Saved or discarded (kept), the discarded path
    // Given a first video (5 frames) discarded
    // When I record 2 frames and stop
    // Then the second video has 2 frames
    // Clauses:
    //  - discarded: discardTimelapse(), the dialog closed
    //  - 2 frames: the second video is exactly snapshot_0000 and snapshot_0001 carrying byte 2
    // Cheapest wrong change: stop emptying the folder on discard -> 5 frames, red
    @Test
    fun `a timelapse recorded after the first was discarded holds 2 frames`() = runTest(testDispatcher) {
        val compiler = RecordingCompiler()
        val vm = viewModel(compiler)

        record(vm, frames = 5, tag = 1)
        vm.discardTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertFalse(vm.uiState.value.showPostCompilationDialog)

        record(vm, frames = 2, tag = 2)

        assertEquals(
            listOf("snapshot_0000.jpg:2", "snapshot_0001.jpg:2"), compiler.videos[1],
            "frames of the second video (name:recording)"
        )
        vm.viewModelScope.cancel()
    }
}
