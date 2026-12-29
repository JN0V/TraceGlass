package io.github.jn0v.traceglass.feature.tracing

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.feature.tracing.settings.FakeSettingsRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Issue #98, "a damaged file that copies": [onPickerResult], the screen's picker callback,
 * with the real [ImageFileHelper] copy. Android's decoder does not run on the JVM, so
 * [ImageFileHelper.isDecodablePicture] is stood in for by a JPEG reader that, like the
 * decoder, refuses a file with no start or no end marker. The temp folder stands for filesDir.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingPickerResultTest {

    @TempDir
    lateinit var tempDir: File

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var resolver: ContentResolver
    private val cat: Uri = mockk(name = "content://picker/cat.jpg")
    private val damaged: Uri = mockk(name = "content://picker/damaged.jpg")
    private val bird: Uri = mockk(name = "content://picker/bird.jpg")

    private val catBytes = jpeg(0xC)
    private val birdBytes = jpeg(0xB)
    private var damagedBytes = byteArrayOf()

    private val addressByPath = mutableMapOf<String, Uri>()
    private val addressByString = mutableMapOf<String, Uri>()
    private val fileOfAddress = mutableMapOf<Uri, File>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        resolver = mockk()
        context = mockk {
            every { contentResolver } returns resolver
            every { filesDir } returns tempDir
        }
        every { resolver.getType(any()) } returns "image/jpeg"
        every { resolver.openInputStream(cat) } answers { ByteArrayInputStream(catBytes) }
        every { resolver.openInputStream(bird) } answers { ByteArrayInputStream(birdBytes) }
        every { resolver.openInputStream(damaged) } answers { ByteArrayInputStream(damagedBytes) }
        mockkStatic(Uri::class)
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Uri.fromFile(any()) } answers { addressOf(firstArg()) }
        every { Uri.parse(any()) } answers { addressByString.getValue(firstArg()) }
        mockkObject(ImageFileHelper)
        every { ImageFileHelper.isDecodablePicture(any()) } answers { readsAsJpeg(firstArg<File>().readBytes()) }
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(ImageFileHelper)
        unmockkStatic(Uri::class)
        unmockkStatic(Log::class)
        Dispatchers.resetMain()
    }

    private fun jpeg(body: Int) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), body.toByte(), 0xFF.toByte(), 0xD9.toByte())

    private fun readsAsJpeg(bytes: ByteArray) = bytes.size >= 4 &&
        bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
        bytes[bytes.size - 2] == 0xFF.toByte() && bytes[bytes.size - 1] == 0xD9.toByte()

    private fun addressOf(file: File): Uri {
        val path = file.absolutePath
        return addressByPath.getOrPut(path) {
            val uri = mockk<Uri>(name = "file://$path")
            addressByString[uri.toString()] = uri
            fileOfAddress[uri] = File(path)
            uri
        }
    }

    private fun newViewModel(repository: FakeSessionRepository) = TracingViewModel(
        flashlightController = mockk<FlashlightController> {
            every { hasFlashlight } returns false
            every { isTorchOn } returns MutableStateFlow(false)
        },
        sessionRepository = repository,
        settingsRepository = FakeSettingsRepository(),
        ioDispatcher = testDispatcher,
        mainDispatcher = testDispatcher
    )

    private fun damagedFile(kind: String): ByteArray = when (kind) {
        "cut short" -> catBytes.copyOf(3)
        "random bytes" -> byteArrayOf(0x13, 0x37, 0x42, 0x07, 0x7F, 0x01)
        else -> byteArrayOf()
    }

    /*
     * Scenario: a damaged file that copies
     * Given a picture shown (cat.jpg picked through the screen's callback),
     * When I pick a file that copies but is no readable picture,
     * Then the picture shown before stays, its copy is still on the phone,
     * and the same message shows; the session saves it, and the next start draws it.
     */
    @Test
    fun `a jpeg cut short keeps the picture shown and its copy`() = damagedFileKeepsPicture("cut short")

    @Test
    fun `random bytes keep the picture shown and its copy`() = damagedFileKeepsPicture("random bytes")

    @Test
    fun `an empty file keeps the picture shown and its copy`() = damagedFileKeepsPicture("empty")

    private fun damagedFileKeepsPicture(kind: String) = runTest(testDispatcher) {
        damagedBytes = damagedFile(kind)
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()
        onPickerResult(context, viewModel, cat)
        testDispatcher.scheduler.advanceUntilIdle()
        val catShown = viewModel.uiState.value.overlayImageUri
        assertNotNull(catShown)
        val catFile = fileOfAddress.getValue(catShown!!)

        onPickerResult(context, viewModel, damaged)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(catShown, viewModel.uiState.value.overlayImageUri, "the picture shown before must stay")
        assertTrue(viewModel.uiState.value.showImageUnreadableMessage, "the message must show")
        assertTrue(catFile.exists(), "the copy of the picture shown must stay on the phone")
        assertEquals(catBytes.toList(), catFile.readBytes().toList())
        assertEquals(listOf(catFile.name), tempDir.list()!!.toList(), "no copy of the damaged file is left")
        assertEquals(catShown.toString(), repository.lastSavedData().imageUri)

        viewModel.saveOnStop()
        testDispatcher.scheduler.advanceUntilIdle()
        val restarted = newViewModel(repository)
        restarted.restoreSession()
        if (restarted.uiState.value.showResumeSessionDialog) restarted.onResumeSessionAccepted()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(catShown, restarted.uiState.value.overlayImageUri, "the good picture must be drawn at the next start")
    }

    @Test
    fun `the screen's callback checks the copy as a picture`() {
        val viewModel = newViewModel(FakeSessionRepository())

        onPickerResult(context, viewModel, bird)

        verify(exactly = 1) { ImageFileHelper.isDecodablePicture(any()) }
        val drawn = viewModel.uiState.value.overlayImageUri
        assertNotNull(drawn)
        assertEquals(birdBytes.toList(), fileOfAddress.getValue(drawn!!).readBytes().toList())
    }

    @Test
    fun `a damaged file with no picture before keeps none and shows the message`() = runTest(testDispatcher) {
        damagedBytes = damagedFile("cut short")
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()

        onPickerResult(context, viewModel, damaged)
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.uiState.value.overlayImageUri)
        assertTrue(viewModel.uiState.value.showImageUnreadableMessage)
        assertEquals(emptyList<String>(), tempDir.list()!!.toList())
        assertNull(repository.lastSavedData().imageUri)
    }

    @Test
    fun `nothing picked changes nothing`() {
        val viewModel = newViewModel(FakeSessionRepository())

        onPickerResult(context, viewModel, null)

        assertNull(viewModel.uiState.value.overlayImageUri)
        assertEquals(false, viewModel.uiState.value.showImageUnreadableMessage)
        assertEquals(0, viewModel.uiState.value.imageUnreadablePicks)
    }
}
