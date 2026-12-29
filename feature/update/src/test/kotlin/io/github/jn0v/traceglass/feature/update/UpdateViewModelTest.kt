package io.github.jn0v.traceglass.feature.update

import io.github.jn0v.traceglass.feature.update.FakeLatestReleaseSource.Companion.release
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val repository = FakeUpdateRepository()
    private val source = FakeLatestReleaseSource { release("v1.10.0", "TraceGlass.apk") }
    private var clock = TimeUnit.DAYS.toMillis(20_000)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(installed: AppVersion? = AppVersion(1, 9, 0)) =
        UpdateViewModel(UpdateChecker(installed, source, repository, now = { clock }))

    private val UpdateViewModel.offered: String? get() = uiState.value.offeredVersion

    @Test
    fun `nothing is offered, nor asked, before the app shows`() = runTest(testDispatcher) {
        val vm = viewModel()
        testScheduler.advanceUntilIdle()

        assertNull(vm.offered)
        assertEquals(0, source.askCount)
    }

    @Test
    fun `the app showing asks, and offers the newer version`() = runTest(testDispatcher) {
        val vm = viewModel()
        vm.onAppShown()
        testScheduler.advanceUntilIdle()

        assertEquals("1.10.0", vm.offered)
    }

    @Test
    fun `a debug build shows nothing and asks nothing`() = runTest(testDispatcher) {
        val vm = viewModel(AppVersion.ofBuild("1.9.0", isDebug = true))
        vm.onAppShown()
        testScheduler.advanceUntilIdle()

        assertNull(vm.offered)
        assertEquals(0, source.askCount)
    }

    @Test
    fun `coming back while GitHub is being asked does not ask twice`() = runTest(testDispatcher) {
        source.answersAfterMs = 5_000
        val vm = viewModel()
        vm.onAppShown()
        testScheduler.advanceTimeBy(1_000)
        vm.onAppShown()
        testScheduler.advanceUntilIdle()

        assertEquals(1, source.askCount)
        assertEquals("1.10.0", vm.offered)
    }

    @Test
    fun `coming back after a failed ask asks again`() = runTest(testDispatcher) {
        source.answer = { throw IOException("no network") }
        val vm = viewModel()
        vm.onAppShown()
        testScheduler.advanceUntilIdle()
        assertNull(vm.offered)

        source.answer = { release("v1.10.0", "TraceGlass.apk") }
        vm.onAppShown()
        testScheduler.advanceUntilIdle()
        assertEquals("1.10.0", vm.offered)
    }

    @Test
    fun `a failed ask keeps the offer that shows`() = runTest(testDispatcher) {
        val vm = viewModel()
        vm.onAppShown()
        testScheduler.advanceUntilIdle()

        clock += TimeUnit.DAYS.toMillis(2)
        source.answer = { throw IOException("no network") }
        vm.onAppShown()
        testScheduler.advanceUntilIdle()

        assertEquals("1.10.0", vm.offered)
    }

    @Test
    fun `Later hides the offer at once, and coming back does not bring it again`() = runTest(testDispatcher) {
        val vm = viewModel()
        vm.onAppShown()
        testScheduler.advanceUntilIdle()

        vm.onLater()
        assertNull(vm.offered, "the banner must go before anything is written")
        vm.onAppShown()
        testScheduler.advanceUntilIdle()
        vm.onAppShown()
        testScheduler.advanceUntilIdle()

        assertNull(vm.offered)
        assertEquals(clock, repository.current.snoozedAt)
    }

    @Test
    fun `Later tapped during a new ask still holds when its answer comes`() = runTest(testDispatcher) {
        val vm = viewModel()
        vm.onAppShown()
        testScheduler.advanceUntilIdle()

        clock += TimeUnit.DAYS.toMillis(1)
        source.answersAfterMs = 5_000
        vm.onAppShown()
        testScheduler.advanceTimeBy(1_000)
        vm.onLater()
        testScheduler.advanceUntilIdle()

        assertEquals(2, source.askCount)
        assertNull(vm.offered)
    }

    @Test
    fun `Later holds even when GitHub answers before it is written`() = runTest(testDispatcher) {
        source.answersAfterMs = 5_000
        val vm = viewModel()
        vm.onAppShown()
        testScheduler.advanceTimeBy(4_900)
        repository.snoozeTakesMs = 60_000
        vm.onLater()
        testScheduler.advanceTimeBy(65_000)

        assertNull(vm.offered)
        testScheduler.advanceUntilIdle()
        assertNull(vm.offered)
    }
}
