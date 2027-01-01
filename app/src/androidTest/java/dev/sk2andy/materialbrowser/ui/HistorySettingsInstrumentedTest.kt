package dev.sk2andy.materialbrowser.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.blocking.BlockerSettings
import dev.sk2andy.materialbrowser.data.HistoryRecordingMode
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistorySettingsInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun automaticRetentionDefaultsToNeverAndRequiresConfirmationForShortening() {
        var selected = 0
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            var days by remember { mutableStateOf(0) }
            MaterialBrowserTheme {
                ProtectionAndDataSettingsPage(
                    blockerSettings = BlockerSettings(),
                    blockedCount = 0,
                    historyRetentionDays = days,
                    trustsUserCertificates = false,
                    onBlockerSettingsChanged = {},
                    onHistoryRetentionDaysChanged = { next -> days = next; selected = next },
                    onPrivacyXRay = {},
                    onPermissionRadar = {},
                    onFilterStudio = {},
                    onClearData = {},
                    onBack = {},
                    section = ProtectionSettingsSection.HistoryAndData,
                )
            }
        }
        composeRule.onNodeWithTag("history_retention").performScrollTo()
        composeRule.onNodeWithText(context.getString(dev.sk2andy.materialbrowser.R.string.tab_lifetime_never)).assertIsDisplayed()
        composeRule.onNodeWithTag("history_retention").performClick()
        capture("history-retention-options.png")
        val week = context.resources.getQuantityString(dev.sk2andy.materialbrowser.R.plurals.tab_lifetime_days, 7, 7)
        composeRule.onNodeWithText(week).performClick()
        composeRule.runOnIdle { org.junit.Assert.assertEquals(0, selected) }
        capture("history-retention-confirmation.png")
        composeRule.onNodeWithText(context.getString(dev.sk2andy.materialbrowser.R.string.action_cancel)).performClick()
        composeRule.onNodeWithTag("history_retention").performClick()
        composeRule.onNodeWithText(week).performClick()
        composeRule.onNodeWithText(context.getString(dev.sk2andy.materialbrowser.R.string.action_delete)).performClick()
        composeRule.runOnIdle { org.junit.Assert.assertEquals(7, selected) }
        composeRule.onNodeWithText(week).assertIsDisplayed()
    }

    private fun capture(name: String) {
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("historyEvidence") != "true") return
        composeRule.waitForIdle()
        // The native dialog window has a separate platform transition.
        android.os.SystemClock.sleep(400)
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        java.io.File(instrumentation.targetContext.cacheDir, name).outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    @Test
    fun disablingHistoryAlsoDisablesClearOnExitInProtectionSettings() {
        composeRule.setContent {
            var mode by remember { mutableStateOf(HistoryRecordingMode.ClearOnExit) }
            MaterialBrowserTheme {
                ProtectionAndDataSettingsPage(
                    blockerSettings = BlockerSettings(),
                    blockedCount = 0,
                    historyRecordingMode = mode,
                    trustsUserCertificates = false,
                    onBlockerSettingsChanged = {},
                    onHistoryRecordingModeChanged = { mode = it },
                    onPrivacyXRay = {},
                    onPermissionRadar = {},
                    onFilterStudio = {},
                    onClearData = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag(ProtectionSettingsTestTags.ClearHistoryOnExit)
            .performScrollTo()
        composeRule.onNode(
            hasTestTag(ProtectionSettingsTestTags.ClearHistoryOnExit) and isToggleable(),
        ).assertIsOn()
        composeRule.onNodeWithTag(ProtectionSettingsTestTags.SaveHistory)
            .performScrollTo()
            .performClick()
        composeRule.onNode(
            hasTestTag(ProtectionSettingsTestTags.SaveHistory) and isToggleable(),
        ).assertIsOff()
        composeRule.onNode(
            hasTestTag(ProtectionSettingsTestTags.ClearHistoryOnExit) and isToggleable(),
        )
            .assertIsOff()
            .assertIsNotEnabled()
    }
}
