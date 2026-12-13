package dev.sk2andy.materialbrowser.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.browser.SearxngSettings
import dev.sk2andy.materialbrowser.browser.commands.AddressSuggestionItem
import dev.sk2andy.materialbrowser.browser.suggestions.SearchSuggestionClient
import dev.sk2andy.materialbrowser.browser.suggestions.SearchSuggestionProvider
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddressSuggestionResultsInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun removingRowsMovesTheRemainingSuggestionGradually() {
        var rows by mutableStateOf(listOf("candy browser", "candy bars", "candy store"))
        composeRule.setContent {
            MaterialBrowserTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    AddressSuggestions(
                        suggestions = rows.map(AddressSuggestionItem::Search),
                        highlightedIndex = -1,
                        onHighlight = {},
                        onSelect = {},
                        onFill = {},
                        rootHeightPx = 2_000f,
                        bottomBarTopPx = remember { mutableFloatStateOf(1_800f) },
                    )
                }
            }
        }
        val first = composeRule.onNodeWithTag(AddressSuggestionTestTags.searchRow(rows.first()))
        fun top() = first.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val start = top()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle { rows = rows.take(1) }
        composeRule.mainClock.advanceTimeBy(80)
        val middle = top()
        composeRule.mainClock.advanceTimeBy(500)
        val end = top()
        assertTrue("positions: $start, $middle, $end", start < middle && middle < end)
    }

    @Test
    fun typingAndBackspacingKeepRowsInPlaceUntilPrivateModeCancelsTheRequest() {
        val requests = AtomicInteger()
        val provider = SearchSuggestionProvider.Google
        val client = SearchSuggestionClient { url ->
            requests.incrementAndGet()
            if (url.endsWith("=can")) {
                """["can",["candy browser","candy bars"]]"""
            } else {
                """["candy",["candy shop","candy store"]]"""
            }
        }
        runBlocking {
            client.suggestions(provider, "can")
            client.suggestions(provider, "candy")
        }
        val selected = AtomicReference<AddressSuggestionItem?>()
        var query by mutableStateOf("can")
        var privateMode by mutableStateOf(false)
        composeRule.setContent {
            MaterialBrowserTheme {
                val results = rememberRemoteSuggestions(
                    query = query,
                    provider = provider,
                    settings = SearxngSettings(),
                    isIncognito = privateMode,
                    allowGeckoInternalPages = false,
                    client = client,
                )
                AddressSuggestions(
                    suggestions = results.map(AddressSuggestionItem::Search),
                    highlightedIndex = -1,
                    onHighlight = {},
                    onSelect = selected::set,
                    onFill = {},
                    rootHeightPx = 2_000f,
                    bottomBarTopPx = remember { mutableFloatStateOf(1_800f) },
                )
            }
        }

        fun row(text: String) = composeRule.onNodeWithTag(AddressSuggestionTestTags.searchRow(text))
        val top = row("candy browser").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        composeRule.mainClock.autoAdvance = false
        fun type(text: String) {
            composeRule.runOnIdle { query = text }
            composeRule.mainClock.advanceTimeBy(32)
        }

        type("cand")
        assertEquals(top, row("candy browser").fetchSemanticsNode().boundsInRoot.top, 1f)
        type("candy")
        row("candy browser").assertDoesNotExist()
        assertEquals(top, row("candy shop").fetchSemanticsNode().boundsInRoot.top, 1f)
        row("candy shop").performClick()
        assertEquals(AddressSuggestionItem.Search("candy shop"), selected.get())

        type("cand")
        row("candy shop").assertIsDisplayed()
        type("can")
        row("candy browser").assertIsDisplayed()
        type("cand")
        composeRule.runOnIdle { privateMode = true }
        composeRule.mainClock.advanceTimeBy(500)
        row("candy browser").assertDoesNotExist()
        assertEquals(2, requests.get())
    }
}
