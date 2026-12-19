package dev.sk2andy.materialbrowser.ui

import android.content.Context
import android.view.RoundedCorner
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.TabOverviewMode
import dev.sk2andy.materialbrowser.shared.ui.TabHeroLayer
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabOverviewSwipeOpenInstrumentedTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private var controller: BrowserController? = null

    @After
    fun tearDown() {
        composeRule.mainClock.autoAdvance = true
        composeRule.runOnIdle {
            controller?.destroy()
            controller = null
            clearSession()
        }
    }

    @Test
    fun scaledPreviewKeepsTheDisplayCornerInScreenPixels() {
        val position = RoundedCorner.POSITION_TOP_LEFT
        val insets = WindowInsets.Builder()
            .setRoundedCorner(position, RoundedCorner(position, 80, 80, 80))
            .build()
        composeRule.setContent {
            val side = with(LocalDensity.current) { 400f.toDp() }
            Box(Modifier.size(side).background(Color.Black)) {
                TabHeroLayer(
                    targetBounds = Rect(200f, 200f, 300f, 300f),
                    rootWidthPx = 400f,
                    rootHeightPx = 400f,
                    targetCornerRadius = 0.dp,
                    displayCorners = rememberTabDisplayCorners(insets),
                    targetFraction = { 0.5f },
                ) {
                    Box(Modifier.fillMaxSize().background(Color.White))
                }
            }
        }

        // Halfway, the preview spans 100..350 px. Its 80 px arc crosses the diagonal at 123 px.
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        assertEquals(Color.Black, pixels[118, 118])
        assertEquals(Color.White, pixels[130, 130])
        assertEquals(Color.White, pixels[331, 118])
    }

    @Test
    fun downwardDragPreviewsOpeningAndOnlySelectsAfterCommit() {
        lateinit var browser: BrowserController
        lateinit var tabId: String
        var heroVisible = false
        var selected: String? = null
        var closed = false
        composeRule.runOnIdle {
            clearSession()
            browser = BrowserController(composeRule.activity)
            controller = browser
            browser.updateTabOverviewMode(TabOverviewMode.Hero)
            tabId = browser.selectedTabId
        }
        composeRule.setContent {
            val bottomBarTop = remember { mutableFloatStateOf(2_000f) }
            MaterialBrowserTheme {
                TabOverview(
                    controller = browser,
                    visible = true,
                    bottomBarTopPx = bottomBarTop,
                    onClose = { closed = true },
                    onSelect = { selected = it },
                    onNewTab = {},
                    onOpenSettings = {},
                    destinationChromeVisible = true,
                    onEntryHeroStarted = {},
                    onEntryHeroCompleted = {},
                    onExitHeroVisibilityChanged = { heroVisible = it },
                    candyTrailTabId = null,
                    candyTrailSourceBounds = null,
                    candyTrailBackProgress = 0f,
                    candyTrailBackEdgeSign = 1,
                    candyTrailPredictiveBackCommitted = false,
                    onOpenCandyTrail = { _, _ -> },
                    onCloseCandyTrail = {},
                    onToggleFavoriteTab = {},
                    onAddSiteCapsule = {},
                    onSnoozeTab = {},
                )
            }
        }
        composeRule.waitForIdle()
        val card = composeRule.onNodeWithTag(SnoozeTestTags.overviewTab(tabId))
        card.performTouchInput {
            down(center)
            moveBy(Offset(0f, height * 0.1f))
        }
        composeRule.runOnIdle {
            assertTrue(heroVisible)
            assertFalse(closed)
            assertEquals(null, selected)
        }
        card.performTouchInput {
            moveBy(Offset(0f, -height * 0.3f))
            up()
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertFalse(heroVisible)
            assertFalse(closed)
        }

        card.performTouchInput {
            down(center)
            moveBy(Offset(0f, height.toFloat()))
            up()
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertTrue(closed)
            assertEquals(tabId, selected)
        }
    }

    private fun clearSession() {
        composeRule.activity
            .getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }
}
