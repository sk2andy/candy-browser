package dev.sk2andy.materialbrowser.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.ExternalAppFeedback
import dev.sk2andy.materialbrowser.browser.ExternalAppFeedbackStage
import dev.sk2andy.materialbrowser.data.AppearanceSettings
import dev.sk2andy.materialbrowser.data.BrowserAppearanceMode
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExternalAppFeedbackSnackbarInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun openInCandyOffersConfirmationAndYesSavesChoice() {
        val hostState = SnackbarHostState()
        var offer by mutableStateOf<ExternalAppFeedback?>(
            ExternalAppFeedback(7L, ExternalAppFeedbackStage.Opened, "github.com", false),
        )
        val opened = mutableListOf<Long>()
        val confirmed = mutableListOf<Long>()
        val dismissed = mutableListOf<Long>()
        composeRule.setContent {
            MaterialBrowserTheme {
                ExternalAppFeedbackSnackbarEffect(
                    offer = offer,
                    hostState = hostState,
                    onOpenInCandy = { id ->
                        opened += id
                        offer = offer?.copy(stage = ExternalAppFeedbackStage.ConfirmAlwaysInCandy)
                    },
                    onAlwaysOpenInCandy = { id ->
                        confirmed += id
                        offer = null
                    },
                    onDismiss = { id -> dismissed += id },
                )
                SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
            }
        }

        composeRule.onNodeWithText(text(R.string.external_app_feedback_opened)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.external_app_feedback_open_in_candy)).performClick()
        composeRule.onNodeWithText(text(R.string.external_app_feedback_always)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.action_cancel)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.external_app_feedback_yes)).performClick()

        composeRule.runOnIdle {
            assertEquals(listOf(7L), opened)
            assertEquals(listOf(7L), confirmed)
            assertEquals(emptyList<Long>(), dismissed)
            assertNull(offer)
        }
        composeRule.onNodeWithText(text(R.string.external_app_feedback_always)).assertDoesNotExist()
    }

    @Test
    fun cancelDismissesConfirmationWithoutSavingChoice() {
        val hostState = SnackbarHostState()
        var offer by mutableStateOf<ExternalAppFeedback?>(
            ExternalAppFeedback(11L, ExternalAppFeedbackStage.ConfirmAlwaysInCandy, "github.com", false),
        )
        val confirmed = mutableListOf<Long>()
        val dismissed = mutableListOf<Long>()
        composeRule.setContent {
            MaterialBrowserTheme {
                ExternalAppFeedbackSnackbarEffect(
                    offer = offer,
                    hostState = hostState,
                    onOpenInCandy = {},
                    onAlwaysOpenInCandy = { id -> confirmed += id },
                    onDismiss = { id ->
                        dismissed += id
                        offer = null
                    },
                )
                SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
            }
        }

        composeRule.onNodeWithText(text(R.string.action_cancel)).performClick()

        composeRule.runOnIdle {
            assertEquals(emptyList<Long>(), confirmed)
            assertEquals(listOf(11L), dismissed)
        }
        composeRule.onNodeWithText(text(R.string.external_app_feedback_always)).assertDoesNotExist()
    }

    @Test
    fun privateConfirmationExplainsSessionScope() {
        val hostState = SnackbarHostState()
        val confirmed = mutableListOf<Long>()
        composeRule.setContent {
            MaterialBrowserTheme {
                ExternalAppFeedbackSnackbarEffect(
                    offer = ExternalAppFeedback(
                        13L,
                        ExternalAppFeedbackStage.ConfirmAlwaysInCandy,
                        "github.com",
                        true,
                    ),
                    hostState = hostState,
                    onOpenInCandy = {},
                    onAlwaysOpenInCandy = { id -> confirmed += id },
                    onDismiss = {},
                )
                SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
            }
        }

        composeRule.onNodeWithText(text(R.string.external_app_feedback_always_private))
            .assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.external_app_feedback_yes)).performClick()
        composeRule.runOnIdle { assertEquals(listOf(13L), confirmed) }
    }

    @Test
    fun backgroundAndCompositionRemovalPreserveOfferUntilCandyReturns() {
        val hostState = SnackbarHostState()
        lateinit var lifecycleOwner: FeedbackLifecycleOwner
        composeRule.runOnIdle {
            lifecycleOwner = FeedbackLifecycleOwner()
            lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        }
        var showEffect by mutableStateOf(true)
        val offer = ExternalAppFeedback(17L, ExternalAppFeedbackStage.Opened, "github.com", false)
        val dismissed = mutableListOf<Long>()
        composeRule.setContent {
            MaterialBrowserTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    if (showEffect) {
                        ExternalAppFeedbackSnackbarEffect(
                            offer = offer,
                            hostState = hostState,
                            onOpenInCandy = {},
                            onAlwaysOpenInCandy = {},
                            onDismiss = { id -> dismissed += id },
                        )
                    }
                    SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
                }
            }
        }
        val message = text(R.string.external_app_feedback_opened)
        composeRule.onNodeWithText(message).assertIsDisplayed()

        composeRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.CREATED }
        composeRule.waitUntil { hostState.currentSnackbarData == null }
        composeRule.runOnIdle { assertEquals(emptyList<Long>(), dismissed) }

        composeRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED }
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.runOnIdle { showEffect = false }
        composeRule.waitUntil { hostState.currentSnackbarData == null }
        composeRule.runOnIdle { assertEquals(emptyList<Long>(), dismissed) }

        composeRule.runOnIdle { showEffect = true }
        composeRule.onNodeWithText(message).assertIsDisplayed()
    }

    @Test
    fun openedOfferCanStillBeDismissedWithX() {
        val hostState = SnackbarHostState()
        var offer by mutableStateOf<ExternalAppFeedback?>(
            ExternalAppFeedback(20L, ExternalAppFeedbackStage.Opened, "github.com", false),
        )
        val dismissed = mutableListOf<Long>()
        composeRule.setContent {
            MaterialBrowserTheme {
                ExternalAppFeedbackSnackbarEffect(
                    offer = offer,
                    hostState = hostState,
                    onOpenInCandy = { error("Dismiss must not open the target") },
                    onAlwaysOpenInCandy = { error("Dismiss must not save a preference") },
                    onDismiss = { id ->
                        dismissed += id
                        if (offer?.id == id) offer = null
                    },
                )
                SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
            }
        }
        composeRule.onNodeWithContentDescription(text(androidx.compose.material3.R.string.m3c_snackbar_dismiss))
            .performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(20L), dismissed)
            assertNull(offer)
        }
        composeRule.onNodeWithText(text(R.string.external_app_feedback_opened)).assertDoesNotExist()
    }

    @Test
    fun openedOfferTimesOutAndReleasesQueuedFeedback() {
        val hostState = SnackbarHostState()
        var offer by mutableStateOf<ExternalAppFeedback?>(
            ExternalAppFeedback(21L, ExternalAppFeedbackStage.Opened, "github.com", false),
        )
        var queueFeedback by mutableStateOf(false)
        val dismissed = mutableListOf<Long>()
        val confirmed = mutableListOf<Long>()
        val opened = mutableListOf<Long>()
        composeRule.setContent {
            MaterialBrowserTheme {
                ExternalAppFeedbackSnackbarEffect(
                    offer = offer,
                    hostState = hostState,
                    onOpenInCandy = { opened += it },
                    onAlwaysOpenInCandy = { confirmed += it },
                    onDismiss = { id ->
                        dismissed += id
                        if (offer?.id == id) offer = null
                    },
                )
                LaunchedEffect(queueFeedback) {
                    if (queueFeedback) hostState.showSnackbar("Queued feedback", duration = SnackbarDuration.Indefinite)
                }
                SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
            }
        }
        val message = text(R.string.external_app_feedback_opened)
        composeRule.onNodeWithText(message).assertIsDisplayed()
        saveScreenshot("opened_visible")
        composeRule.runOnIdle { queueFeedback = true }
        composeRule.mainClock.advanceTimeBy(12_000L)
        composeRule.waitForIdle()
        saveScreenshot("opened_after_timeout")
        composeRule.runOnIdle {
            assertEquals(listOf(21L), dismissed)
            assertEquals(emptyList<Long>(), opened)
            assertEquals(emptyList<Long>(), confirmed)
            assertNull(offer)
        }
        composeRule.onNodeWithText(message).assertDoesNotExist()
        composeRule.onNodeWithText("Queued feedback").assertIsDisplayed()
    }

    @Test
    fun backgroundTimeDoesNotConsumeVisibleReturnWindow() {
        val hostState = SnackbarHostState()
        val lifecycleOwner = composeRule.runOnIdle {
            FeedbackLifecycleOwner().apply { registry.currentState = Lifecycle.State.CREATED }
        }
        var offer by mutableStateOf<ExternalAppFeedback?>(
            ExternalAppFeedback(23L, ExternalAppFeedbackStage.Opened, "github.com", false),
        )
        val dismissed = mutableListOf<Long>()
        composeRule.setContent {
            MaterialBrowserTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    ExternalAppFeedbackSnackbarEffect(
                        offer = offer,
                        hostState = hostState,
                        onOpenInCandy = { error("Timeout must not open the target") },
                        onAlwaysOpenInCandy = { error("Timeout must not save a preference") },
                        onDismiss = { id ->
                            dismissed += id
                            if (offer?.id == id) offer = null
                        },
                    )
                    SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
                }
            }
        }
        val message = text(R.string.external_app_feedback_opened)
        composeRule.mainClock.advanceTimeBy(12_000L)
        composeRule.runOnIdle {
            assertNull(hostState.currentSnackbarData)
            assertTrue(dismissed.isEmpty())
            lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        }
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(2_000L)
        composeRule.runOnIdle { lifecycleOwner.registry.currentState = Lifecycle.State.CREATED }
        composeRule.mainClock.advanceTimeBy(12_000L)
        composeRule.runOnIdle {
            assertNull(hostState.currentSnackbarData)
            assertTrue(dismissed.isEmpty())
            lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        }
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(4_000L)
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(8_000L)
        composeRule.runOnIdle { assertEquals(listOf(23L), dismissed) }
        composeRule.onNodeWithText(message).assertDoesNotExist()
    }

    @Test
    fun accessibilityExtendsOpenedOfferButConfirmationRemainsUntimed() {
        val hostState = SnackbarHostState()
        val timeouts = mutableListOf<Long>()
        val accessibilityManager = object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean,
            ): Long {
                assertTrue(containsControls)
                timeouts += originalTimeoutMillis
                return if (originalTimeoutMillis == Long.MAX_VALUE) originalTimeoutMillis else 30_000L
            }
        }
        var offer by mutableStateOf<ExternalAppFeedback?>(
            ExternalAppFeedback(25L, ExternalAppFeedbackStage.Opened, "github.com", true),
        )
        val dismissed = mutableListOf<Long>()
        val confirmed = mutableListOf<Long>()
        composeRule.setContent {
            MaterialBrowserTheme {
                CompositionLocalProvider(LocalAccessibilityManager provides accessibilityManager) {
                    ExternalAppFeedbackSnackbarEffect(
                        offer = offer,
                        hostState = hostState,
                        onOpenInCandy = {},
                        onAlwaysOpenInCandy = { confirmed += it },
                        onDismiss = { id ->
                            dismissed += id
                            if (offer?.id == id) offer = null
                        },
                    )
                    SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
                }
            }
        }
        val message = text(R.string.external_app_feedback_opened)
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(12_000L)
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(listOf(10_000L), timeouts) }
        composeRule.mainClock.advanceTimeBy(20_000L)
        composeRule.runOnIdle {
            assertEquals(listOf(25L), dismissed)
            assertTrue(confirmed.isEmpty())
            offer = ExternalAppFeedback(26L, ExternalAppFeedbackStage.ConfirmAlwaysInCandy, "github.com", true)
        }
        val confirmation = text(R.string.external_app_feedback_always_private)
        composeRule.onNodeWithText(confirmation).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(40_000L)
        composeRule.onNodeWithText(confirmation).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.action_cancel)).performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(10_000L, Long.MAX_VALUE), timeouts)
            assertEquals(listOf(25L, 26L), dismissed)
            assertTrue(confirmed.isEmpty())
        }
    }

    @Test
    fun replacingOfferCancelsOldTimeoutWithoutDismissingNewOffer() {
        val hostState = SnackbarHostState()
        var offer by mutableStateOf<ExternalAppFeedback?>(
            ExternalAppFeedback(27L, ExternalAppFeedbackStage.Opened, "github.com", false),
        )
        val dismissed = mutableListOf<Long>()
        composeRule.setContent {
            MaterialBrowserTheme {
                ExternalAppFeedbackSnackbarEffect(
                    offer = offer,
                    hostState = hostState,
                    onOpenInCandy = {},
                    onAlwaysOpenInCandy = {},
                    onDismiss = { id ->
                        dismissed += id
                        if (offer?.id == id) offer = null
                    },
                )
                SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
            }
        }
        val message = text(R.string.external_app_feedback_opened)
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(6_000L)
        composeRule.runOnIdle {
            offer = ExternalAppFeedback(28L, ExternalAppFeedbackStage.Opened, "example.com", false)
        }
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(6_000L)
        composeRule.runOnIdle {
            assertTrue(dismissed.isEmpty())
            assertEquals(28L, offer?.id)
        }
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(6_000L)
        composeRule.runOnIdle {
            assertEquals(listOf(28L), dismissed)
            assertNull(offer)
        }
    }

    private fun saveScreenshot(name: String) {
        val directory = File(
            requireNotNull(composeRule.activity.getExternalFilesDir(null)),
            "external-app-snackbar",
        )
        assertTrue(directory.exists() || directory.mkdirs())
        val screenshot = composeRule.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { stream ->
            assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
    }

    @Test
    fun confirmationActionsStayVisibleInLightDarkAndLargeText() {
        val hostState = SnackbarHostState()
        var appearanceMode by mutableStateOf(BrowserAppearanceMode.Light)
        var fontScale by mutableStateOf(1f)
        val offer = ExternalAppFeedback(
            19L,
            ExternalAppFeedbackStage.ConfirmAlwaysInCandy,
            "github.com",
            false,
        )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialBrowserTheme(settings = AppearanceSettings(appearanceMode = appearanceMode)) {
                    Box(Modifier.width(320.dp)) {
                        ExternalAppFeedbackSnackbarEffect(
                            offer = offer,
                            hostState = hostState,
                            onOpenInCandy = {},
                            onAlwaysOpenInCandy = {},
                            onDismiss = {},
                        )
                        SnackbarHost(hostState, snackbar = { BrowserFeedbackSnackbar(it) })
                    }
                }
            }
        }
        val directory = File(
            requireNotNull(composeRule.activity.getExternalFilesDir(null)),
            "external-app-snackbar",
        )
        assertTrue(directory.exists() || directory.mkdirs())
        for (mode in listOf(BrowserAppearanceMode.Light, BrowserAppearanceMode.Dark)) {
            for (scale in listOf(1f, 2f)) {
                composeRule.runOnIdle {
                    appearanceMode = mode
                    fontScale = scale
                }
                composeRule.onNodeWithText(text(R.string.external_app_feedback_always)).assertIsDisplayed()
                composeRule.onNodeWithText(text(R.string.external_app_feedback_yes)).assertIsDisplayed()
                composeRule.onNodeWithText(text(R.string.action_cancel)).assertIsDisplayed()
                composeRule.mainClock.advanceTimeByFrame()
                val screenshot = composeRule.onRoot().captureToImage().asAndroidBitmap()
                File(directory, "${mode.name.lowercase()}_${(scale * 100).toInt()}.png")
                    .outputStream().use { stream ->
                        assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream))
                    }
            }
        }
    }

    private fun text(resourceId: Int): String = composeRule.activity.getString(resourceId)

    private class FeedbackLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle = registry
    }
}
