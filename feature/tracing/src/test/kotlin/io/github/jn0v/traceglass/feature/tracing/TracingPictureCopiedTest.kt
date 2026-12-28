package io.github.jn0v.traceglass.feature.tracing

import android.net.Uri
import io.github.jn0v.traceglass.core.camera.FlashlightController
import io.github.jn0v.traceglass.feature.tracing.settings.FakeSettingsRepository
import io.mockk.every
import io.mockk.mockk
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Issue #98: [onPictureCopied], the screen's handling of the copy's result, and the view
 * model's [TracingViewModel.onImageUnreadable] entry point with its message field.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingPictureCopiedTest {

    private val testDispatcher = StandardTestDispatcher()
    private val cat: Uri = mockk(name = "file:///files/cat.jpg")
    private val bird: Uri = mockk(name = "file:///files/bird.jpg")

    @BeforeEach
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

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

    @Test
    fun `a null copy keeps the picture shown, saves it, and shows the message`() = runTest(testDispatcher) {
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()
        onPictureCopied(viewModel, cat)
        testDispatcher.scheduler.advanceUntilIdle()

        onPictureCopied(viewModel, null)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(cat, viewModel.uiState.value.overlayImageUri)
        assertTrue(viewModel.uiState.value.showImageUnreadableMessage)
        assertEquals(cat.toString(), repository.lastSavedData().imageUri)

        viewModel.saveOnStop()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(cat.toString(), repository.lastSavedData().imageUri)
    }

    @Test
    fun `a null copy with no picture before keeps none and shows the message`() = runTest(testDispatcher) {
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()

        onPictureCopied(viewModel, null)
        testDispatcher.scheduler.advanceUntilIdle()

        assertNull(viewModel.uiState.value.overlayImageUri)
        assertTrue(viewModel.uiState.value.showImageUnreadableMessage)
        assertNull(repository.lastSavedData().imageUri)
    }

    @Test
    fun `a good picture after an unreadable one clears the message and is drawn at once`() = runTest(testDispatcher) {
        val repository = FakeSessionRepository()
        val viewModel = newViewModel(repository)
        viewModel.restoreSession()
        onPictureCopied(viewModel, cat)
        onPictureCopied(viewModel, null)
        assertTrue(viewModel.uiState.value.showImageUnreadableMessage)

        onPictureCopied(viewModel, bird)

        assertEquals(bird, viewModel.uiState.value.overlayImageUri)
        assertFalse(viewModel.uiState.value.showImageUnreadableMessage)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(bird.toString(), repository.lastSavedData().imageUri)
    }

    @Test
    fun `dismissing the message clears it and keeps the picture`() = runTest(testDispatcher) {
        val viewModel = newViewModel(FakeSessionRepository())
        viewModel.restoreSession()
        onPictureCopied(viewModel, cat)
        viewModel.onImageUnreadable()

        viewModel.onImageUnreadableMessageShown()

        assertFalse(viewModel.uiState.value.showImageUnreadableMessage)
        assertEquals(cat, viewModel.uiState.value.overlayImageUri)
    }
}
