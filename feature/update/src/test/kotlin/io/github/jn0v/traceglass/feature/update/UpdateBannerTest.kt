package io.github.jn0v.traceglass.feature.update

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpdateBannerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var downloads by mutableIntStateOf(0)
    private var laters by mutableIntStateOf(0)

    private fun show(fontScale: Float = 1f) {
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale)
            ) {
                MaterialTheme {
                    UpdateBanner(
                        version = "1.10.0",
                        onDownload = { downloads++ },
                        onLater = { laters++ },
                        modifier = Modifier.width(320.dp)
                    )
                }
            }
        }
    }

    @Test
    fun saysTheVersion() {
        show()

        composeTestRule.onNodeWithText("TraceGlass 1.10.0 is available").assertIsDisplayed()
    }

    @Test
    fun eachButtonDoesItsOwnThing() {
        show()

        composeTestRule.onNodeWithText("Download").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1 to 0, downloads to laters)

        composeTestRule.onNodeWithText("Later").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1 to 1, downloads to laters)
    }

    @Test
    fun bothButtonsStayInReachWithTheLargestFont() {
        show(fontScale = 2f)

        listOf("Download", "Later").forEach { label ->
            composeTestRule.onNodeWithText(label)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(40.dp)
                .performClick()
        }
        composeTestRule.waitForIdle()
        assertEquals(1 to 1, downloads to laters)
    }
}
