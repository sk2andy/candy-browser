package dev.sk2andy.materialbrowser.shared.ui

import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.roundToInt

/** Locate the same character after the paragraph wraps at a new font size. */
internal class ReaderParagraphLayout {
    var coordinates: LayoutCoordinates? = null
    var text: TextLayoutResult? = null

    private val top: Float?
        get() = coordinates?.takeIf { it.isAttached }?.positionInRoot()?.y

    fun visibleLine(): ReaderLineAnchor? {
        val layout = text ?: return null
        val y = top ?: return null
        if (y + layout.size.height <= 0f) return null
        val line = layout.getLineForVerticalPosition((-y).coerceAtLeast(0f))
        return ReaderLineAnchor(this, layout.getLineStart(line), y + layout.getLineTop(line))
    }

    fun lineTop(offset: Int): Float? {
        val layout = text ?: return null
        return top?.plus(layout.getLineTop(layout.getLineForOffset(offset)))
    }
}

internal class ReaderLineAnchor(
    private val paragraph: ReaderParagraphLayout,
    private val character: Int,
    private val previousTop: Float,
) {
    fun displacement(): Int =
        ((paragraph.lineTop(character) ?: previousTop) - previousTop).roundToInt()
}
