package dev.sk2andy.materialbrowser.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddressBarTabCounterButtonInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun counterExposesCountAndOpensTabOverview() {
        val clicks = mutableIntStateOf(0)
        composeRule.setContent {
            MaterialBrowserTheme {
                AddressBarTabCounterButton(
                    tabCount = 1,
                    onClick = { clicks.intValue++ },
                    onLongPress = {},
                )
            }
        }

        composeRule.onNodeWithTag(AddressBarTestTags.TabButton)
            .assertContentDescriptionEquals(
                context.resources.getQuantityString(
                    R.plurals.cd_open_tab_overview_count,
                    1,
                    1,
                ),
            )
            .performClick()

        composeRule.runOnIdle { assertEquals(1, clicks.intValue) }
    }

    @Test
    fun switchingBetweenPrivateAndRegularTabsUpdatesMaskAndSpokenStateAtTheSameCount() {
        val privateTab = mutableStateOf(false)
        composeRule.setContent {
            MaterialBrowserTheme {
                AddressBarTabCounterButton(tabCount = 2, isPrivate = privateTab.value, onClick = {}, onLongPress = {})
            }
        }
        val counter = composeRule.onNodeWithTag(AddressBarTestTags.TabButton)
        val mask = composeRule.onNodeWithTag(AddressBarTestTags.PrivateTabBadge, useUnmergedTree = true)
        val description = context.resources.getQuantityString(R.plurals.cd_open_tab_overview_count, 2, 2)
        mask.assertDoesNotExist()
        composeRule.runOnIdle { privateTab.value = true }
        mask.assertIsDisplayed()
        counter.assertContentDescriptionEquals(description).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(R.string.incognito)),
        )
        composeRule.runOnIdle { privateTab.value = false }
        counter.assertContentDescriptionEquals(description).assert(
            SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription),
        )
        mask.assertDoesNotExist()
    }

    @Test
    fun doubleFontScaleKeepsTwoDigitCountsInsideTheFrameAndAboveTheMask() {
        val count = mutableIntStateOf(11)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialBrowserTheme {
                    AddressBarTabCounterButton(
                        tabCount = count.intValue,
                        isPrivate = true,
                        onClick = {},
                        onLongPress = {},
                    )
                }
            }
        }

        for ((tabs, label) in listOf(11 to "11", 99 to "99", 1 to "1", 100 to "∞")) {
            composeRule.runOnIdle { count.intValue = tabs }
            val layouts = mutableListOf<TextLayoutResult>()
            val number = composeRule.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                .fetchSemanticsNode().boundsInRoot
            val mask = composeRule.onNodeWithTag(AddressBarTestTags.PrivateTabBadge, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val innerSize = with(composeRule.density) { 21.dp.toPx() }
            val layout = layouts.single()
            val density = layout.layoutInput.density
            val details = "$label at ${density.density}x, scale=${density.fontScale}, font=${layout.layoutInput.style.fontSize}, " +
                "layout=${layout.size}, paragraph=${layout.multiParagraph.width}×${layout.multiParagraph.height}, " +
                "text=$number, inner=$innerSize, badge=$mask"
            assertEquals(details, 1, layout.lineCount)
            assertFalse("Text overflow for $details", layout.hasVisualOverflow)
            assertTrue("Frame overflow for $details", number.width <= innerSize && number.height <= innerSize)
            assertTrue("Mask overlap for $details", number.bottom <= mask.top)
            composeRule.onNodeWithTag(AddressBarTestTags.TabButton).assertContentDescriptionEquals(
                context.resources.getQuantityString(R.plurals.cd_open_tab_overview_count, tabs, tabs),
            )
        }
    }

    @Test
    fun longPressOpensPinnedTabsWithoutOpeningFullSwitcher() {
        var overviewClicks = 0
        var pinsClicks = 0
        composeRule.setContent {
            MaterialBrowserTheme {
                AddressBarTabCounterButton(
                    tabCount = 2,
                    onClick = { overviewClicks++ },
                    onLongPress = { pinsClicks++ },
                )
            }
        }

        composeRule.onNodeWithTag(AddressBarTestTags.TabButton).performTouchInput { longClick() }
        composeRule.runOnIdle {
            assertEquals(1, pinsClicks)
            assertEquals(0, overviewClicks)
        }
        composeRule.onNodeWithTag(AddressBarTestTags.TabButton).performClick()
        composeRule.runOnIdle { assertEquals(1, overviewClicks) }
    }

    @Test
    fun overflowCounterUsesInfinity() {
        composeRule.setContent {
            MaterialBrowserTheme {
                AddressBarTabCounterButton(tabCount = 100, onClick = {}, onLongPress = {})
            }
        }

        composeRule.onNodeWithTag(AddressBarTestTags.TabButton)
            .assertContentDescriptionEquals(
                context.resources.getQuantityString(
                    R.plurals.cd_open_tab_overview_count,
                    100,
                    100,
                ),
            )
    }
}
