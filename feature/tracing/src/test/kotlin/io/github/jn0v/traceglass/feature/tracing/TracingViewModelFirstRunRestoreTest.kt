package io.github.jn0v.traceglass.feature.tracing

import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.core.session.SessionData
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Restoring a saved session on the tracing screen right after the first-run walkthrough,
 * which saves a session holding nothing but the picture picked.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingViewModelFirstRunRestoreTest {

    private val testDispatcher = StandardTestDispatcher()
    private val picture: Uri = mockk(name = "pickedInWalkthrough")
    private val pictureAddress =
        "file:///data/user/0/io.github.jn0v.traceglass/files/reference_image.jpg"

    private class StubFlashlight : FlashlightController {
        override val isTorchOn: StateFlow<Boolean> = MutableStateFlow(false)
        override val hasFlashlight: Boolean = true
        override fun toggleTorch() {}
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

    private fun createViewModel(repo: FakeSessionRepository) = TracingViewModel(
        flashlightController = StubFlashlight(),
        sessionRepository = repo,
        settingsRepository = FakeSettingsRepository(),
        ioDispatcher = testDispatcher,
        mainDispatcher = testDispatcher
    )

    // Straight from the walkthrough
    // Given a saved session that holds only a picture, as the walkthrough leaves it
    //   (SessionData(imageUri = ...), every other field at its default)
    // When the tracing screen opens (restoreSession())
    // Then the picture is shown and no question is asked
    // Clauses:
    //  - only a picture saved: the repository preloaded with SessionData(imageUri) alone
    //  - no question: showResumeSessionDialog is false
    //  - the picture shown: overlayImageUri is the parsed picture
    // Cheapest wrong change: never show the dialog -> no picture shown, red on overlayImageUri.
    @Test
    fun `a session holding only a picture is shown without a question`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository().apply { save(SessionData(imageUri = pictureAddress)) }
        val vm = createViewModel(repo)

        vm.restoreSession()

        assertFalse(vm.uiState.value.showResumeSessionDialog, "\"Resume session?\" asked right after the walkthrough")
        assertEquals(picture, vm.uiState.value.overlayImageUri, "picture shown on the tracing screen")
        vm.viewModelScope.cancel()
    }

    // Changes are kept afterwards
    // Given that picture shown without a question (a session holding only it, restored;
    //   the absence of the question itself is checked by the test above)
    // When I set the opacity to 80 % and the session is saved (debounced save run out)
    // Then the saved session holds the picture and 80 %
    // Clauses:
    //  - saved: the repository's last data changed from what was preloaded
    //  - 80 %: saved overlayOpacity is 0.8
    //  - the picture: saved imageUri is the shown picture's address
    // Cheapest wrong change: show the picture but leave the restore unfinished -> no save,
    // the saved opacity stays at its default, red.
    @Test
    fun `changes after a picture-only restore are saved with the picture`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository().apply { save(SessionData(imageUri = pictureAddress)) }
        val vm = createViewModel(repo)
        vm.restoreSession()

        vm.onOpacityChanged(0.8f)
        testDispatcher.scheduler.advanceUntilIdle()

        val saved = repo.lastSavedData()
        assertEquals(0.8f, saved.overlayOpacity, "opacity saved")
        assertEquals(picture.toString(), saved.imageUri, "picture saved")
        vm.viewModelScope.cancel()
    }

    // Returning user (kept as today)
    // Given a saved session with a picture moved by 120 px
    // When the tracing screen opens
    // Then "Resume session?" is asked
    // Clauses:
    //  - moved: overlayOffsetX = 120f beside the picture
    //  - asked: showResumeSessionDialog is true
    // Cheapest wrong change: skip the dialog for any saved picture -> red.
    @Test
    fun `a session with a moved picture asks to resume`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository().apply {
            save(SessionData(imageUri = pictureAddress, overlayOffsetX = 120f))
        }
        val vm = createViewModel(repo)

        vm.restoreSession()

        assertTrue(vm.uiState.value.showResumeSessionDialog, "\"Resume session?\" asked")
        vm.viewModelScope.cancel()
    }

    // Returning user, started session (kept as today)
    // Given a saved session with a picture and a started session
    // When the tracing screen opens
    // Then "Resume session?" is asked
    // Clauses:
    //  - started: isSessionActive = true beside the picture, nothing else changed
    //  - asked: showResumeSessionDialog is true
    // Cheapest wrong change: compare only the overlay fields to their defaults -> red.
    @Test
    fun `a started session with a picture asks to resume`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository().apply {
            save(SessionData(imageUri = pictureAddress, isSessionActive = true))
        }
        val vm = createViewModel(repo)

        vm.restoreSession()

        assertTrue(vm.uiState.value.showResumeSessionDialog, "\"Resume session?\" asked")
        vm.viewModelScope.cancel()
    }

    // No session (kept as today)
    // Given nothing saved
    // When the tracing screen opens
    // Then no question is asked and no picture is shown
    // Clauses:
    //  - nothing saved: a fresh repository
    //  - no question: dialog false
    //  - no picture: overlayImageUri null
    // Cheapest wrong change: apply the empty session as a picture-only one with a parsed null -> red.
    @Test
    fun `nothing saved asks nothing and shows no picture`() = runTest(testDispatcher) {
        val repo = FakeSessionRepository()
        val vm = createViewModel(repo)

        vm.restoreSession()

        assertFalse(vm.uiState.value.showResumeSessionDialog, "no question with nothing saved")
        assertNull(vm.uiState.value.overlayImageUri, "no picture with nothing saved")
        vm.viewModelScope.cancel()
    }
}
