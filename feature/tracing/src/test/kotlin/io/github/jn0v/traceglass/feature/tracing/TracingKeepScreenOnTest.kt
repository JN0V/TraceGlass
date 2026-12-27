package io.github.jn0v.traceglass.feature.tracing

import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.github.jn0v.traceglass.core.camera.FlashlightController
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

/**
 * The screen stays on whenever a picture is shown over the camera, not only once "Start"
 * is pressed. The rule is the screen state's `keepScreenOn`; TracingContent keys its
 * FLAG_KEEP_SCREEN_ON effect on it (that wiring needs a device, not this runner).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingKeepScreenOnTest {

    private val testDispatcher = StandardTestDispatcher()
    private val picture: Uri = mockk(name = "picture")

    private class Flashlight : FlashlightController {
        override val isTorchOn: StateFlow<Boolean> = MutableStateFlow(false)
        override val hasFlashlight: Boolean = true
        override fun toggleTorch() {}
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = TracingViewModel(
        flashlightController = Flashlight(),
        sessionRepository = FakeSessionRepository(),
        settingsRepository = FakeSettingsRepository(),
        ioDispatcher = testDispatcher,
        mainDispatcher = testDispatcher
    )

    // Picture shown
    // Given a picture shown over the camera and no session started
    // When the phone is left untouched
    // Then the app asks the system to keep the screen on
    // Clauses:
    //  - Given a picture shown: overlayImageUri set (state built with it)
    //  - Given no session: isSessionActive left false, asserted
    //  - Then asks to keep it on: keepScreenOn true
    // Cheapest wrong change: keepScreenOn = isSessionActive -> false here, red.
    @Test
    fun `a picture shown with no session keeps the screen on`() {
        val state = TracingUiState(overlayImageUri = picture)

        assertTrue(state.keepScreenOn, "a picture shown with no session must keep the screen on")
        assertFalse(state.isSessionActive)
    }

    // Picture shown, through the view model
    // Given no session started
    // When a picture is chosen (onImageSelected)
    // Then the screen state asks to keep the screen on
    // Clauses:
    //  - Given no session: isSessionActive false after the choice, asserted
    //  - the picture shown: overlayImageUri is the chosen one
    //  - Then: uiState.keepScreenOn true
    // Cheapest wrong change: keepScreenOn tied to the session alone -> false, red.
    @Test
    fun `choosing a picture keeps the screen on without Start`() = runTest(testDispatcher) {
        val vm = viewModel()
        assertFalse(vm.uiState.value.keepScreenOn, "nothing shown yet: no screen-on request")

        vm.onImageSelected(picture)
        testDispatcher.scheduler.runCurrent()

        assertTrue(vm.uiState.value.keepScreenOn, "the chosen picture must keep the screen on")
        assertEquals(picture, vm.uiState.value.overlayImageUri)
        assertFalse(vm.uiState.value.isSessionActive)
        vm.viewModelScope.cancel()
    }

    // No picture
    // Given no picture chosen and no session started
    // When the phone is left untouched
    // Then the app does not ask to keep the screen on, as today
    // Clauses:
    //  - Given no picture, no session: default state; asserted null and false
    //  - Then not asked: keepScreenOn false (state and fresh view model)
    // Cheapest wrong change: keepScreenOn = true always -> red.
    @Test
    fun `no picture and no session does not keep the screen on`() = runTest(testDispatcher) {
        val state = TracingUiState()
        assertFalse(state.keepScreenOn, "no picture, no session: no screen-on request")
        assertNull(state.overlayImageUri)
        assertFalse(state.isSessionActive)

        val vm = viewModel()
        testDispatcher.scheduler.runCurrent()
        assertFalse(vm.uiState.value.keepScreenOn, "a fresh screen asks nothing")
        vm.viewModelScope.cancel()
    }

    // Session started (kept)
    // Given a session started
    // When the phone is left untouched
    // Then the app asks to keep the screen on, as today
    // Clauses:
    //  - Given a session started, no picture: isSessionActive true, overlayImageUri null
    //  - Then asked: keepScreenOn true (state, and after "Start" in the view model)
    // Cheapest wrong change: keepScreenOn = overlayImageUri != null -> false, red.
    @Test
    fun `a started session keeps the screen on`() = runTest(testDispatcher) {
        assertTrue(TracingUiState(isSessionActive = true).keepScreenOn, "a session started must keep the screen on")

        val vm = viewModel()
        vm.onToggleSession()
        testDispatcher.scheduler.runCurrent()

        assertTrue(vm.uiState.value.keepScreenOn, "after Start the screen must stay on")
        assertTrue(vm.uiState.value.isSessionActive)
        assertNull(vm.uiState.value.overlayImageUri)
        vm.viewModelScope.cancel()
    }

    // Session stopped, picture still shown
    // Given a picture chosen, then a session started with "Start" and stopped with "Stop"
    // When the phone is left untouched
    // Then the app still asks to keep the screen on
    // Clauses:
    //  - Given the picture first: onImageSelected before both toggles, in this test
    //  - Given session stopped: isSessionActive false after the second toggle
    //  - Given picture still shown: overlayImageUri still the chosen one
    //  - Then still asked: keepScreenOn true
    // Cheapest wrong change: clearing the request on Stop (keyed on the session) -> false, red.
    @Test
    fun `stopping the session with the picture still shown keeps the screen on`() = runTest(testDispatcher) {
        val vm = viewModel()
        vm.onImageSelected(picture)
        testDispatcher.scheduler.runCurrent()

        vm.onToggleSession()
        testDispatcher.scheduler.runCurrent()
        assertTrue(vm.uiState.value.keepScreenOn, "picture shown and session started: screen on")
        vm.onToggleSession()
        testDispatcher.scheduler.runCurrent()

        assertTrue(vm.uiState.value.keepScreenOn, "after Stop, the picture still shown must keep the screen on")
        assertFalse(vm.uiState.value.isSessionActive)
        assertEquals(picture, vm.uiState.value.overlayImageUri)
        vm.viewModelScope.cancel()
    }
}
