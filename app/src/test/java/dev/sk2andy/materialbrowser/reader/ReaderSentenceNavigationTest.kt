package dev.sk2andy.materialbrowser.reader

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSentenceNavigationTest {
    @Test
    fun `previous starts before current sentence even at its exact first character`() {
        val text = "  First sentence. Second sentence! Third sentence?"
        val starts = OfflineSpeechRules.sentenceStarts(text)

        assertArrayEquals(
            intArrayOf(text.indexOf("First"), text.indexOf("Second"), text.indexOf("Third")),
            starts,
        )
        assertNull(OfflineSpeechRules.previousSentenceStart(starts, text.indexOf("First") + 4))
        assertEquals(starts[0], OfflineSpeechRules.previousSentenceStart(starts, starts[1]))
        assertEquals(starts[1], OfflineSpeechRules.previousSentenceStart(starts, starts[2] + 4))
        assertNull(OfflineSpeechRules.previousSentenceStart(intArrayOf(), 0))
    }

    @Test
    fun `abbreviations and decimals do not become navigation points`() {
        val text = "Dr. Meyer zahlt z. B. 3.14 Euro. „Wirklich?!“\nNächster Satz."
        val starts = OfflineSpeechRules.sentenceStarts(text)
        assertArrayEquals(intArrayOf(0, text.indexOf("„"), text.indexOf("Nächster")), starts)
    }

    @Test
    fun `a long sentence can require several utterances but has one start`() {
        val text = "🙂".repeat(12) + ". 次の文。最後です。"
        val starts = OfflineSpeechRules.sentenceStarts(text)
        val utterances = OfflineSpeechRules.sentenceUtterances(text, 0, 9).toList()

        assertArrayEquals(intArrayOf(0, text.indexOf("次"), text.indexOf("最")), starts)
        assertTrue(utterances.size > starts.size)
        assertTrue(utterances.all { it.text.length <= 9 })
        assertFalse(utterances.any { it.text.first().isLowSurrogate() || it.text.last().isHighSurrogate() })
        assertNull(OfflineSpeechRules.previousSentenceStart(starts, utterances[1].start))
        assertEquals(0, OfflineSpeechRules.previousSentenceStart(starts, starts[1]))
    }
}
