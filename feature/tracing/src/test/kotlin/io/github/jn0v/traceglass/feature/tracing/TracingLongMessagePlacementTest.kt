package io.github.jn0v.traceglass.feature.tracing

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Issue #105, with the font at twice its size and a long message: where the bar cannot clear
 * everything, the whole text still shows, as before the change, and "Pick reference image"
 * stays free.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class TracingLongMessagePlacementTest {

    @get:Rule
    val rule = createComposeRule()

    /** The screen's layout direction: right to left puts the menu and the chips on the right. */
    protected open val layoutDirection: LayoutDirection = LayoutDirection.Ltr

    private var picks by mutableIntStateOf(0)
    private val renderMatrix = mutableStateOf<FloatArray?>(null)

    // About as long as the camera error the issue's review was tried with.
    private val error = "The camera device was disconnected or is in use by another " +
        "application; close it, then try again."
    private val pickLabel = "Pick reference image"

    private fun show() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                MaterialTheme {
                    TracingContent(
                        cameraManager = TracingMessagePlacementTest.NoCamera,
                        frameAnalyzer = null,
                        isTorchOn = false,
                        hasFlashlight = true,
                        onToggleTorch = {},
                        overlayImageUri = android.net.Uri.parse("file:///data/picture.jpg"),
                        overlayOpacity = 0.5f,
                        isOpacitySliderVisible = false,
                        onToggleOpacitySlider = {},
                        onOpacityChanged = {},
                        colorTint = ColorTint.NONE,
                        isInvertedMode = false,
                        onColorTintChanged = {},
                        onToggleInvertedMode = {},
                        renderMatrixState = renderMatrix,
                        onOverlayGesture = { _, _, _, _ -> },
                        onSetViewDimensions = { _, _ -> },
                        isSessionActive = false,
                        keepScreenOn = false,
                        areControlsVisible = true,
                        onToggleSession = {},
                        onToggleControlsVisibility = {},
                        trackingState = TrackingState.INACTIVE,
                        showBreakReminder = false,
                        audioFeedbackEnabled = false,
                        onBreakReminderDismissed = {},
                        onNavigateToSettings = {},
                        onPickImage = { picks++ },
                        cameraError = error
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithContentDescription("Open menu").performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText(error, substring = true).assertIsDisplayed()
    }

    private fun DpRect.contains(o: DpRect) =
        o.left >= left && o.top >= top && o.right <= right && o.bottom <= bottom

    @Test
    fun theWholeLongMessageShows() {
        show()

        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val bar = rule.onNodeWithTag(SNACKBAR_HOST_TAG).getUnclippedBoundsInRoot()
        val text = rule.onNode(textInTheBar(error), useUnmergedTree = true)
        assertTrue("the bar $bar is on the screen $root", root.contains(bar))
        assertTrue("the text is inside its bar", bar.contains(text.getUnclippedBoundsInRoot()))
        assertNoTextCut(text)
    }

    @Test
    fun pickReferenceImageStaysFree() {
        show()

        val bar = rule.onNodeWithTag(SNACKBAR_HOST_TAG).getUnclippedBoundsInRoot()
        val pick = rule.onNodeWithContentDescription(pickLabel).getUnclippedBoundsInRoot()
        assertTrue(
            "the message $bar covers $pickLabel at $pick",
            bar.right <= pick.left || pick.right <= bar.left ||
                bar.bottom <= pick.top || pick.bottom <= bar.top
        )
        rule.onNodeWithContentDescription(pickLabel).performTouchInput {
            click(Offset(centerX, height * 0.25f))
        }
        rule.waitForIdle()
        assertEquals(1, picks)
    }
}

/** The size the issue was seen on, the font at twice its size. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h480dp-port", fontScale = 2.0f)
class TracingLongMessageSmallPhoneTest : TracingLongMessagePlacementTest()

/** A small phone turned on its side, the font at twice its size. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w480dp-h320dp-land", fontScale = 2.0f)
class TracingLongMessageSmallPhoneTurnedTest : TracingLongMessagePlacementTest()

/** The size the issue was seen on, the font at twice its size, laid out right to left. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h480dp-port", fontScale = 2.0f)
class TracingLongMessageSmallPhoneRtlTest : TracingLongMessagePlacementTest() {
    override val layoutDirection = LayoutDirection.Rtl
}

/** A small phone turned on its side, the font at twice its size, laid out right to left. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w480dp-h320dp-land", fontScale = 2.0f)
class TracingLongMessageSmallPhoneTurnedRtlTest : TracingLongMessagePlacementTest() {
    override val layoutDirection = LayoutDirection.Rtl
}
