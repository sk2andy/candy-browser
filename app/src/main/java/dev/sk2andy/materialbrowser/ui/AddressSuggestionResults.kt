package dev.sk2andy.materialbrowser.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.SearchShortcutMatch
import dev.sk2andy.materialbrowser.browser.SearxngSettings
import dev.sk2andy.materialbrowser.browser.commands.AddressSuggestionItem
import dev.sk2andy.materialbrowser.browser.suggestions.SearchSuggestionClient
import dev.sk2andy.materialbrowser.browser.suggestions.SearchSuggestionProvider
import dev.sk2andy.materialbrowser.browser.suggestions.SearchSuggestionRules
import dev.sk2andy.materialbrowser.recall.RecallMatch
import dev.sk2andy.materialbrowser.recall.RecallRules
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

@Composable
internal fun rememberAddressSuggestionItems(
    controller: BrowserController,
    input: String,
    shortcut: SearchShortcutMatch?,
    client: SearchSuggestionClient,
): List<AddressSuggestionItem> {
    val remote = rememberRemoteSuggestions(
        query = shortcut?.query ?: input,
        provider = controller.searchSuggestionProvider,
        settings = controller.searxngSettings,
        isIncognito = controller.selectedTab.isIncognito,
        allowGeckoInternalPages = controller.usesGeckoEngine,
        client = client,
    )
    val recall = if (shortcut == null && !controller.selectedTab.isIncognito &&
        controller.isRecallEnabled && RecallRules.canSearchFromAddress(input, controller.isHistorySuggestionsEnabled)
    ) {
        rememberRecallSuggestions(controller, input)
    } else {
        emptyList()
    }
    return remember(controller, input, remote, recall) {
        derivedStateOf {
            controller.addressSuggestionItems(input, remote, recall, limit = 10)
        }
    }.value
}

@Composable
internal fun rememberRemoteSuggestions(
    query: String,
    provider: SearchSuggestionProvider,
    settings: SearxngSettings,
    isIncognito: Boolean,
    allowGeckoInternalPages: Boolean,
    client: SearchSuggestionClient,
): List<String> {
    val input = query.trim()
    val allowed = remember(input, provider, isIncognito, settings, allowGeckoInternalPages) {
        SearchSuggestionRules.shouldRequest(
            query = input,
            provider = provider,
            isIncognito = isIncognito,
            searxngInstanceUrl = settings.instanceUrl,
            allowGeckoInternalPages = allowGeckoInternalPages,
        )
    }
    if (!allowed) return emptyList()

    var results by remember(client, provider, settings) { mutableStateOf(AddressSuggestionResults<String>()) }
    // Backspace can restore a previous response immediately, without another debounce.
    val cached = remember(client, input, provider, settings) {
        client.cachedSuggestions(provider, input, settings)
    }
    LaunchedEffect(client, input, provider, settings) {
        val suggestions = cached ?: run {
            delay(SearchSuggestionRules.DEBOUNCE_MILLIS)
            client.suggestions(provider, input, settings)
        }
        results = AddressSuggestionResults(input, suggestions)
    }
    return cached ?: remember(results, input) { results.searchSuggestions(input) }
}

@Composable
private fun rememberRecallSuggestions(controller: BrowserController, input: String): List<RecallMatch> {
    val explicit = RecallRules.isExplicitCommand(input)
    if (!explicit && RecallRules.addressQuery(input) == null) return emptyList()
    var results by remember(controller, explicit) { mutableStateOf(AddressSuggestionResults<RecallMatch>()) }
    LaunchedEffect(controller, input) {
        val matches = suspendCancellableCoroutine<List<RecallMatch>> { continuation ->
            controller.searchRecallForAddress(input) { matches ->
                if (continuation.isActive) continuation.resume(matches)
            }
        }
        results = AddressSuggestionResults(input, matches)
    }
    return remember(results, input) { results.recallMatches(input) }
}

internal fun AddressSuggestionResults<String>.searchSuggestions(input: String): List<String> =
    forInput(input) { it.length > input.length && it.startsWith(input, ignoreCase = true) }

internal fun AddressSuggestionResults<RecallMatch>.recallMatches(input: String): List<RecallMatch> {
    if (items.isEmpty() || query == input) return items
    // Enter submits the first explicit Recall result. Never submit the previous query's hit.
    if (RecallRules.isExplicitCommand(input)) return emptyList()
    val terms = RecallRules.meaningfulTerms(input)
    return forInput(input) { match ->
        val words = RecallRules.meaningfulTerms("${match.title} ${match.excerpt}")
        terms.all { term -> words.any { it.startsWith(term) } }
    }
}

internal data class AddressSuggestionResults<T>(val query: String = "", val items: List<T> = emptyList()) {
    fun forInput(input: String, matches: (T) -> Boolean): List<T> {
        if (input.equals(query, ignoreCase = true)) return items
        if (!input.startsWith(query, ignoreCase = true) && !query.startsWith(input, ignoreCase = true)) {
            return emptyList()
        }
        return items.filter(matches)
    }
}
