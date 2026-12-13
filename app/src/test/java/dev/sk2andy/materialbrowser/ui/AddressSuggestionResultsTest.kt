package dev.sk2andy.materialbrowser.ui

import dev.sk2andy.materialbrowser.recall.RecallMatch
import org.junit.Assert.assertEquals
import org.junit.Test

class AddressSuggestionResultsTest {
    @Test
    fun `typing and backspacing retain only completions of the current prefix`() {
        val suggestions = listOf("candy", "Candy Browser", "candle", "android apps")
        val results = AddressSuggestionResults("cand", suggestions)

        assertEquals(suggestions, results.searchSuggestions("cand"))
        assertEquals(listOf("Candy Browser"), results.searchSuggestions("candy"))
        assertEquals(suggestions.take(3), results.searchSuggestions("can"))
        assertEquals(emptyList<String>(), results.searchSuggestions("android"))
    }

    @Test
    fun `matching recall words with accents stay visible while typing`() {
        val match = RecallMatch("personal", "https://example.com", "München", "Wetter", 1L, 1.0)
        val results = AddressSuggestionResults("münchen we", listOf(match))

        assertEquals(listOf(match), results.recallMatches("münchen wet"))
    }

    @Test
    fun `recall keeps matching excerpts but never carries a hit to another explicit query`() {
        val match = RecallMatch("personal", "https://example.com", "Candy", "browser tips", 1L, 1.0)
        val results = AddressSuggestionResults("candy bro", listOf(match))
        val explicit = results.copy(query = ">recall candy bro")

        assertEquals(listOf(match), results.recallMatches("candy brow"))
        assertEquals(emptyList<RecallMatch>(), results.recallMatches("candy broth"))
        assertEquals(listOf(match), explicit.recallMatches(">recall candy bro"))
        assertEquals(emptyList<RecallMatch>(), explicit.recallMatches(">recall candy brow"))
    }
}
