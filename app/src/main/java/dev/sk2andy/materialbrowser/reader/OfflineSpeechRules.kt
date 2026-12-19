package dev.sk2andy.materialbrowser.reader

internal data class OfflineSpeechChunk(val start: Int, val end: Int, val text: String)

internal object OfflineSpeechRules {
    private const val MAX_CHUNK_CHARACTERS = 240
    private val abbreviation = Regex(
        """(?iu)(?<![\p{L}\p{N}])(?:z\.\s?B\.|d\.\s?h\.|u\.\s?a\.|e\.g\.|i\.e\.|Dr\.|Prof\.|Mr\.|Mrs\.|Ms\.|bzw\.|ca\.|usw\.|etc\.|Nr\.|No\.|St\.)""",
    )

    /** Real sentence starts, independent of the maximum input size of any speech engine. */
    fun sentenceStarts(text: String): IntArray {
        val first = text.indexOfFirst { !it.isWhitespace() }
        if (first < 0) return IntArray(0)
        return (sequenceOf(first) + subsequentSentenceStarts(text, first)).toList().toIntArray()
    }

    private fun subsequentSentenceStarts(text: String, from: Int): Sequence<Int> = sequence {
        var cursor = from
        val abbreviations = abbreviation.findAll(text, from).iterator()
        var abbreviationRange = if (abbreviations.hasNext()) abbreviations.next().range else null
        while (cursor < text.length) {
            if (abbreviationRange?.let { cursor > it.last } == true) {
                abbreviationRange = if (abbreviations.hasNext()) abbreviations.next().range else null
            }
            if (!isSentenceEnd(text, cursor, abbreviationRange?.contains(cursor) == true)) {
                cursor++
                continue
            }
            cursor++
            while (cursor < text.length && text[cursor] in SENTENCE_SUFFIX) cursor++
            while (cursor < text.length && text[cursor].isWhitespace()) cursor++
            if (cursor < text.length) yield(cursor)
        }
    }

    fun previousSentenceStart(starts: IntArray, offset: Int): Int? {
        val found = starts.binarySearch(offset)
        val current = if (found >= 0) found else -found - 2
        return starts.getOrNull(current - 1)
    }

    /** Long sentences may need several utterances, but these are not navigation targets. */
    fun sentenceUtterances(text: String, offset: Int, maxLength: Int): Sequence<OfflineSpeechChunk> =
        sequence {
            var start = offset.coerceIn(0, text.length)
            val starts = subsequentSentenceStarts(text, start).iterator()
            var boundary = if (starts.hasNext()) starts.next() else text.length
            val limit = maxLength.coerceAtLeast(2)
            while (start < text.length) {
                var end = minOf(start + limit, boundary)
                if (end < boundary) {
                    end = text.lastIndexOf(' ', end - 1).takeIf { it > start } ?: end
                }
                if (end < text.length && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
                val chunk = text.substring(start, end)
                if (chunk.isNotBlank()) yield(OfflineSpeechChunk(start, end, chunk))
                start = end
                while (start < boundary && text[start].isWhitespace()) start++
                if (start == boundary) boundary = if (starts.hasNext()) starts.next() else text.length
            }
        }

    private const val SENTENCE_CLOSERS = "\"'’”)]}"
    private const val SENTENCE_SUFFIX = ".!?。！？" + SENTENCE_CLOSERS

    fun nextChunk(text: String, offset: Int): OfflineSpeechChunk? {
        var start = offset.coerceIn(0, text.length)
        while (start < text.length && text[start].isWhitespace()) start++
        if (start == text.length) return null
        var end = minOf(text.length, start + MAX_CHUNK_CHARACTERS)
        val protectedAbbreviations = abbreviation.findAll(text.substring(start, minOf(text.length, end + 8)))
            .map { (it.range.first + start)..(it.range.last + start) }
            .toList()
        val punctuation = (start until end).firstOrNull { index ->
            isSentenceEnd(text, index, protectedAbbreviations.any { index in it })
        }
        if (punctuation != null) {
            end = punctuation + 1
        } else if (end < text.length) {
            end = text.lastIndexOf(' ', end - 1).takeIf { it > start } ?: end
        }
        if (end < text.length && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
        return OfflineSpeechChunk(start, end, text.substring(start, end))
    }

    private fun isSentenceEnd(text: String, index: Int, isAbbreviation: Boolean): Boolean =
        when (text[index]) {
            '\n', '。', '！', '？' -> true
            '!', '?' -> index + 1 == text.length || text[index + 1].isWhitespace() ||
                text[index + 1] in SENTENCE_CLOSERS
            '.' -> !isAbbreviation && isSentencePeriod(text, index)
            else -> false
        }

    private fun isSentencePeriod(text: String, index: Int): Boolean {
        val next = text.getOrNull(index + 1)
        // Internal punctuation in numbers, domains, email addresses and initialisms is not a stop.
        if (next != null && !next.isWhitespace() && next !in SENTENCE_CLOSERS) return false
        // German ordinal dates, such as 12. Oktober, retain the date context.
        if (text.getOrNull(index - 1)?.isDigit() == true && next?.isWhitespace() == true) return false
        // Keep a person's initial with the name.
        if (index > 0 && text[index - 1].isUpperCase() &&
            (index == 1 || !text[index - 2].isLetter()) && next?.isWhitespace() == true
        ) return false
        return true
    }
}
