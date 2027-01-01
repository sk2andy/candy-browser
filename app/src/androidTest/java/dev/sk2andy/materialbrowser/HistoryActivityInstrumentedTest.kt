package dev.sk2andy.materialbrowser

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTextInput
import dev.sk2andy.materialbrowser.ui.HistoryScreenTestTags
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.BrowsingHistoryRepository
import dev.sk2andy.materialbrowser.data.HistoryEntry
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class HistoryActivityInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<HistoryActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        BrowserSessionStore(context).saveHistory(
            listOf(
                HistoryEntry(
                    url = "https://activity.example/",
                    title = "Activity history",
                    lastVisitedAt = System.currentTimeMillis(),
                ),
            ),
        )
        composeRule.activityRule.scenario.recreate()
    }

    @After
    fun tearDown() {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun displaysPersistedHistoryInDedicatedActivity() {
        composeRule.onNodeWithText(context.getString(R.string.history_title))
            .assertIsDisplayed()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Activity history").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Activity history").assertIsDisplayed()
    }

    @Test
    fun searchesVisitsBeyondTheFirstPage() {
        val history = (0 until 500).map { index ->
            HistoryEntry("https://example.test/$index", if (index == 0) "Oldest needle" else "Recent page $index", index.toLong(), visitId = "visit-$index")
        }
        BrowserSessionStore(context).saveHistory(history)
        composeRule.activityRule.scenario.recreate()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Recent page 499").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Oldest needle").assertDoesNotExist()
        composeRule.onNodeWithTag(HistoryScreenTestTags.SearchField).performTextInput("Oldest needle")
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag(HistoryScreenTestTags.entry(history.first())).fetchSemanticsNodes().isNotEmpty() }
        // A search hit can be opened even though it was not in the initial page.
        composeRule.onNodeWithTag(HistoryScreenTestTags.entry(history.first())).assertIsDisplayed()
    }

    @Test
    fun refreshesHistoryAfterReturningToForeground() {
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Activity history").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Activity history").assertIsDisplayed()
        composeRule.activityRule.scenario.onActivity { activity ->
            BrowsingHistoryRepository.get(activity).clear()
        }

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Activity history").fetchSemanticsNodes().isEmpty() }
        composeRule.onNodeWithText("Activity history").assertDoesNotExist()
    }
}
