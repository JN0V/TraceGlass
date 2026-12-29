package io.github.jn0v.traceglass.feature.tracing

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.feature.tracing.settings.FakeSettingsRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

/**
 * Issue #98: what the tracing screen gives the view model when a picked picture
 * cannot be read, and what the session then saves. The screen's picker callback
 * calls [onPicturePicked]; these tests call it with the real [ImageFileHelper],
 * the real [TracingViewModel] and a session repository standing for the phone's.
 * The temp folder stands for the app's filesDir.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingScreenUnreadablePictureTest {

    @TempDir
    lateinit var tempDir: File

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var resolver: ContentResolver
    private val cat: Uri = mockk(name = "content://picker/cat.jpg")
    private val dog: Uri = mockk(name = "content://picker/dog.jpg")
    private val bird: Uri = mockk(name = "content://picker/bird.jpg")
    private val refused: Uri = mockk(name = "content://picker/refused.jpg")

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
        every { resolver.openInputStream(cat) } answers { ByteArrayInputStream(byteArrayOf(0xC)) }
        every { resolver.openInputStream(bird) } answers { ByteArrayInputStream(byteArrayOf(0xB)) }
        // A damaged file: reading it fails.
        every { resolver.openInputStream(dog) } throws IOException("damaged file")
        // An app that refuses to give the picture.
        every { resolver.openInputStream(refused) } returns null
        listOf(cat, dog, bird, refused).forEach { addressByString[it.toString()] = it }
        mockkStatic(Uri::class)
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Uri.fromFile(any()) } answers { addressOf(firstArg()) }
        every { Uri.parse(any()) } answers { addressByString.getValue(firstArg()) }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        unmockkStatic(Log::class)
        Dispatchers.resetMain()
    }

    private fun addressOf(file: File): Uri {
        val path = file.absolutePath
        return addressByPath.getOrPut(path) {
            val uri = mockk<Uri>(name = "file://$path")
            addressByString[uri.toString()] = uri
            fileOfAddress[uri] = File(path)
            uri
        }
    }

    private fun newViewModel(repository: FakeSessionRepository): TracingViewModel {
        val flashlight = mockk<FlashlightController> {
            every { hasFlashlight } returns false
            every { isTorchOn } returns MutableStateFlow(false)
        }
        return TracingViewModel(
            flashlightController = flashlight,
            sessionRepository = repository,
            settingsRepository = FakeSettingsRepository(),
            ioDispatcher = testDispatcher,
            mainDispatcher = testDispatcher
        )
    }

    private fun shown(viewModel: TracingViewModel) = viewModel.uiState.value.overlayImageUri

    /*
     * Scenario: an unreadable picture
     * Given a picture shown (cat.jpg picked and stored),
     * When I pick one that cannot be read (dog.jpg, a damaged file),
     * Then the picture shown before stays on the screen,
     * And a short message says the new one could not be read.
     */
    @Test
    fun `an unreadable picture keeps the picture shown and shows the message`() = runTest(testDispatcher) {
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()
        onPicturePicked(context, viewModel, cat)
        testDispatcher.scheduler.advanceUntilIdle()
        val catShown = shown(viewModel)
        assertNotNull(catShown)
        assertFalse(viewModel.uiState.value.showImageUnreadableMessage)

        onPicturePicked(context, viewModel, dog)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(catShown, shown(viewModel), "the picture shown before must stay")
        assertTrue(viewModel.uiState.value.showImageUnreadableMessage, "the message must show")
        assertEquals(catShown.toString(), repository.lastSavedData().imageUri)

        viewModel.onImageUnreadableMessageShown()
        assertFalse(viewModel.uiState.value.showImageUnreadableMessage)
        assertEquals(catShown, shown(viewModel))
    }

    @Test
    fun `a picture its app refuses to give keeps the picture shown and shows the message`() = runTest(testDispatcher) {
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()
        onPicturePicked(context, viewModel, cat)
        testDispatcher.scheduler.advanceUntilIdle()
        val catShown = shown(viewModel)

        onPicturePicked(context, viewModel, refused)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(catShown, shown(viewModel))
        assertTrue(viewModel.uiState.value.showImageUnreadableMessage)
        assertEquals(catShown.toString(), repository.lastSavedData().imageUri)
    }

    /*
     * Scenario: the next start
     * Given I picked an unreadable picture after a good one,
     * When I close the app and open it again (a new view model on the same repository),
     * Then the good picture is drawn.
     */
    @Test
    fun `the good picture is drawn at the next start`() = runTest(testDispatcher) {
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()
        onPicturePicked(context, viewModel, cat)
        testDispatcher.scheduler.advanceUntilIdle()
        val catShown = shown(viewModel)
        onPicturePicked(context, viewModel, dog)
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.saveOnStop()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(catShown.toString(), repository.lastSavedData().imageUri)

        val restarted = newViewModel(repository)
        restarted.restoreSession()
        if (restarted.uiState.value.showResumeSessionDialog) restarted.onResumeSessionAccepted()
        testDispatcher.scheduler.advanceUntilIdle()

        val drawn = shown(restarted)
        assertEquals(catShown, drawn, "the good picture must be drawn at the next start")
        val file = fileOfAddress.getValue(drawn!!)
        assertTrue(file.exists())
        assertEquals(listOf(0xC.toByte()), file.readBytes().toList())
    }

    /*
     * Scenario: no picture before
     * Given no picture shown,
     * When I pick one that cannot be read,
     * Then the screen stays without a picture, and the same message shows.
     */
    @Test
    fun `with no picture before the screen stays without one and the message shows`() = runTest(testDispatcher) {
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()

        onPicturePicked(context, viewModel, dog)
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(shown(viewModel))
        assertTrue(viewModel.uiState.value.showImageUnreadableMessage)
        assertNull(repository.lastSavedData().imageUri)
        assertEquals(0, repository.saveCount)
    }

    /*
     * Scenario: a good picture after a bad one
     * Given I just picked an unreadable picture,
     * When I pick a good one,
     * Then the good one is drawn at once.
     */
    @Test
    fun `a good picture after a bad one is drawn at once`() = runTest(testDispatcher) {
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()
        onPicturePicked(context, viewModel, cat)
        testDispatcher.scheduler.advanceUntilIdle()
        val catShown = shown(viewModel)
        onPicturePicked(context, viewModel, dog)
        testDispatcher.scheduler.advanceUntilIdle()

        onPicturePicked(context, viewModel, bird)
        // At once: no waiting on the dispatcher before the picture is on the screen.
        val drawn = shown(viewModel)

        assertNotNull(drawn)
        assertTrue(drawn != catShown, "the good picture must replace the one shown")
        assertEquals(listOf(0xB.toByte()), fileOfAddress.getValue(drawn!!).readBytes().toList())
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(drawn.toString(), repository.lastSavedData().imageUri)
    }
}
