package io.github.jn0v.traceglass.feature.tracing

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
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
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class TracingViewModelPictureResumeTest {

    @TempDir
    lateinit var filesDir: File

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var resolver: ContentResolver
    private val pictureA: Uri = mockk(name = "content://picker/A")
    private val pictureB: Uri = mockk(name = "content://picker/B")
    /** Like android.net.Uri: one address per file path, parsed back from its string. */
    private val addressesByString = mutableMapOf<String, Uri>()
    private val storedFiles = mutableListOf<File>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        resolver = mockk()
        context = mockk {
            every { contentResolver } returns resolver
            every { filesDir } returns this@TracingViewModelPictureResumeTest.filesDir
        }
        every { resolver.getType(any()) } returns "image/jpeg"
        every { resolver.openInputStream(pictureA) } answers { ByteArrayInputStream(byteArrayOf(0x0A)) }
        every { resolver.openInputStream(pictureB) } answers { ByteArrayInputStream(byteArrayOf(0x0B)) }
        mockkStatic(Uri::class)
        every { Uri.fromFile(any()) } answers {
            val file = firstArg<File>()
            storedFiles.add(file)
            val text = "file://${file.absolutePath}"
            addressesByString.getOrPut(text) {
                mockk { every { this@mockk.toString() } returns text }
            }
        }
        every { Uri.parse(any()) } answers {
            addressesByString.getValue(firstArg())
        }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        Dispatchers.resetMain()
    }

    private fun createViewModel(repo: FakeSessionRepository): TracingViewModel {
        val flashlight = mockk<FlashlightController> {
            every { isTorchOn } returns MutableStateFlow(false)
            every { hasFlashlight } returns false
        }
        return TracingViewModel(
            flashlightController = flashlight,
            sessionRepository = repo,
            settingsRepository = FakeSettingsRepository(),
            ioDispatcher = testDispatcher,
            mainDispatcher = testDispatcher
        )
    }

    /*
     * Resume.
     * Given a second picture picked (A then B, each stored by ImageFileHelper
     * and handed to onImageSelected, as the tracing screen does),
     * When the session is saved and resumed (a new TracingViewModel on the same repository),
     * Then the address resumed is the second picture's and its file exists.
     * Clauses:
     * - saved: SessionData.imageUri is the second picture's address.
     * - the second picture's: the resumed overlayImageUri is B's address and
     *   not A's (assertNotEquals; equal on today's code, one name for both).
     * - its file exists: the file behind it exists and holds B's bytes.
     * Cheapest cheat: save the first address; refused by the saved-address check.
     */
    @Test
    fun `resuming after a second picture shows the second picture`() = runTest {
        val repo = FakeSessionRepository()
        val vm1 = createViewModel(repo)
        vm1.restoreSession()

        val first = ImageFileHelper.copyImageToInternal(context, pictureA)
        vm1.onImageSelected(first)
        testDispatcher.scheduler.advanceUntilIdle()
        val second = ImageFileHelper.copyImageToInternal(context, pictureB)
        vm1.onImageSelected(second)
        testDispatcher.scheduler.advanceUntilIdle()
        vm1.saveSession()

        val secondAddress = "file://${storedFiles[1].absolutePath}"
        val firstAddress = "file://${storedFiles[0].absolutePath}"
        assertEquals(secondAddress, repo.lastSavedData().imageUri)

        val vm2 = createViewModel(repo)
        vm2.restoreSession()
        if (vm2.uiState.value.showResumeSessionDialog) vm2.onResumeSessionAccepted()
        testDispatcher.scheduler.advanceUntilIdle()

        val resumed = vm2.uiState.value.overlayImageUri
        assertNotNull(resumed)
        assertEquals(secondAddress, resumed.toString())
        assertNotEquals(firstAddress, resumed.toString(), "the resumed address must not be the first picture's")
        val resumedFile = File(resumed.toString().removePrefix("file://"))
        assertTrue(resumedFile.exists(), "the resumed picture's file must exist")
        assertEquals(listOf<Byte>(0x0B), resumedFile.readBytes().toList())
    }
}
