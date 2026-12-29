package io.github.jn0v.traceglass.feature.onboarding

import androidx.lifecycle.viewModelScope
import io.github.jn0v.traceglass.core.session.SessionData
import io.github.jn0v.traceglass.core.session.SessionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WalkthroughViewModelTest {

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

    /**
     * Wraps [runTest] and cancels [vm]'s viewModelScope in a finally block.
     * Prevents runTest from hanging when the ViewModel has infinite coroutines
     * (e.g. the detection timer's while(true) loop).
     */
    private fun runVmTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher) {
        try {
            block()
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Nested
    inner class Detection {
        @Test
        fun `initial step is DETECTING_MARKERS`() {
            assertEquals(WalkthroughStep.DETECTING_MARKERS, vm.uiState.value.step)
        }

        @Test
        fun `startDetection resets state`() = runVmTest {
            vm.startDetection()
            advanceTimeBy(100)
            assertEquals(WalkthroughStep.DETECTING_MARKERS, vm.uiState.value.step)
            assertEquals(0, vm.uiState.value.elapsedSeconds)
        }

        @Test
        fun `timer increments elapsed seconds`() = runVmTest {
            vm.startDetection()
            advanceTimeBy(3100)
            assertEquals(3, vm.uiState.value.elapsedSeconds)
        }

        @Test
        fun `shows guidance after 10 seconds without markers`() = runVmTest {
            vm.startDetection()
            advanceTimeBy(10100)
            assertTrue(vm.uiState.value.showGuidance)
        }

        @Test
        fun `no guidance before 10 seconds`() = runVmTest {
            vm.startDetection()
            advanceTimeBy(9100)
            assertFalse(vm.uiState.value.showGuidance)
        }
    }

    @Nested
    inner class MarkerDetection {
        @Test
        fun `onMarkersDetected transitions to MARKERS_FOUND`() = runVmTest {
            vm.startDetection()
            advanceTimeBy(2000)
            vm.onMarkersDetected()
            assertEquals(WalkthroughStep.MARKERS_FOUND, vm.uiState.value.step)
            assertTrue(vm.uiState.value.markersDetected)
        }

        @Test
        fun `onMarkersDetected hides guidance`() = runVmTest {
            vm.startDetection()
            advanceTimeBy(11000)
            assertTrue(vm.uiState.value.showGuidance)
            vm.onMarkersDetected()
            assertFalse(vm.uiState.value.showGuidance)
        }
    }

    @Nested
    inner class StepFlow {
        @Test
        fun `onProceedToPickImage transitions to PICK_IMAGE`() {
            vm.onProceedToPickImage()
            assertEquals(WalkthroughStep.PICK_IMAGE, vm.uiState.value.step)
        }

        @Test
        fun `onImagePicked transitions to SHOW_TOOLTIP and stores imageUri`() = runVmTest {
            vm.onImagePicked("file:///data/reference_image.jpg")
            advanceUntilIdle()
            assertEquals(WalkthroughStep.SHOW_TOOLTIP, vm.uiState.value.step)
            assertEquals("file:///data/reference_image.jpg", vm.uiState.value.imageUri)
        }

        @Test
        fun `onImagePicked saves image URI to session repository`() = runVmTest {
            vm.onImagePicked("file:///data/reference_image.jpg")
            advanceUntilIdle()
            assertEquals(1, fakeSessionRepo.saveCount)
            assertEquals("file:///data/reference_image.jpg", fakeSessionRepo.lastSavedData().imageUri)
        }

        @Test
        fun `onTooltipDismissed transitions to COMPLETED`() = runVmTest {
            vm.onTooltipDismissed()
            advanceUntilIdle()
            assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)
        }

        @Test
        fun `onTooltipDismissed persists tooltip shown flag`() = runVmTest {
            vm.onTooltipDismissed()
            advanceUntilIdle()
            assertEquals(1, fakeOnboardingRepo.setTooltipShownCount)
        }
    }

    @Nested
    inner class Skip {
        @Test
        fun `onSkip after 15 s of detection completes, saves nothing and stops the timer`() = runVmTest {
            vm.startDetection()
            advanceTimeBy(15_100)
            assertEquals(15, vm.uiState.value.elapsedSeconds)

            vm.onSkip()
            advanceUntilIdle()
            assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)
            assertEquals(0, fakeSessionRepo.saveCount)
            assertNull(vm.uiState.value.imageUri)
            assertEquals(0, fakeOnboardingRepo.setTooltipShownCount)

            advanceTimeBy(5_000)
            assertEquals(15, vm.uiState.value.elapsedSeconds)
            assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)
        }

        @Test
        fun `onSkip while picking an image completes and saves nothing`() = runVmTest {
            vm.onProceedToPickImage()
            vm.onSkip()
            advanceUntilIdle()
            assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)
            assertEquals(0, fakeSessionRepo.saveCount)
            assertEquals(0, fakeOnboardingRepo.setTooltipShownCount)
        }

        @Test
        fun `picking an image on PICK_IMAGE still leads to the tooltip`() = runVmTest {
            vm.onProceedToPickImage()
            vm.onImagePicked("file:///x.jpg")
            advanceUntilIdle()
            assertEquals(WalkthroughStep.SHOW_TOOLTIP, vm.uiState.value.step)
            assertEquals("file:///x.jpg", vm.uiState.value.imageUri)
        }
    }

    @Nested
    inner class CanSkip {
        @Test
        fun `canSkip is true on DETECTING_MARKERS`() {
            assertTrue(WalkthroughUiState(step = WalkthroughStep.DETECTING_MARKERS).canSkip)
        }

        @Test
        fun `canSkip is false on MARKERS_FOUND`() {
            assertFalse(WalkthroughUiState(step = WalkthroughStep.MARKERS_FOUND).canSkip)
        }

        @Test
        fun `canSkip is true on PICK_IMAGE`() {
            assertTrue(WalkthroughUiState(step = WalkthroughStep.PICK_IMAGE).canSkip)
        }

        @Test
        fun `canSkip is false on SHOW_TOOLTIP`() {
            assertFalse(WalkthroughUiState(step = WalkthroughStep.SHOW_TOOLTIP).canSkip)
        }

        @Test
        fun `canSkip is false on COMPLETED`() {
            assertFalse(WalkthroughUiState(step = WalkthroughStep.COMPLETED).canSkip)
        }
    }

    @Nested
    inner class FullFlow {
        @Test
        fun `complete walkthrough flow from detection to completion`() = runVmTest {
            // Start detection
            vm.startDetection()
            advanceTimeBy(2000)
            assertEquals(WalkthroughStep.DETECTING_MARKERS, vm.uiState.value.step)

            // Markers detected
            vm.onMarkersDetected()
            assertEquals(WalkthroughStep.MARKERS_FOUND, vm.uiState.value.step)

            // Proceed to pick image
            vm.onProceedToPickImage()
            assertEquals(WalkthroughStep.PICK_IMAGE, vm.uiState.value.step)

            // Image picked
            vm.onImagePicked("file:///data/reference_image.jpg")
            advanceUntilIdle()
            assertEquals(WalkthroughStep.SHOW_TOOLTIP, vm.uiState.value.step)

            // Tooltip dismissed
            vm.onTooltipDismissed()
            advanceUntilIdle()
            assertEquals(WalkthroughStep.COMPLETED, vm.uiState.value.step)

            // Verify persistence
            assertEquals(1, fakeSessionRepo.saveCount)
            assertEquals(1, fakeOnboardingRepo.setTooltipShownCount)
        }
    }

    /*
     * Two markers, as the walkthrough's state shows it.
     * Given the walkthrough searching (startDetection), When the analyser reports
     * 2 markers in view (onMarkersInView(2)), Then uiState.markersInView is 2 and
     * the step stays DETECTING_MARKERS (keeps searching).
     * Clauses:
     * - searching: startDetection, step DETECTING_MARKERS.
     * - count 2: markersInView 2 (a count left at 0 fails).
     * - keeps searching: step still DETECTING_MARKERS, markersDetected false.
     */
    @Test
    fun `onMarkersInView while searching sets the count shown`() = runVmTest {
        vm.startDetection()
        advanceTimeBy(1100)

        vm.onMarkersInView(2)

        assertEquals(2, vm.uiState.value.markersInView)
        assertEquals(WalkthroughStep.DETECTING_MARKERS, vm.uiState.value.step)
        assertFalse(vm.uiState.value.markersDetected)
    }

    /*
     * Count follows the camera, as the walkthrough's state shows it.
     * Given three markers reported while searching, then none,
     * When both counts reach the view model, Then markersInView goes from 3 to 0.
     * Clauses:
     * - 3 shown first: assert 3 after onMarkersInView(3).
     * - then 0: assert 0 after onMarkersInView(0) (a count that only rises fails).
     */
    @Test
    fun `the count shown follows the analyser from 3 to 0`() = runVmTest {
        vm.startDetection()
        advanceTimeBy(1100)

        vm.onMarkersInView(3)
        assertEquals(3, vm.uiState.value.markersInView)

        vm.onMarkersInView(0)
        assertEquals(0, vm.uiState.value.markersInView)
    }

    /*
     * Confirmed stays confirmed: the count is not shown nor updated after the confirmation.
     * Given 2 markers reported while searching, then the setup confirmed (onMarkersDetected),
     * When a later picture reports 0 markers, Then markersInView keeps 2 and the step
     * stays MARKERS_FOUND.
     * Clauses:
     * - confirmed after a count of 2: onMarkersInView(2), onMarkersDetected.
     * - not updated: markersInView still 2 after onMarkersInView(0).
     * - confirmation kept: step MARKERS_FOUND, markersDetected true.
     */
    @Test
    fun `onMarkersInView after the confirmation leaves the count unchanged`() = runVmTest {
        vm.startDetection()
        advanceTimeBy(1100)
        vm.onMarkersInView(2)
        vm.onMarkersDetected()

        vm.onMarkersInView(0)

        assertEquals(2, vm.uiState.value.markersInView)
        assertEquals(WalkthroughStep.MARKERS_FOUND, vm.uiState.value.step)
        assertTrue(vm.uiState.value.markersDetected)
    }

    /*
     * The count is applied only while searching: on the step PICK_IMAGE it is ignored.
     * Given the walkthrough on PICK_IMAGE, When onMarkersInView(3), Then markersInView
     * stays 0 and the step stays PICK_IMAGE.
     */
    @Test
    fun `onMarkersInView while picking an image leaves the count unchanged`() {
        vm.onProceedToPickImage()

        vm.onMarkersInView(3)

        assertEquals(0, vm.uiState.value.markersInView)
        assertEquals(WalkthroughStep.PICK_IMAGE, vm.uiState.value.step)
    }
}
