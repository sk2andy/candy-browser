package dev.sk2andy.materialbrowser.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.shared.topping.ToppingFrameScope
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UserscriptManagementScreenInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun savedScriptCanBeToggledImportedAndDeleted() {
        val toggles = mutableListOf<Pair<String, Boolean>>()
        val deletes = mutableListOf<String>()
        val saves = mutableListOf<Pair<String?, String>>()
        var importRequested = false
        var discoverRequested = false
        composeRule.setContent {
            MaterialBrowserTheme {
                UserscriptManagementScreen(
                    scripts = listOf(testScript()),
                    onToggle = { id, enabled, onResult ->
                        toggles += id to enabled
                        onResult(null)
                    },
                    onSave = { id, source, onResult ->
                        saves += id to source
                        onResult(null)
                    },
                    onDelete = { id, onResult ->
                        deletes += id
                        onResult(null)
                    },
                    onImport = { importRequested = true },
                    onDiscover = { discoverRequested = true },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag(UserscriptManagementTestTags.Screen).assertExists()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.edit("reader-theme"))
            .performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.EditorSource)
            .assertTextContains("// source")
        composeRule.onNodeWithTag(UserscriptManagementTestTags.EditorSave).performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.Editor).assertDoesNotExist()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.toggle("reader-theme"))
            .assertIsOn()
            .performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.Import).performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.Discover).performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.delete("reader-theme"))
            .performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.DeleteConfirmation).assertExists()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.DeleteConfirm).performClick()

        assertEquals(listOf("reader-theme" to "// source"), saves)
        assertEquals(listOf("reader-theme" to false), toggles)
        assertTrue(importRequested)
        assertTrue(discoverRequested)
        assertEquals(listOf("reader-theme"), deletes)
    }

    @Test
    fun editorStartsFromTemplateAndDisplaysValidationFailure() {
        composeRule.setContent {
            MaterialBrowserTheme {
                UserscriptManagementScreen(
                    scripts = emptyList(),
                    onToggle = { _, _, onResult -> onResult(null) },
                    onSave = { _, _, onResult -> onResult("Missing @match") },
                    onDelete = { _, onResult -> onResult(null) },
                    onImport = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag(UserscriptManagementTestTags.Add).performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.Editor).assertExists()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.EditorSource)
            .assertTextContains("@match", substring = true)
            .performTextClearance()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.EditorSource)
            .performTextInput("invalid source")
        composeRule.onNodeWithTag(UserscriptManagementTestTags.EditorSave).performClick()
        composeRule.onNodeWithText("Missing @match").assertExists()
    }

    @Test
    fun mutationFailuresStayVisibleAndKeepDeleteConfirmationOpen() {
        composeRule.setContent {
            MaterialBrowserTheme {
                UserscriptManagementScreen(
                    scripts = listOf(testScript()),
                    onToggle = { _, _, onResult -> onResult("Toggle failed") },
                    onSave = { _, _, onResult -> onResult(null) },
                    onDelete = { _, onResult -> onResult("Delete failed") },
                    onImport = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag(UserscriptManagementTestTags.toggle("reader-theme"))
            .performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.ActionError).assertExists()
        composeRule.onNodeWithText("Toggle failed").assertExists()

        composeRule.onNodeWithTag(UserscriptManagementTestTags.delete("reader-theme"))
            .performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.DeleteConfirm).performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.DeleteConfirmation).assertExists()
        composeRule.onNodeWithText("Delete failed").assertExists()
    }

    @Test
    fun frameAllowanceCanOnlyBeSelectedWithinDeclaredScope() {
        val changes = mutableListOf<Pair<String, ToppingFrameScope>>()
        composeRule.setContent {
            MaterialBrowserTheme {
                UserscriptManagementScreen(
                    scripts = listOf(
                        testScript().copy(
                            declaredFrameScope = ToppingFrameScope.SameOrigin,
                            allowedFrameScope = ToppingFrameScope.Top,
                        ),
                    ),
                    onToggle = { _, _, onResult -> onResult(null) },
                    onSave = { _, _, onResult -> onResult(null) },
                    onDelete = { _, onResult -> onResult(null) },
                    onSetFrameScope = { id, scope, onResult ->
                        changes += id to scope
                        onResult(null)
                    },
                    onImport = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag(UserscriptManagementTestTags.frameScope("reader-theme"))
            .performClick()
        composeRule.onNodeWithTag(UserscriptManagementTestTags.FrameScopeDialog).assertExists()
        composeRule.onNodeWithTag(
            UserscriptManagementTestTags.frameScopeOption(
                "reader-theme",
                ToppingFrameScope.AllMatching,
            ),
        ).assertDoesNotExist()
        composeRule.onNodeWithTag(
            UserscriptManagementTestTags.frameScopeOption(
                "reader-theme",
                ToppingFrameScope.SameOrigin,
            ),
        ).performClick()

        assertEquals(
            listOf("reader-theme" to ToppingFrameScope.SameOrigin),
            changes,
        )
        composeRule.onNodeWithTag(UserscriptManagementTestTags.FrameScopeDialog).assertDoesNotExist()
    }

    @Test
    fun safetyDetailsStartExpandedThenCollapseOnReentryWithoutHidingRisk() {
        val prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("toppings_ui", Context.MODE_PRIVATE)
        val seenBefore = prefs.getBoolean("safety_warning_seen", false)
        val hadSeenValue = prefs.contains("safety_warning_seen")
        prefs.edit().remove("safety_warning_seen").apply()
        val show = mutableStateOf(true)
        try {
            composeRule.setContent {
                MaterialBrowserTheme {
                    if (show.value) {
                        UserscriptManagementScreen(
                            scripts = emptyList(),
                            isRuntimeSupported = false,
                            onToggle = { _, _, onResult -> onResult(null) },
                            onSave = { _, _, onResult -> onResult(null) },
                            onDelete = { _, onResult -> onResult(null) },
                            onImport = {},
                            onDismiss = {},
                        )
                    }
                }
            }

            val tags = UserscriptManagementTestTags
            val support = ApplicationProvider.getApplicationContext<Context>()
                .getString(R.string.userscript_selected_gm_apis)
            composeRule.onNodeWithTag(tags.SafetyDetails).assertExists()
            composeRule.onNodeWithText(support).assertExists()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                prefs.getBoolean("safety_warning_seen", false)
            }
            composeRule.runOnIdle { show.value = false }
            composeRule.onNodeWithTag(tags.Screen).assertDoesNotExist()
            composeRule.runOnIdle { show.value = true }

            composeRule.onNodeWithTag(tags.SafetyDetails).assertDoesNotExist()
            composeRule.onNodeWithText(support).assertDoesNotExist()
            composeRule.onNodeWithTag(tags.SafetyRisk).assertIsDisplayed()
            composeRule.onNodeWithTag(tags.UnsupportedRuntime).assertIsDisplayed()
            composeRule.onNodeWithTag(tags.SafetyToggle).performClick()
            composeRule.onNodeWithTag(tags.SafetyDetails).assertIsDisplayed()
            composeRule.onNodeWithText(support).assertExists()
            composeRule.onNodeWithTag(tags.SafetyToggle).performClick()
            composeRule.onNodeWithTag(tags.SafetyDetails).assertDoesNotExist()
            composeRule.onNodeWithTag(tags.Discover).assertIsDisplayed()
        } finally {
            val edit = prefs.edit()
            if (hadSeenValue) edit.putBoolean("safety_warning_seen", seenBefore)
            else edit.remove("safety_warning_seen")
            edit.apply()
        }
    }

    private fun testScript() = UserscriptUiItem(
        id = "reader-theme",
        name = "Reader theme",
        source = "// source",
        enabled = true,
        runAtLabel = "document-end",
        urlPatterns = listOf("https://example.com/*"),
    )
}
