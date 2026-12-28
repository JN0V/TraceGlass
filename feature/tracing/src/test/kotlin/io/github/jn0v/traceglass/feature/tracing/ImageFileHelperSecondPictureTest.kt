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
import org.junit.jupiter.api.Assertions.assertNotEquals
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
 * Picking a second reference picture must give it an address of its own,
 * so the screen is told to show something new.
 * The temp folder stands for the app's filesDir; Uri.fromFile is stubbed
 * so that, like android.net.Uri, two addresses of one file are equal.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImageFileHelperSecondPictureTest {

    @TempDir
    lateinit var tempDir: File

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var resolver: ContentResolver
    private val pickedA: Uri = mockk(name = "content://picker/A")
    private val pickedB: Uri = mockk(name = "content://picker/B")
    private val unreadable: Uri = mockk(name = "content://picker/unreadable")

    /** One address per file path, as android.net.Uri compares them. */
    private val addressByPath = mutableMapOf<String, Uri>()
    private val addressByString = mutableMapOf<String, Uri>()
    private val fileOfAddress = mutableMapOf<Uri, File>()
    /** Every File handed to Uri.fromFile by the code, in order. */
    private val storedFiles = mutableListOf<File>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        resolver = mockk()
        context = mockk {
            every { contentResolver } returns resolver
            every { filesDir } returns tempDir
        }
        every { resolver.getType(any()) } returns "image/jpeg"
        every { resolver.openInputStream(pickedA) } answers { ByteArrayInputStream(byteArrayOf(0xA)) }
        every { resolver.openInputStream(pickedB) } answers { ByteArrayInputStream(byteArrayOf(0xB)) }
        every { resolver.openInputStream(unreadable) } throws IOException("cannot read")
        mockkStatic(Uri::class)
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Uri.fromFile(any()) } answers {
            val file = firstArg<File>()
            storedFiles.add(file)
            addressOf(file)
        }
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

    /*
     * Second picture
     * Given a JPEG picture shown over the camera (A stored),
     * When I pick another JPEG picture (B),
     * Then the screen is told to show a new address, different from the first.
     * Clauses:
     * - a new address: assertNotEquals(first, second)
     * - it is a different file: the two Files handed to Uri.fromFile differ
     * - the address shows the second picture: its file holds B's byte
     * - both JPEG: getType answers image/jpeg for both (setup)
     * Cheapest cheat: a fresh address on the same file; refused by the file checks.
     */
    @Test
    fun `a second jpeg picture gets an address of its own`() {
        val first = ImageFileHelper.copyImageToInternal(context, pickedA)
        val second = ImageFileHelper.copyImageToInternal(context, pickedB)

        assertNotEquals(first, second, "the second picture must get a new address")
        assertNotNull(second)
        assertEquals(2, storedFiles.size)
        assertNotEquals(storedFiles[0].absolutePath, storedFiles[1].absolutePath)
        assertEquals(listOf(0xB.toByte()), fileOfAddress.getValue(second!!).readBytes().toList())
    }

    /*
     * Same picture again
     * Given a picture shown (A stored, then B stored and shown),
     * When I pick the same file again (B),
     * Then it is stored and shown under a new address.
     * Clauses:
     * - a new address: differs from B's address shown, and from A's earlier one
     *   (a scheme switching between two fixed names reuses A's path on this third pick)
     * - a new file: the third File handed to Uri.fromFile differs from both earlier ones
     * - stored: the new address's file exists and holds B's byte
     * The short pauses stand for a person's picks, never within one millisecond.
     * Cheapest cheat: returning the old address for equal bytes, or alternating
     * two names; refused by the address and path checks.
     */
    @Test
    fun `the same picture picked again gets a new address`() {
        val first = ImageFileHelper.copyImageToInternal(context, pickedA)
        Thread.sleep(5)
        val shown = ImageFileHelper.copyImageToInternal(context, pickedB)
        Thread.sleep(5)
        val again = ImageFileHelper.copyImageToInternal(context, pickedB)

        assertNotEquals(shown, again, "the same file picked again must get a new address")
        assertNotEquals(first, again, "the picture picked again must not reuse an earlier address")
        assertNotNull(again)
        assertEquals(3, storedFiles.size)
        assertNotEquals(storedFiles[0].absolutePath, storedFiles[2].absolutePath)
        assertNotEquals(storedFiles[1].absolutePath, storedFiles[2].absolutePath)
        val againFile = fileOfAddress.getValue(again!!)
        assertTrue(againFile.exists())
        assertEquals(listOf(0xB.toByte()), againFile.readBytes().toList())
    }

    /*
     * One file kept
     * Given two pictures picked one after the other (A then B),
     * When the second is stored,
     * Then the app's storage holds the second picture's file and no file of the first.
     * Clauses:
     * - no file of the first: the File given for A no longer exists
     * - the second's file is there with B's byte
     * - nothing else: the folder lists exactly the second's file
     * Cheapest cheat: keeping every picture; refused by the first and last checks.
     */
    @Test
    fun `only the second picture's file is kept`() {
        ImageFileHelper.copyImageToInternal(context, pickedA)
        val firstFile = storedFiles.single()
        ImageFileHelper.copyImageToInternal(context, pickedB)
        val secondFile = storedFiles.last()

        assertFalse(firstFile.exists(), "the first picture's file must be gone: $firstFile")
        assertTrue(secondFile.exists())
        assertEquals(listOf(0xB.toByte()), secondFile.readBytes().toList())
        assertEquals(listOf(secondFile.name), tempDir.list()!!.toList())
    }

    /*
     * Picture from the walkthrough
     * Given a picture stored by the first-run walkthrough as reference_image.jpg,
     * When I pick another JPEG on the tracing screen,
     * Then the new picture has a new address and the walkthrough's file is gone.
     * Clauses:
     * - the walkthrough's picture: reference_image.jpg written in filesDir (setup)
     * - a new address: differs from the address of reference_image.jpg
     * - the walkthrough's file is gone: reference_image.jpg no longer exists
     * - the new picture is stored: its file holds B's byte
     * Cheapest cheat: overwriting reference_image.jpg; refused by the first two checks.
     */
    @Test
    fun `a picture picked after the walkthrough's gets a new address and removes it`() {
        val walkthroughFile = File(tempDir, "reference_image.jpg")
        walkthroughFile.writeBytes(byteArrayOf(0x1))
        val walkthroughAddress = addressOf(walkthroughFile)

        val picked = ImageFileHelper.copyImageToInternal(context, pickedB)

        assertNotEquals(walkthroughAddress, picked, "the new picture must not take the walkthrough's address")
        assertFalse(walkthroughFile.exists(), "the walkthrough's reference_image.jpg must be gone")
        assertNotNull(picked)
        assertEquals(listOf(0xB.toByte()), fileOfAddress.getValue(picked!!).readBytes().toList())
    }

    /*
     * Resume
     * Given a second picture picked (A then B, each given to onImageSelected),
     * When the session is saved and resumed (a new view model on the same repository),
     * Then the address resumed is the second picture's and its file exists.
     * Clauses:
     * - not the first's: the resumed address differs from A's
     * - the second's: the resumed address equals B's
     * - its file exists, with B's byte
     * - saved: the repository's imageUri is B's address
     * Cheapest cheat: saving the first picture; refused by the first check.
     */
    @Test
    fun `a resumed session shows the second picture`() = runTest(testDispatcher) {
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()
        val first = ImageFileHelper.copyImageToInternal(context, pickedA)
        val second = ImageFileHelper.copyImageToInternal(context, pickedB)
        viewModel.onImageSelected(first)
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.onImageSelected(second)
        testDispatcher.scheduler.advanceUntilIdle()

        val resumedViewModel = newViewModel(repository)
        resumedViewModel.restoreSession()
        if (resumedViewModel.uiState.value.showResumeSessionDialog) {
            resumedViewModel.onResumeSessionAccepted()
        }
        testDispatcher.scheduler.advanceUntilIdle()
        val resumed = resumedViewModel.uiState.value.overlayImageUri

        assertNotEquals(first, resumed, "the resumed address must not be the first picture's")
        assertEquals(second, resumed)
        assertEquals(second.toString(), repository.lastSavedData().imageUri)
        val resumedFile = fileOfAddress.getValue(resumed!!)
        assertTrue(resumedFile.exists())
        assertEquals(listOf(0xB.toByte()), resumedFile.readBytes().toList())
    }

    /*
     * Unreadable picture (kept)
     * Given a picture shown (A stored and given to onImageSelected),
     * When I pick a picture that cannot be read,
     * Then nothing is stored and the picture shown before stays.
     * Clauses:
     * - nothing stored: null returned, no new File handed to Uri.fromFile,
     *   the folder still lists only A's file, which still holds A's byte
     * - the picture before stays: overlayImageUri is still A's address
     * Cheapest cheat: deleting the old file before reading; refused by the folder checks.
     */
    @Test
    fun `an unreadable picture stores nothing and keeps the picture shown`() = runTest(testDispatcher) {
        val viewModel = newViewModel(FakeSessionRepository())
        viewModel.restoreSession()
        val first = ImageFileHelper.copyImageToInternal(context, pickedA)
        viewModel.onImageSelected(first)
        testDispatcher.scheduler.advanceUntilIdle()
        val firstFile = storedFiles.single()

        val result = ImageFileHelper.copyImageToInternal(context, unreadable)
        viewModel.onImageSelected(result)
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(result)
        assertEquals(1, storedFiles.size)
        assertEquals(listOf(firstFile.name), tempDir.list()!!.toList())
        assertEquals(listOf(0xA.toByte()), firstFile.readBytes().toList())
        assertEquals(first, viewModel.uiState.value.overlayImageUri)
    }
}
