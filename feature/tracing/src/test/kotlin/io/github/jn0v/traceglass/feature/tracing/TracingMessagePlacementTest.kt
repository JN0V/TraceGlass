package io.github.jn0v.traceglass.feature.tracing

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.lifecycle.LifecycleOwner
import io.github.jn0v.traceglass.core.camera.CameraManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Issue #105: the unreadable-picture message must not cover "Pick reference image", nor any
 * other button at the bottom of the tracing screen. A picture is shown, so the bottom-left
 * menu, the lock button and "Start" are there; the flashlight makes the menu its tallest.
 * Each size below runs every case; the turned phones' heights have the system bars taken off.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class TracingMessagePlacementTest {

    @get:Rule
    val rule = createComposeRule()

    /** The screen's layout direction: right to left puts the menu and the chips on the right. */
    protected open val layoutDirection: LayoutDirection = LayoutDirection.Ltr

    private var picks by mutableIntStateOf(0)
    private var showUnreadable by mutableStateOf(false)
    private var unreadablePicks by mutableIntStateOf(0)
    private var locked by mutableStateOf(false)
    private var sliderVisible by mutableStateOf(false)
    private var opacity by mutableFloatStateOf(0.5f)
    private var tint by mutableStateOf(ColorTint.NONE)

    // Held by the test, not made during composition, so it is not made anew on recomposition.
    private val renderMatrix = mutableStateOf<FloatArray?>(null)

    private val message = "This picture could not be read."
    private val pickLabel = "Pick reference image"

    private fun show(sessionActive: Boolean = false) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                MaterialTheme {
                    TracingContent(
                        cameraManager = NoCamera,
                        frameAnalyzer = null,
                        isTorchOn = false,
                        hasFlashlight = true,
                        onToggleTorch = {},
                        overlayImageUri = android.net.Uri.parse("file:///data/picture.jpg"),
                        overlayOpacity = opacity,
                        isOpacitySliderVisible = sliderVisible,
                        onToggleOpacitySlider = { sliderVisible = !sliderVisible },
                        onOpacityChanged = { opacity = it },
                        colorTint = tint,
                        isInvertedMode = false,
                        onColorTintChanged = { tint = it },
                        onToggleInvertedMode = {},
                        renderMatrixState = renderMatrix,
                        onOverlayGesture = { _, _, _, _ -> },
                        onSetViewDimensions = { _, _ -> },
                        isSessionActive = sessionActive,
                        keepScreenOn = false,
                        areControlsVisible = true,
                        onToggleSession = {},
                        onToggleControlsVisibility = {},
                        trackingState = TrackingState.INACTIVE,
                        showBreakReminder = false,
                        audioFeedbackEnabled = false,
                        onBreakReminderDismissed = {},
                        onNavigateToSettings = {},
                        // What the screen does with an unreadable pick: the view model counts it
                        // and asks for the message (TracingViewModel.onImageUnreadable).
                        onPickImage = {
                            picks++
                            showUnreadable = true
                            unreadablePicks++
                        },
                        isOverlayLocked = locked,
                        showImageUnreadableMessage = showUnreadable,
                        imageUnreadablePicks = unreadablePicks,
                        onImageUnreadableMessageShown = { showUnreadable = false }
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
    }

    /**
     * Lets the screen take the input in, then moves its clock on by [millis] only: the clock
     * is not moved on by itself, or the message would be gone before the next tap.
     */
    private fun settle(millis: Long) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(millis)
    }

    private fun openMenu() {
        rule.onNodeWithContentDescription("Open menu").performClick()
        settle(500)
    }

    /** An unreadable pick, from the menu; then the message shows, for about 4 seconds. */
    private fun pickUnreadable() {
        openMenu()
        rule.onNodeWithContentDescription(pickLabel).performClick()
        settle(500)
        rule.onNodeWithText(message).assertIsDisplayed()
        assertEquals(1, picks)
    }

    private fun messageBounds(): DpRect =
        rule.onNodeWithTag(SNACKBAR_HOST_TAG).getUnclippedBoundsInRoot()

    private fun overlaps(a: DpRect, b: DpRect): Boolean =
        a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    /** Every button on the screen, by its label: none may sit under the message. */
    private fun assertNoButtonUnderTheMessage() {
        val bar = messageBounds()
        val buttons = rule.onAllNodes(hasClickAction(), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue("no button found", buttons.size >= 5)
        buttons.forEach { node ->
            val r = node.boundsInRoot
            val density = node.layoutInfo.density.density
            val button = DpRect(
                androidx.compose.ui.unit.Dp(r.left / density),
                androidx.compose.ui.unit.Dp(r.top / density),
                androidx.compose.ui.unit.Dp(r.right / density),
                androidx.compose.ui.unit.Dp(r.bottom / density)
            )
            assertTrue(
                "the message $bar covers the button ${node.config} at $button",
                !overlaps(bar, button)
            )
        }
    }

    private fun assertClear(what: String, node: SemanticsNodeInteraction) {
        val bar = messageBounds()
        val bounds = node.getUnclippedBoundsInRoot()
        assertTrue("the message $bar covers $what at $bounds", !overlaps(bar, bounds))
    }

    /**
     * Each control the issue names, found by its label, so the check cannot pass with one
     * of them missing: the menu's buttons, the lock button, "Start", the opacity button and
     * the visual mode chips.
     */
    private fun assertNamedControlsClear() {
        assertClear(pickLabel, rule.onNodeWithContentDescription(pickLabel))
        assertClear("Settings", rule.onNodeWithContentDescription("Settings"))
        assertClear("the flashlight", rule.onNodeWithContentDescription("Turn on flashlight"))
        assertClear("the menu button", rule.onNodeWithContentDescription("Close menu"))
        assertClear("the lock button", rule.onNodeWithContentDescription("Lock overlay position"))
        assertClear("Start", rule.onNodeWithText("Start"))
        assertClear("the opacity button", rule.onNodeWithText("${(opacity * 100).toInt()}%"))
        listOf("None", "Red", "Green", "Blue", "Gray", "Inverted").forEach { chip ->
            assertClear("the chip $chip", rule.onNodeWithText(chip))
        }
    }

    @Test
    fun theMessageClearsEachNamedButton() {
        show()
        pickUnreadable()
        openMenu()

        rule.onNodeWithText(message).assertIsDisplayed()
        assertNamedControlsClear()
    }

    @Test
    fun theMessageClearsTheOpacitySliderWhenOpen() {
        sliderVisible = true
        show()
        pickUnreadable()
        openMenu()

        val slider = rule.onNodeWithContentDescription("Overlay opacity", substring = true)
        slider.assertIsDisplayed()
        // The slider is turned upright by a layer: its bounds with that turn applied, where
        // getUnclippedBoundsInRoot adds its unturned size to its turned corner.
        val node = slider.fetchSemanticsNode()
        val density = node.layoutInfo.density.density
        val turned = node.boundsInRoot
        val sliderBounds = DpRect(
            androidx.compose.ui.unit.Dp(turned.left / density),
            androidx.compose.ui.unit.Dp(turned.top / density),
            androidx.compose.ui.unit.Dp(turned.right / density),
            androidx.compose.ui.unit.Dp(turned.bottom / density)
        )
        assertTrue("the slider is upright: $sliderBounds",
            sliderBounds.bottom - sliderBounds.top > sliderBounds.right - sliderBounds.left)
        val bar = messageBounds()
        assertTrue("the message $bar covers the opacity slider at $sliderBounds",
            !overlaps(bar, sliderBounds))
        assertNoButtonUnderTheMessage()
    }

    @Test
    fun aTapOnTheUpperHalfOfPickReferenceImageOpensThePicker() {
        show()
        pickUnreadable()

        openMenu()
        rule.onNodeWithText(message).assertIsDisplayed()
        rule.onNodeWithContentDescription(pickLabel).performTouchInput {
            click(Offset(centerX, height * 0.25f))
        }
        settle(100)

        assertEquals("the picker opens again, once", 2, picks)
    }

    @Test
    fun aTapAtTheTopEdgeOfPickReferenceImageOpensThePicker() {
        show()
        pickUnreadable()

        openMenu()
        rule.onNodeWithContentDescription(pickLabel).performTouchInput {
            click(Offset(centerX, 1f))
        }
        settle(100)

        assertEquals(2, picks)
    }

    /** On a wide window, the bar sits beside the chips, not in the space above them. */
    protected fun assertTheSpaceAboveTheChipsIsFree() {
        show()
        pickUnreadable()

        val bar = messageBounds()
        val chips = rule.onNodeWithText("Red").getUnclippedBoundsInRoot()
        assertTrue("the message $bar is above the chips at $chips", bar.bottom > chips.top)
    }

    @Test
    fun aTapLowOnAColourChipChangesTheTint() {
        show()
        pickUnreadable()

        rule.onNodeWithText(message).assertIsDisplayed()
        rule.onNodeWithText("Red").performTouchInput {
            click(Offset(centerX, height * 0.9f))
        }
        settle(100)

        assertEquals(ColorTint.RED, tint)
    }

    @Test
    fun theWholeMessageIsVisibleAndCoversNoButtonWithTheMenuOpen() {
        show()
        pickUnreadable()
        openMenu()

        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val text = rule.onNodeWithText(message).getUnclippedBoundsInRoot()
        assertTrue("the message $text is on the screen $root",
            text.left >= root.left && text.top >= root.top &&
                text.right <= root.right && text.bottom <= root.bottom)
        assertTrue("the text is inside its bar", messageBounds().let {
            text.left >= it.left && text.top >= it.top && text.right <= it.right && text.bottom <= it.bottom
        })
        assertNoTextCut(rule.onNode(textInTheBar(message), useUnmergedTree = true))
        assertNoButtonUnderTheMessage()
    }

    @Test
    fun theMessageCoversNoButtonWithTheOverlayLocked() {
        locked = true
        show()
        pickUnreadable()
        openMenu()

        rule.onNodeWithContentDescription("Unlock overlay", substring = true).assertIsDisplayed()
        assertNoButtonUnderTheMessage()
    }

    @Test
    fun theMessageCoversNoButtonDuringASession() {
        show(sessionActive = true)
        pickUnreadable()
        openMenu()

        rule.onNodeWithText("Stop").assertIsDisplayed()
        assertNoButtonUnderTheMessage()
    }

    internal object NoCamera : CameraManager {
        override val isCameraReady: StateFlow<Boolean> = MutableStateFlow(false)
        override val cameraError: StateFlow<String?> = MutableStateFlow(null)
        override fun bindPreview(
            lifecycleOwner: LifecycleOwner,
            surfaceProvider: Preview.SurfaceProvider,
            imageAnalyzer: ImageAnalysis.Analyzer?
        ) = Unit
        override fun unbind() = Unit
        override fun reapplyZoom() = Unit
        override fun close() = Unit
    }
}

/** The text [text] in the message bar itself, not in a copy measured for its size. */
internal fun textInTheBar(text: String) =
    hasText(text, substring = true) and hasAnyAncestor(hasTestTag(SNACKBAR_HOST_TAG))

/** The text of [node] is laid out whole: no line is cut off by the room it is given. */
internal fun assertNoTextCut(node: SemanticsNodeInteraction) {
    val results = mutableListOf<TextLayoutResult>()
    node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
    val layout = results.single()
    assertFalse(
        "the text is cut: ${layout.size.height} px shown of ${layout.multiParagraph.height} px",
        layout.didOverflowHeight
    )
}

/** The size the issue was seen on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h480dp-port")
class TracingMessagePlacementSmallPhoneTest : TracingMessagePlacementTest()

/** Robolectric's default size. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TracingMessagePlacementDefaultSizeTest : TracingMessagePlacementTest()

/** A common phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port")
class TracingMessagePlacementCommonPhoneTest : TracingMessagePlacementTest()

/** A common phone, turned. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land")
class TracingMessagePlacementCommonPhoneTurnedTest : TracingMessagePlacementTest()

/** A phone turned on its side, 780 x 360, less the status bar and the navigation bar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w780dp-h312dp-land")
class TracingMessagePlacementTurned780Test : TracingMessagePlacementTest() {
    @Test
    fun theSpaceAboveTheChipsStaysFree() = assertTheSpaceAboveTheChipsIsFree()
}

/** A phone turned on its side, 640 x 360, less the status bar and the navigation bar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w640dp-h312dp-land")
class TracingMessagePlacementTurned640Test : TracingMessagePlacementTest()

/** A small phone turned on its side, 480 x 320, less the status bar and the navigation bar. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w480dp-h272dp-land")
class TracingMessagePlacementTurnedSmallTest : TracingMessagePlacementTest()

/** A phone turned on its side, 780 x 360, the whole window. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w780dp-h360dp-land")
class TracingMessagePlacementTurned780FullTest : TracingMessagePlacementTest() {
    @Test
    fun theSpaceAboveTheChipsStaysFree() = assertTheSpaceAboveTheChipsIsFree()
}

/** A small phone turned on its side, 480 x 320, the whole window. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w480dp-h320dp-land")
class TracingMessagePlacementTurnedSmallFullTest : TracingMessagePlacementTest()

/** The size the issue was seen on, laid out right to left: the menu sits on the right. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h480dp-port")
class TracingMessagePlacementSmallPhoneRtlTest : TracingMessagePlacementTest() {
    override val layoutDirection = LayoutDirection.Rtl
}

/** A phone turned on its side, 780 x 360, laid out right to left: the chips sit on the right. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w780dp-h360dp-land")
class TracingMessagePlacementTurned780RtlTest : TracingMessagePlacementTest() {
    override val layoutDirection = LayoutDirection.Rtl

    @Test
    fun theSpaceAboveTheChipsStaysFree() = assertTheSpaceAboveTheChipsIsFree()
}

/** A small phone turned on its side, 480 x 320, laid out right to left. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w480dp-h272dp-land")
class TracingMessagePlacementTurnedSmallRtlTest : TracingMessagePlacementTest() {
    override val layoutDirection = LayoutDirection.Rtl
}
