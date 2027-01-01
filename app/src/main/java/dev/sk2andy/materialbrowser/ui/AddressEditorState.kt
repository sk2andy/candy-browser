package dev.sk2andy.materialbrowser.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.text.input.TextFieldValue
import dev.sk2andy.materialbrowser.browser.SearchShortcut
import kotlin.reflect.KProperty

/** Owns the editable address, including the native IME composition and cursor. */
@Stable
internal class AddressEditorState(
    initialValue: TextFieldValue,
    shortcuts: () -> List<SearchShortcut>,
) {
    val field = TextFieldState(initialValue.text, initialValue.selection)

    val inputTransformation = InputTransformation {
        val proposedText = asCharSequence()
        // Ordinary URLs and searches cannot match a shortcut, so cursor drags do not copy
        // the complete address into two temporary TextFieldValues for each pointer update.
        if (originalText.firstOrNull() != '!' && proposedText.firstOrNull() != '!') {
            return@InputTransformation
        }
        val previous = TextFieldValue(originalText.toString(), originalSelection)
        val proposed = TextFieldValue(proposedText.toString(), selection)
        val accepted = AddressSearchShortcutRules.edit(
            previous,
            proposed,
            shortcuts(),
            nativeHiddenPrefixDeletion = true,
        )
        when {
            accepted == proposed -> Unit
            accepted == previous -> revertAllChanges()
            else -> {
                if (accepted.text != proposed.text) replace(0, length, accepted.text)
                selection = accepted.selection
            }
        }
    }

    private val currentValue = derivedStateOf {
        TextFieldValue(field.text.toString(), field.selection, field.composition)
    }

    operator fun getValue(thisRef: Any?, property: KProperty<*>): TextFieldValue = currentValue.value

    @OptIn(ExperimentalFoundationApi::class)
    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: TextFieldValue) {
        // An explicit replacement can open another tab/profile with the same address. Never
        // carry the previous editing session's undo history into that session.
        field.undoState.clearHistory()
        if (currentValue.value.text == value.text && field.selection == value.selection) return
        field.edit {
            if (asCharSequence().toString() != value.text) replace(0, length, value.text)
            selection = value.selection
        }
    }
}
