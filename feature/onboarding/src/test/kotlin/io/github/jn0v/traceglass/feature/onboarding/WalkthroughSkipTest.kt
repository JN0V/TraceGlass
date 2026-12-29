package io.github.jn0v.traceglass.feature.onboarding

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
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
 * The walkthrough can be left by "Skip" while it searches for markers or waits for a
 * picture, and "Skip" is offered only on those two steps.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WalkthroughSkipTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeOnboardingRepo: FakeOnboardingRepository
    private lateinit var fakeSessionRepo: FakeSessionRepository
    private lateinit var vm: WalkthroughViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeOnboardingRepo = FakeOnboardingRepository()
        fakeSessionRepo = FakeSessionRepository()
        vm = WalkthroughViewModel(
            onboardingRepository = fakeOnboardingRepo,
            sessionRepository = fakeSessionRepo
        )
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun runVmTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher) {
        try {
            block()
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    /*
     * No markers at hand.
     * Given the walkthrough searching for markers for 15 s,
     * When I tap "Skip" (onSkip()),
     * Then the tracing screen opens (step COMPLETED), no picture is saved and the
     * seconds counter has stopped.
     * Clauses:
     * - searching for 15 s: startDetection() then 15 s of virtual time, elapsed is 15.
     * - tracing screen opens: step == COMPLETED.
     * - no picture saved: session repository saveCount == 0, imageUri null.
     * - tooltip_shown left untouched: setTooltipShownCount == 0.
     * - counter stopped: elapsedSeconds unchanged after 5 more seconds.
     * Cheapest cheat: setting the step without cancelling the timer; the last check fails.
     */
    @Test
    fun `onSkip while detecting completes without saving and stops the timer`() = runVmTest {
        vm.startDetection()
        advanceTimeBy(15_100)
        assertEquals(15, vm.uiState.value.elapsedSeconds)

        vm.onSkip()
        advanceTimeBy(100)

        assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)
        val elapsedAtSkip = vm.uiState.value.elapsedSeconds
        advanceTimeBy(5_000)
        assertEquals(0, fakeSessionRepo.saveCount)
        assertNull(vm.uiState.value.imageUri)
        assertEquals(0, fakeOnboardingRepo.setTooltipShownCount)
        assertEquals(elapsedAtSkip, vm.uiState.value.elapsedSeconds)
        assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)
    }

    /*
     * Picker closed.
     * Given the walkthrough waiting for a picture after the picker was closed empty
     * (onProceedToPickImage(), no onImagePicked: a closed picker calls nothing),
     * When I tap "Skip" (onSkip()),
     * Then the tracing screen opens (step COMPLETED) with no picture saved.
     * Clauses: step == COMPLETED; saveCount == 0 and imageUri null;
     * tooltip_shown untouched: setTooltipShownCount == 0.
     * Cheapest cheat: onSkip reusing onTooltipDismissed; the tooltip count fails.
     */
    @Test
    fun `onSkip while picking an image completes without saving`() = runVmTest {
        vm.onProceedToPickImage()
        assertEquals(WalkthroughStep.PICK_IMAGE, vm.uiState.value.step)

        vm.onSkip()
        advanceUntilIdle()

        assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)
        assertEquals(0, fakeSessionRepo.saveCount)
        assertNull(vm.uiState.value.imageUri)
        assertEquals(0, fakeOnboardingRepo.setTooltipShownCount)
    }

    /*
     * Picker again (kept as today, its ViewModel half).
     * Given the walkthrough waiting for a picture after the picker was closed empty,
     * When I tap "Choose a picture" and pick one (onImagePicked),
     * Then the walkthrough goes on to its opacity tooltip with that picture.
     * Clauses: step == SHOW_TOOLTIP; imageUri is that picture; that picture saved.
     * The "Choose a picture" button itself is Compose code launching the picker;
     * no test of this runner can tap it, a person checks it on a device.
     */
    @Test
    fun `picking an image after the picker was closed goes on to the tooltip`() = runVmTest {
        vm.onProceedToPickImage()

        vm.onImagePicked("file:///x.jpg")
        advanceUntilIdle()

        assertEquals(WalkthroughStep.SHOW_TOOLTIP, vm.uiState.value.step)
        assertEquals("file:///x.jpg", vm.uiState.value.imageUri)
        assertEquals(1, fakeSessionRepo.saveCount)
        assertEquals("file:///x.jpg", fakeSessionRepo.lastSavedData().imageUri)
    }

    /*
     * Markers found (kept as today).
     * Given the four steps done in order (detection, markers found, picture picked,
     * tooltip shown),
     * When I dismiss the tooltip,
     * Then the tracing screen opens (COMPLETED) with the picture.
     * Clauses: step == COMPLETED; the picture is the one saved and still in the state;
     * the tooltip flag is persisted once.
     */
    @Test
    fun `dismissing the tooltip after the four steps completes with the picture`() = runVmTest {
        vm.startDetection()
        advanceTimeBy(2_000)
        vm.onMarkersDetected()
        vm.onProceedToPickImage()
        vm.onImagePicked("file:///x.jpg")
        advanceUntilIdle()

        vm.onTooltipDismissed()
        advanceUntilIdle()

        assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)
        assertEquals("file:///x.jpg", vm.uiState.value.imageUri)
        assertEquals(1, fakeSessionRepo.saveCount)
        assertEquals("file:///x.jpg", fakeSessionRepo.lastSavedData().imageUri)
        assertEquals(1, fakeOnboardingRepo.setTooltipShownCount)
    }

    /*
     * Where "Skip" is shown is a rule of the state: canSkip per step, each step reached
     * through the ViewModel's own functions.
     * Given the walkthrough searching for markers, Then canSkip is true.
     */
    @Test
    fun `canSkip is true while detecting markers`() = runVmTest {
        vm.startDetection()
        advanceTimeBy(100)
        assertEquals(WalkthroughStep.DETECTING_MARKERS, vm.uiState.value.step)
        assertTrue(vm.uiState.value.canSkip)
    }

    /* Given the walkthrough waiting for a picture, Then canSkip is true. */
    @Test
    fun `canSkip is true while picking an image`() {
        vm.onProceedToPickImage()
        assertEquals(WalkthroughStep.PICK_IMAGE, vm.uiState.value.step)
        assertTrue(vm.uiState.value.canSkip)
    }

    /*
     * No skip at the end.
     * Given the walkthrough on "Markers detected!", When I look, Then no "Skip":
     * canSkip is false.
     */
    @Test
    fun `canSkip is false when markers are found`() = runVmTest {
        vm.startDetection()
        advanceTimeBy(2_000)
        vm.onMarkersDetected()
        assertEquals(WalkthroughStep.MARKERS_FOUND, vm.uiState.value.step)
        assertFalse(vm.uiState.value.canSkip)
    }

    /*
     * No skip at the end.
     * Given the walkthrough on its tooltip, When I look, Then no "Skip":
     * canSkip is false.
     */
    @Test
    fun `canSkip is false on the tooltip`() = runVmTest {
        vm.onProceedToPickImage()
        vm.onImagePicked("file:///x.jpg")
        advanceUntilIdle()
        assertEquals(WalkthroughStep.SHOW_TOOLTIP, vm.uiState.value.step)
        assertFalse(vm.uiState.value.canSkip)
    }

    /* Given the walkthrough completed, Then canSkip is false. */
    @Test
    fun `canSkip is false when completed`() = runVmTest {
        vm.onProceedToPickImage()
        vm.onSkip()
        advanceUntilIdle()
        assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)
        assertFalse(vm.uiState.value.canSkip)
    }
}
