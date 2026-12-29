package io.github.jn0v.traceglass.feature.tracing

import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.core.cv.MarkerDetector
import io.github.jn0v.traceglass.core.cv.MarkerResult
import io.github.jn0v.traceglass.core.overlay.OverlayTransformCalculator
import io.github.jn0v.traceglass.core.overlay.TrackingStateManager
import io.github.jn0v.traceglass.core.timelapse.CompilationResult
import io.github.jn0v.traceglass.core.timelapse.ExportResult
import io.github.jn0v.traceglass.core.timelapse.SnapshotStorage
import io.github.jn0v.traceglass.core.timelapse.TimelapseCompiler
import io.github.jn0v.traceglass.core.timelapse.VideoExporter
import io.github.jn0v.traceglass.core.timelapse.VideoSharer
import io.github.jn0v.traceglass.feature.tracing.settings.FakeSettingsRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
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
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class TracingViewModelSecondTimelapseTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class StubFlashlight : FlashlightController {
        private val _isTorchOn = MutableStateFlow(false)
        override val isTorchOn: StateFlow<Boolean> = _isTorchOn.asStateFlow()
        override val hasFlashlight: Boolean = true
        override fun toggleTorch() {
            _isTorchOn.value = !_isTorchOn.value
        }
    }

    private class StubSnapshotStorage(private val files: List<File>) : SnapshotStorage {
        override fun saveSnapshot(jpegData: ByteArray, index: Int): File = File("/fake/snap_$index.jpg")
        override fun getSnapshotFiles(): List<File> = files
        override fun getSnapshotCount(): Int = files.size
        override fun clear() {}
    }

    private class StubCompiler : TimelapseCompiler {
        override suspend fun compile(
            snapshotFiles: List<File>,
            outputFile: File,
            fps: Int,
            onProgress: (Float) -> Unit
        ): CompilationResult {
            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(byteArrayOf(0x00))
            return CompilationResult.Success(outputFile)
        }
    }

    /** Returns the given gallery addresses in order, one per save. */
    private class SequenceExporter(private val uris: List<Uri>) : VideoExporter {
        val exportedFiles = mutableListOf<File>()
        override suspend fun exportToGallery(videoFile: File, displayName: String): ExportResult {
            val uri = uris[exportedFiles.size]
            exportedFiles.add(videoFile)
            return ExportResult.Success(uri)
        }
    }

    private class RecordingSharer {
        val sharedUris = mutableListOf<Uri>()
        val mock: VideoSharer = mockk<VideoSharer>(relaxed = true).also { m ->
            every { m.shareVideo(any()) } answers { sharedUris.add(firstArg()) }
        }
    }

    private val uriA: Uri = mockk(name = "uriA")
    private val uriB: Uri = mockk(name = "uriB")

    private fun createViewModel(exporter: VideoExporter, sharer: VideoSharer): TracingViewModel {
        val cacheDir = kotlin.io.path.createTempDirectory("second_timelapse").toFile()
        val snap = File(cacheDir, "snap_0000.jpg").apply { writeBytes(byteArrayOf(1)) }
        val analyzer = FrameAnalyzer(markerDetector = object : MarkerDetector {
            override fun detect(
                frameBuffer: java.nio.ByteBuffer, width: Int, height: Int,
                rowStride: Int, rotation: Int
            ) = MarkerResult(emptyList(), 0L)
        })
        return TracingViewModel(
            flashlightController = StubFlashlight(),
            trackingStateManager = TrackingStateManager(),
            sessionRepository = FakeSessionRepository(),
            settingsRepository = FakeSettingsRepository(),
            transformCalculator = OverlayTransformCalculator(smoothingFactor = 1f),
            frameAnalyzer = analyzer,
            timelapseOps = TimelapseOperations(
                snapshotStorage = StubSnapshotStorage(listOf(snap)),
                compiler = StubCompiler(),
                exporter = exporter,
                sharer = sharer,
                cacheDir = cacheDir
            ),
            ioDispatcher = testDispatcher,
            mainDispatcher = testDispatcher
        )
    }

    private fun recordAndCompile(vm: TracingViewModel) {
        vm.startTimelapse()
        testDispatcher.scheduler.runCurrent()
        vm.stopTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
    }

    /** Given: a first timelapse (A) compiled and saved to the gallery as uriA. */
    private fun firstTimelapseSaved(vm: TracingViewModel) {
        recordAndCompile(vm)
        vm.exportTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(uriA, vm.uiState.value.exportedVideoUri)
    }

    // Second video shared
    // Given a first timelapse saved to the gallery (exporter answered uriA)
    // When I record a second one and tap Share
    // Then the second video is saved (a second export, answered uriB) and shared (sharer gets uriB)
    // Clauses:
    //  - the first one saved: firstTimelapseSaved asserts uriA stored
    //  - a second one compiled: recordAndCompile again, post-compilation dialog shown
    //  - the video shared is the second: sharer receives exactly [uriB]
    //  - the second is saved: the exporter is called a second time
    // Cheapest wrong change: share the old uriA again -> sharedUris is [uriA], red.
    @Test
    fun `share after a second recording saves and shares the second video`() = runTest(testDispatcher) {
        val exporter = SequenceExporter(listOf(uriA, uriB))
        val sharer = RecordingSharer()
        val vm = createViewModel(exporter, sharer.mock)
        firstTimelapseSaved(vm)

        recordAndCompile(vm)
        assertTrue(vm.uiState.value.showPostCompilationDialog)

        vm.shareTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(uriB), sharer.sharedUris)
        assertEquals(2, exporter.exportedFiles.size, "The second video should be saved before it is shared")
        assertEquals(uriB, vm.uiState.value.exportedVideoUri)
        vm.viewModelScope.cancel()
    }

    // Second video saved (kept as today)
    // Given a first timelapse saved to the gallery
    // When I record a second one and tap Save to Gallery
    // Then the second video is saved, its gallery address uriB kept, nothing shared
    // Clauses:
    //  - saved: the exporter is called a second time
    //  - the second: the stored address is uriB, not uriA
    //  - instead of sharing: the sharer receives nothing
    // Cheapest wrong change: skip the export when an address exists -> one export, red.
    @Test
    fun `save after a second recording saves the second video`() = runTest(testDispatcher) {
        val exporter = SequenceExporter(listOf(uriA, uriB))
        val sharer = RecordingSharer()
        val vm = createViewModel(exporter, sharer.mock)
        firstTimelapseSaved(vm)

        recordAndCompile(vm)
        val secondPath = vm.uiState.value.compiledVideoPath
        assertNotNull(secondPath)

        vm.exportTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(2, exporter.exportedFiles.size)
        assertEquals(File(secondPath!!), exporter.exportedFiles[1])
        assertEquals(uriB, vm.uiState.value.exportedVideoUri)
        assertEquals(emptyList<Uri>(), sharer.sharedUris)
        vm.viewModelScope.cancel()
    }

    // Discard (kept as today)
    // Given a first timelapse saved, then a second timelapse compiled
    // When I tap Discard
    // Then nothing is saved or shared: no new export, no share, the compiled video deleted
    // Clauses:
    //  - nothing saved: the exporter still has only the first save
    //  - nothing shared: the sharer receives nothing
    //  - the second video gone: its file deleted, no compiled path, dialog closed
    // Cheapest wrong change: Discard exports or shares -> export count 2 or a share, red.
    @Test
    fun `discard after a second recording saves and shares nothing`() = runTest(testDispatcher) {
        val exporter = SequenceExporter(listOf(uriA, uriB))
        val sharer = RecordingSharer()
        val vm = createViewModel(exporter, sharer.mock)
        firstTimelapseSaved(vm)

        recordAndCompile(vm)
        val secondPath = vm.uiState.value.compiledVideoPath!!

        vm.discardTimelapse()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, exporter.exportedFiles.size, "Discard must not save the second video")
        assertEquals(emptyList<Uri>(), sharer.sharedUris)
        assertFalse(File(secondPath).exists())
        assertNull(vm.uiState.value.compiledVideoPath)
        assertFalse(vm.uiState.value.showPostCompilationDialog)
        vm.viewModelScope.cancel()
    }
}
