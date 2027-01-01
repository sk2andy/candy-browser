package dev.sk2andy.materialbrowser.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.BLANK_URL
import dev.sk2andy.materialbrowser.browser.SearchShortcut
import dev.sk2andy.materialbrowser.browser.StartupAddressFocusMode
import dev.sk2andy.materialbrowser.browser.suggestions.SearchSuggestionProvider
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import dev.sk2andy.materialbrowser.shared.ui.AddressBarFieldContent
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class AddressCursorDragInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var controller: BrowserController? = null
    private fun harness() = CursorDragHarness(composeRule, composeRule.activity.resources.displayMetrics.widthPixels)

    @After
    fun tearDown() {
        composeRule.runOnIdle {
            controller?.destroy()
            if (controller != null) clearSession()
        }
    }

    @Test
    fun narrowAddressFieldCursorDragRevealsEarlierText() {
        setNarrowAddressField()
        harness().verifyEdgeDrag(composeRule.onNodeWithTag(EditorTag), left = true, "narrow-left")
    }

    @Test
    fun narrowAddressFieldCursorDragRevealsLaterText() {
        setNarrowAddressField()
        harness().verifyEdgeDrag(composeRule.onNodeWithTag(EditorTag), left = false, "narrow-right")
    }

    @Test
    fun browserAddressEditorCursorDragRevealsEarlierTextWithoutChangingTab() {
        val browser = openBrowserAddressEditor()
        val selected = composeRule.runOnIdle { browser.selectedTabId }
        harness().verifyEdgeDrag(composeRule.onNodeWithTag(AddressBarTestTags.Editor), left = true, "browser-left")
        composeRule.runOnIdle { assertEquals(selected, browser.selectedTabId) }
        composeRule.onNodeWithTag(AddressBarTestTags.Editor).assertIsFocused()
    }

    @Test
    fun browserAddressEditorCursorDragRevealsLaterTextWithoutChangingTab() {
        val browser = openBrowserAddressEditor()
        val selected = composeRule.runOnIdle { browser.selectedTabId }
        harness().verifyEdgeDrag(composeRule.onNodeWithTag(AddressBarTestTags.Editor), left = false, "browser-right")
        composeRule.runOnIdle { assertEquals(selected, browser.selectedTabId) }
        composeRule.onNodeWithTag(AddressBarTestTags.Editor).assertIsFocused()
    }

    @Test
    fun browserAddressEditorPreservesKeyboardCursorAndSelection() {
        openBrowserAddressEditor()
        val editor = composeRule.onNodeWithTag(AddressBarTestTags.Editor)
        editor.performTextInputSelection(TextRange(100))
        editor.performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(TextRange(99), harness().selection(editor))
        editor.performTextInputSelection(TextRange(80, 95))
        assertEquals(TextRange(80, 95), harness().selection(editor))
        editor.performTextInput("replacement")
        assertEquals(
            LongAddress.replaceRange(80, 95, "replacement"),
            editor.fetchSemanticsNode().config[SemanticsProperties.EditableText].text,
        )
    }

    @Test
    @OptIn(ExperimentalFoundationApi::class)
    fun explicitAddressReplacementClearsUndoEvenForSameValue() {
        lateinit var state: AddressEditorState
        composeRule.setContent {
            state = remember { AddressEditorState(TextFieldValue(), shortcuts = { emptyList() }) }
            var value by state
            MaterialTheme {
                AddressBarFieldContent(
                    editing = true,
                    editValue = value,
                    onEditValueChange = { value = it },
                    editorState = state.field,
                    editorInputTransformation = state.inputTransformation,
                    ghostCompletion = null,
                    placeholder = "URL",
                    displayText = "",
                    onSubmitAddress = {},
                    modifier = Modifier.size(190.dp, 48.dp),
                    editorModifier = Modifier.testTag(EditorTag),
                )
            }
        }
        val editor = composeRule.onNodeWithTag(EditorTag).performClick()
        editor.performTextInput("private draft")
        composeRule.runOnIdle {
            assertTrue(state.field.undoState.canUndo)
            var value by state
            value = value
            assertFalse(state.field.undoState.canUndo)
        }
    }

    private fun setNarrowAddressField() {
        composeRule.setContent {
            val state = remember { AddressEditorState(TextFieldValue(LongAddress), shortcuts = { emptyList() }) }
            var value by state
            MaterialTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    AddressBarFieldContent(
                        editing = true,
                        editValue = value,
                        onEditValueChange = { value = it },
                        editorState = state.field,
                        editorInputTransformation = state.inputTransformation,
                        ghostCompletion = null,
                        placeholder = "URL",
                        displayText = "",
                        onSubmitAddress = {},
                        modifier = Modifier.size(190.dp, 48.dp),
                        editorModifier = Modifier.testTag(EditorTag),
                    )
                }
            }
        }
        composeRule.onNodeWithTag(EditorTag).performClick()
    }

    private fun openBrowserAddressEditor(): BrowserController {
        val browser = composeRule.runOnIdle {
            clearSession()
            BrowserController(composeRule.activity).also {
                controller = it
                it.updateSearchSuggestionProvider(SearchSuggestionProvider.None)
                it.onStart()
                it.onResume()
            }
        }
        composeRule.setContent {
            MaterialBrowserTheme {
                BrowserScreen(controller = browser, openAddressEditorOnLaunch = true)
            }
        }
        composeRule.onNodeWithTag(AddressBarTestTags.Editor).performTextInput(LongAddress)
        return browser
    }

    private fun clearSession() {
        composeRule.activity.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private companion object {
        const val EditorTag = "cursor_drag_editor"
    }
}

private val LongAddress = "https://example.test/" + (1..7).joinToString("/") { "segment-$it-abcdefghijklmnop" } + "/"

@OptIn(ExperimentalTestApi::class)
private class CursorDragHarness(
    private val composeRule: ComposeTestRule,
    private val widthPixels: Int,
) {
    fun verifyEdgeDrag(editor: SemanticsNodeInteraction, left: Boolean, evidenceName: String) {
        editor.performTextInputSelection(TextRange(if (left) LongAddress.length else 0))
        composeRule.waitForIdle()
        SystemClock.sleep(550)
        val tapNode = editor.fetchSemanticsNode()
        val tapPoint = composeRule.runOnIdle {
            tapNode.layoutInfo.coordinates.localToScreen(Offset(tapNode.size.width / 2f, tapNode.size.height / 2f))
        }
        val tapTime = SystemClock.uptimeMillis()
        inject(MotionEvent.ACTION_DOWN, tapPoint.x, tapPoint.y, tapTime)
        SystemClock.sleep(80)
        inject(MotionEvent.ACTION_UP, tapPoint.x, tapPoint.y, tapTime)
        composeRule.waitForIdle()

        val cursor = composeRule.onNode(
            SemanticsMatcher("visible insertion handle") { node ->
                node.config.toString().contains("handle=Cursor") &&
                    node.config.toString().contains("visible=true")
            },
            useUnmergedTree = true,
        )
        // The IME resize may overlap the first tap in a synthetic host. Wait for the focused
        // field to settle, then place the cursor again if the handle was not yet shown.
        if (runCatching { composeRule.waitUntil(1_500) { runCatching { cursor.fetchSemanticsNode(); true }.getOrDefault(false) } }.isFailure) {
            SystemClock.sleep(550)
            val point = editor.fetchSemanticsNode().let { node ->
                composeRule.runOnIdle {
                    node.layoutInfo.coordinates.localToScreen(Offset(node.size.width / 2f, node.size.height / 2f))
                }
            }
            val down = SystemClock.uptimeMillis()
            inject(MotionEvent.ACTION_DOWN, point.x, point.y, down)
            SystemClock.sleep(80)
            inject(MotionEvent.ACTION_UP, point.x, point.y, down)
        }
        composeRule.waitUntil(5_000) { runCatching { cursor.fetchSemanticsNode(); true }.getOrDefault(false) }
        val cursorNode = cursor.fetchSemanticsNode()
        val editorNode = editor.fetchSemanticsNode()
        val start = composeRule.runOnIdle {
            cursorNode.layoutInfo.coordinates.localToScreen(Offset(cursorNode.size.width / 2f, cursorNode.size.height / 2f))
        }
        val edge = composeRule.runOnIdle {
            val coordinates = editorNode.layoutInfo.coordinates
            if (left) {
                (coordinates.localToScreen(Offset.Zero).x - 160f).coerceAtLeast(3f)
            } else {
                (coordinates.localToScreen(Offset(editorNode.size.width.toFloat(), 0f)).x + 160f)
                    .coerceAtMost(widthPixels - 4f)
            }
        }
        val initial = selection(editor)
        assertTrue(initial.collapsed)
        capture("$evidenceName-before.png")
        val downTime = SystemClock.uptimeMillis()
        inject(MotionEvent.ACTION_DOWN, start.x, start.y, downTime)
        try {
            repeat(15) {
                val x = start.x + (edge - start.x) * (it + 1) / 15f
                inject(MotionEvent.ACTION_MOVE, x, start.y, downTime)
                SystemClock.sleep(24)
            }
            val edgeSelection = selection(editor)
            SystemClock.sleep(500)
            val stationarySelection = selection(editor)
            // Continue the same single-finger drag at the physical edge. The native selection
            // manager reacts to movement; this is not a sequence of new taps or key events.
            repeat(100) {
                inject(MotionEvent.ACTION_MOVE, edge + it % 2, start.y, downTime)
                SystemClock.sleep(24)
            }
            println("CANDY464 $evidenceName edge=$edgeSelection stationary=$stationarySelection")
        } finally {
            inject(MotionEvent.ACTION_UP, edge, start.y, downTime)
        }
        composeRule.waitForIdle()
        val final = selection(editor)
        capture("$evidenceName-after.png")
        println("CANDY464 $evidenceName initial=$initial final=$final length=${LongAddress.length} edge=$edge")
        assertTrue(final.collapsed)
        assertEquals(LongAddress, editor.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        assertTrue(
            "Dragging toward the $evidenceName edge should reveal previously hidden text: $initial -> $final",
            if (left) initial.end > 100 && final.end == 0
            else initial.end < 100 && final.end == LongAddress.length,
        )
    }

    fun selection(editor: SemanticsNodeInteraction): TextRange =
        editor.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    private fun capture(filename: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File(instrumentation.targetContext.getExternalFilesDir(null), "cursor-$filename")
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private fun inject(action: Int, x: Float, y: Float, downTime: Long) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true))
        } finally {
            event.recycle()
        }
    }

}

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class MainActivityAddressCursorDragInstrumentedTest {
    @get:Rule val composeRule = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = BrowserSessionStore(context)

    @Before
    fun prepare() {
        clearSession()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        assertTrue(store.saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.GeckoView))
        store.saveStartupAnimationEnabled(false)
        store.saveOpenHomeOnStartupEnabled(false)
        store.saveStartupAddressFocusMode(StartupAddressFocusMode.Always)
        store.saveSearchSuggestionProvider(SearchSuggestionProvider.None)
        store.saveSearchShortcuts(listOf(SearchShortcut("gh", "https://github.com/search?q=%s")))
        val selected = BrowserTab(id = "cursor-active", lastAccessedAt = System.currentTimeMillis(), url = BLANK_URL)
        val neighbor = BrowserTab(id = "cursor-neighbor", lastAccessedAt = System.currentTimeMillis(), url = BLANK_URL)
        assertTrue(store.saveTabsImmediately(listOf(neighbor, selected), selected.id))
    }

    @After
    fun cleanup() = clearSession()

    @Test
    fun realMainActivityAddressCursorDragsLeftWithoutChangingTabs() = verifyMainActivityDrag(left = true)

    @Test
    fun realMainActivityAddressCursorDragsRightWithoutChangingTabs() = verifyMainActivityDrag(left = false)

    private fun verifyMainActivityDrag(left: Boolean) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val editor = awaitEditor()
            editor.performTextInput(LongAddress)
            var selected = ""
            var count = 0
            var width = 0
            scenario.onActivity { activity ->
                val browser = activity.browserControllerForTesting()
                selected = browser.selectedTabId
                count = browser.activeTabs.size
                width = activity.resources.displayMetrics.widthPixels
            }
            assertEquals(2, count)
            val harness = CursorDragHarness(composeRule, width)
            harness.verifyEdgeDrag(editor, left = left, if (left) "main-activity-left" else "main-activity-right")
            editor.assertIsFocused()
            scenario.onActivity { activity ->
                val browser = activity.browserControllerForTesting()
                assertEquals(selected, browser.selectedTabId)
                assertEquals(count, browser.activeTabs.size)
                assertEquals(BLANK_URL, browser.selectedTab.url)
            }
        }
    }

    @Test
    fun hiddenShortcutPrefixRemainsProtectedAndRemovable() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val editor = awaitEditor()
            editor.performTextInput("!gh query")
            val chip = composeRule.onNodeWithTag(AddressSearchShortcutTestTags.Chip)
            chip.assertIsDisplayed()
            editor.performSemanticsAction(SemanticsActions.SetSelection) { it(0, 0, false) }
            println("CANDY464 prefix before backspace selection=" + editor.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
            editor.performKeyInput { pressKey(Key.Backspace) }
            println("CANDY464 prefix after backspace input=" + editor.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            chip.assertIsDisplayed()
            assertEquals("query", editor.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            editor.performSemanticsAction(SemanticsActions.SetSelection) { it(0, 5, false) }
            editor.performKeyInput { pressKey(Key.Backspace) }
            chip.assertIsDisplayed()
            assertEquals("", editor.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            editor.performKeyInput { pressKey(Key.Backspace) }
            chip.assertDoesNotExist()
        }
    }

    private fun awaitEditor(): SemanticsNodeInteraction {
        val editor = composeRule.onNodeWithTag(AddressBarTestTags.Editor, useUnmergedTree = true)
        composeRule.waitUntil(10_000) { runCatching { editor.fetchSemanticsNode() }.isSuccess }
        return editor.assertIsFocused()
    }

    private fun clearSession() {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }
}
