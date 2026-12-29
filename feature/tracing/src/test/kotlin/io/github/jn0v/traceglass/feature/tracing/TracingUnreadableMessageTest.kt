package io.github.jn0v.traceglass.feature.tracing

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
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Issue #98, "two bad picks in a row": each unreadable pick shows the message once, and it
 * never shows without a pick. The screen's effect is keyed on
 * [TracingUiState.imageUnreadablePicks] (checked on the source below) and runs
 * [showImageUnreadableMessageOnce]; [ScreenEffect] plays Compose's rule for it: an effect
 * starts again only when its key, as last composed, changed, and a stopped screen is not
 * composed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TracingUnreadableMessageTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun newViewModel() = TracingViewModel(
        flashlightController = mockk<FlashlightController> {
            every { hasFlashlight } returns false
            every { isTorchOn } returns MutableStateFlow(false)
        },
        sessionRepository = FakeSessionRepository(),
        settingsRepository = FakeSettingsRepository(),
        ioDispatcher = testDispatcher,
        mainDispatcher = testDispatcher
    )

    /** The screen's LaunchedEffect for the message, keyed as TracingContent keys it. */
    private class ScreenEffect(private val viewModel: TracingViewModel) {
        val messages = mutableListOf<String>()
        private var lastKey: Any? = null
        private var composed = false

        /** A composition of the screen; [fresh] when it is built again (the phone turned). */
        suspend fun compose(fresh: Boolean = false) {
            val state = viewModel.uiState.value
            val key = state.imageUnreadablePicks
            if (fresh || !composed || key != lastKey) {
                showImageUnreadableMessageOnce(state.showImageUnreadableMessage, viewModel::onImageUnreadableMessageShown) {
                    messages.add("This picture could not be read")
                }
            }
            lastKey = key
            composed = true
        }
    }

    @Test
    fun `a second bad pick made while the app was stopped shows the message again`() = runTest(testDispatcher) {
        val viewModel = newViewModel()
        viewModel.restoreSession()
        val screen = ScreenEffect(viewModel)
        screen.compose()

        viewModel.onImageUnreadable()
        screen.compose()
        assertEquals(1, screen.messages.size, "the first bad pick shows the message")

        // In the picker, the app stopped: the field goes true, false, true with no composition.
        viewModel.onImageUnreadableMessageShown()
        viewModel.onImageUnreadable()
        screen.compose()
        assertEquals(2, screen.messages.size, "the second bad pick shows the message again")

        viewModel.onImageUnreadable()
        screen.compose()
        assertEquals(3, screen.messages.size, "a third bad pick shows it too")

        screen.compose(fresh = true)
        screen.compose()
        assertEquals(3, screen.messages.size, "turning the phone shows no message without a pick")
    }

    @Test
    fun `a bad pick before the first message ended shows it again`() = runTest(testDispatcher) {
        val viewModel = newViewModel()
        viewModel.restoreSession()
        val screen = ScreenEffect(viewModel)
        screen.compose()

        viewModel.onImageUnreadable()
        screen.compose()
        viewModel.onImageUnreadable()
        screen.compose()

        assertEquals(2, screen.messages.size)
    }

    @Test
    fun `each bad pick counts one more`() {
        val viewModel = newViewModel()
        viewModel.onImageUnreadable()
        viewModel.onImageUnreadableMessageShown()
        viewModel.onImageUnreadable()

        assertEquals(2, viewModel.uiState.value.imageUnreadablePicks)
        assertEquals(true, viewModel.uiState.value.showImageUnreadableMessage)
    }

    @Test
    fun `the message is shown once and cleared before it shows`() = runTest(testDispatcher) {
        val calls = mutableListOf<String>()
        showImageUnreadableMessageOnce(true, { calls.add("shown") }) { calls.add("snackbar") }
        showImageUnreadableMessageOnce(false, { calls.add("shown") }) { calls.add("snackbar") }

        assertEquals(listOf("shown", "snackbar"), calls)
    }

    /*
     * The screen's own wiring, read on its source: no JVM test runs a composable here.
     * Goes red when the picker's callback is put back to main's code, or when the message
     * is never shown (no effect, a wrong key, the field not given to the content).
     */
    private val sourceDir = File("src/main/kotlin/io/github/jn0v/traceglass/feature/tracing")
    private fun source(name: String) = File(sourceDir, name).readText()
    private fun squeezed(text: String) = text.replace(Regex("\\s+"), "")

    @Test
    fun `the picker's callback hands its result to onPickerResult and nothing else`() {
        val screen = squeezed(source("TracingScreen.kt"))
        val launcher = Regex("""contract=ActivityResultContracts\.GetContent\(\)\)\{(.*?)\}""").find(screen)
        assertEquals(
            "uri->onPickerResult(context,viewModel,uri)",
            launcher?.groupValues?.get(1),
            "TracingScreen's picker callback must call onPickerResult alone"
        )
        assertEquals(
            false,
            screen.contains("onImageSelected(internalUri?:it)"),
            "the picker's own address must never reach the view model"
        )
    }

    @Test
    fun `the screen shows the message on each unreadable pick`() {
        val screen = squeezed(source("TracingScreen.kt"))
        listOf(
            "showImageUnreadableMessage=uiState.showImageUnreadableMessage,",
            "imageUnreadablePicks=uiState.imageUnreadablePicks,",
            "onImageUnreadableMessageShown=viewModel::onImageUnreadableMessageShown,"
        ).forEach { assertEquals(true, screen.contains(it), "TracingScreen must pass $it") }

        val content = squeezed(source("TracingContent.kt"))
        val effect = Regex("""LaunchedEffect\(imageUnreadablePicks\)\{(.*?)\}\}""").find(content)
        assertEquals(
            "showImageUnreadableMessageOnce(showImageUnreadableMessage,onImageUnreadableMessageShown){snackbarHostState.showSnackbar(imageUnreadableText)",
            effect?.groupValues?.get(1),
            "TracingContent must show the message in an effect keyed on the count of unreadable picks"
        )
        assertEquals(true, content.contains("valimageUnreadableText=stringResource(R.string.image_unreadable_message)"))
    }
}
