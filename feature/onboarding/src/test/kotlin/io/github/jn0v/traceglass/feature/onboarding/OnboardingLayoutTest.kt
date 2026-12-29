package io.github.jn0v.traceglass.feature.onboarding

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import io.github.jn0v.traceglass.core.cv.DetectionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The walkthrough on small screens: every choice and every sentence of its three
 * pages can be reached, whole, by scrolling, and the buttons under the pages stay
 * on screen. One subclass a screen: 320 x 568 dp, landscape, font size 1.3.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class OnboardingLayoutTest {

    @get:Rule
    val rule = createComposeRule()

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private fun text(id: Int): SemanticsNodeInteraction =
        rule.onNodeWithText(string(id), useUnmergedTree = true)

    private fun byId(id: Int) = SemanticsMatcher("semantics node $id") { it.id == id }

    /** The node's bounds in the root, in px, not clipped by its parents. */
    private fun unclipped(node: SemanticsNodeInteraction): androidx.compose.ui.geometry.Rect {
        val dp = node.getUnclippedBoundsInRoot()
        return with(rule.density) {
            androidx.compose.ui.geometry.Rect(dp.left.toPx(), dp.top.toPx(), dp.right.toPx(), dp.bottom.toPx())
        }
    }

    /**
     * The text can be read whole: its lines are not cut, and it is on screen
     * unclipped, or scrolling its page brings its first and its last line into
     * the part of the page on screen.
     */
    private fun assertReachable(node: SemanticsNodeInteraction, what: String) {
        val container: SemanticsNode? = generateSequence(node.fetchSemanticsNode().parent) { it.parent }
            .firstOrNull { SemanticsProperties.VerticalScrollAxisRange in it.config }
        if (container != null) node.performScrollTo()
        val semantics = node.fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        semantics.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val layout = layouts.singleOrNull()
        assertNotNull("$what: text laid out", layout)
        // Every line laid out is shown whole: none dropped past a line limit, none
        // ellipsized, none wider than the text's box, all within its height.
        // (didOverflowWidth flags centred text narrower than its constraint.)
        val lines = 0 until layout!!.lineCount
        assertFalse("$what: lines dropped", layout.multiParagraph.didExceedMaxLines)
        assertTrue("$what: a line ellipsized", lines.none { layout.isLineEllipsized(it) })
        assertTrue("$what: a line wider than its box",
            lines.all { layout.getLineRight(it) - layout.getLineLeft(it) <= layout.size.width + 1f })
        assertTrue("$what: lines taller than their box", layout.multiParagraph.height <= layout.size.height + 1f)

        val window = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        if (container == null) {
            // A page that does not scroll: the text must be shown whole as it is.
            val whole = unclipped(node)
            val shown = semantics.boundsInRoot.intersect(window)
            assertTrue(
                "$what: cut by the screen or its page ($whole shown as $shown)",
                shown.width >= whole.width - 1f && shown.height >= whole.height - 1f
            )
            return
        }
        val viewport = container.boundsInRoot.intersect(window)
        assertTrue("$what: page on screen", viewport.height > 0f && viewport.width > 0f)
        val page = rule.onNode(byId(container.id), useUnmergedTree = true)

        val left = unclipped(node)
        assertTrue("$what: within the width (${left.left}..${left.right} in ${viewport.left}..${viewport.right})",
            left.left >= viewport.left - 1f && left.right <= viewport.right + 1f)

        // Its first line to the top of the page on screen...
        page.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, unclipped(node).top - viewport.top) }
        rule.waitForIdle()
        assertTrue("$what: first line reachable", unclipped(node).top >= viewport.top - 1f)
        // ...and its last line to the bottom.
        page.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, unclipped(node).bottom - viewport.bottom) }
        rule.waitForIdle()
        assertTrue(
            "$what: last line reachable (${unclipped(node).bottom} > ${viewport.bottom})",
            unclipped(node).bottom <= viewport.bottom + 1f
        )
    }

    /** A button under the pages: wholly on screen. */
    private fun assertOnScreen(node: SemanticsNodeInteraction, what: String) {
        val window = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val bounds = unclipped(node)
        assertTrue("$what on screen ($bounds in $window)",
            bounds.top >= window.top - 1f && bounds.bottom <= window.bottom + 1f &&
                bounds.left >= window.left - 1f && bounds.right <= window.right + 1f)
    }

    @Test
    fun `every choice and every sentence of the walkthrough can be reached`() {
        val viewModel = OnboardingViewModel(FakeOnboardingRepository())
        rule.setContent {
            MaterialTheme {
                OnboardingScreen(viewModel = viewModel, onComplete = {}, onSkip = {})
            }
        }
        rule.waitForIdle()

        // Page 1
        assertReachable(text(R.string.onboarding_welcome_title), "welcome title")
        assertReachable(text(R.string.onboarding_welcome_body), "welcome text")
        assertOnScreen(text(R.string.onboarding_skip), "skip")
        assertOnScreen(text(R.string.onboarding_next), "next")
        text(R.string.onboarding_next).performClick()
        rule.waitForIdle()

        // Page 2: the setup and the corner marks
        assertReachable(text(R.string.onboarding_tier_title), "setup title")
        assertReachable(text(R.string.onboarding_tier_subtitle), "setup text")
        for (tier in listOf(
            R.string.onboarding_tier_full_diy,
            R.string.onboarding_tier_semi_equipped,
            R.string.onboarding_tier_full_kit
        )) {
            assertReachable(text(tier), string(tier))
        }
        assertReachable(text(R.string.onboarding_mode_title), "mode question")
        assertReachable(text(R.string.onboarding_mode_aruco), "ArUco chip")
        assertReachable(text(R.string.onboarding_mode_custom_shapes), "custom shapes chip")
        text(R.string.onboarding_mode_custom_shapes).performClick()
        rule.waitForIdle()
        assertEquals(DetectionMode.CUSTOM_SHAPES, viewModel.uiState.value.detectionMode)
        assertOnScreen(text(R.string.onboarding_next), "next")
        text(R.string.onboarding_next).performClick()
        rule.waitForIdle()

        // Page 3: the custom shapes' instructions and their known limits
        assertReachable(text(R.string.onboarding_markers_title), "markers title")
        assertReachable(text(R.string.onboarding_markers_custom_shapes), "custom shapes text")
        assertReachable(text(R.string.onboarding_view_guide), "guide button")
        assertOnScreen(text(R.string.onboarding_get_started), "get started")
    }
}

@Config(sdk = [35], qualifiers = "w320dp-h568dp-port")
class OnboardingLayoutSmallScreenTest : OnboardingLayoutTest()

@Config(sdk = [35], qualifiers = "w568dp-h320dp-land")
class OnboardingLayoutLandscapeTest : OnboardingLayoutTest()

@Config(sdk = [35], qualifiers = "w360dp-h640dp-port", fontScale = 1.3f)
class OnboardingLayoutLargeFontTest : OnboardingLayoutTest()
