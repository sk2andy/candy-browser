package dev.sk2andy.materialbrowser.browser.gecko

import dev.sk2andy.materialbrowser.browser.BrowserEngineWebPromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineWebPromptResponse
import dev.sk2andy.materialbrowser.browser.BrowserWebPromptChoice
import dev.sk2andy.materialbrowser.browser.BrowserWebPromptKind
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession

internal fun geckoChoiceRequest(
    prompt: GeckoSession.PromptDelegate.ChoicePrompt,
    isCurrent: () -> Boolean,
): BrowserEngineWebPromptRequest {
    val choices = prompt.choices.orEmpty()
    val allowMultiple = prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE
    return BrowserEngineWebPromptRequest(
        kind = BrowserWebPromptKind.Choice,
        title = prompt.title,
        message = prompt.message,
        defaultValue = null,
        choices = choices.map { choice ->
            BrowserWebPromptChoice(choice.id, choice.label, choice.selected, choice.disabled, choice.separator)
        },
        allowMultiple = allowMultiple,
        response = GeckoWebPromptResponse(
            isCurrent = isCurrent,
            confirmAction = { value ->
                val selected = value.orEmpty().split('\u001F').filter(String::isNotEmpty)
                    .mapNotNull { id -> choices.firstOrNull { it.id == id } }.toTypedArray()
                if (allowMultiple) prompt.confirm(selected)
                else selected.firstOrNull()?.let(prompt::confirm) ?: prompt.dismiss()
            },
            dismissAction = prompt::dismiss,
        ),
    )
}

internal class GeckoWebPromptResponse(
    private val isCurrent: () -> Boolean,
    private val confirmAction: (String?) -> GeckoSession.PromptDelegate.PromptResponse,
    private val dismissAction: () -> GeckoSession.PromptDelegate.PromptResponse,
) : BrowserEngineWebPromptResponse {
    val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
    private var completed = false

    override fun confirm(value: String?) {
        if (completed) return
        completed = true
        result.complete(if (isCurrent()) confirmAction(value) else dismissAction())
    }

    override fun dismiss() {
        if (completed) return
        completed = true
        result.complete(dismissAction())
    }
}
