package com.zachgrosser.barkeep

import androidx.compose.runtime.Composable
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.textentry.LightTextEditResult

data class Choice(val value: String, val title: String = value, val detail: String = "")

class ChoiceViewModel : LightViewModel<String>()

// A list to pick from. Goes back with the value picked or typed, or "" to clear it.
class ChoiceScreen(
    sealedActivity: SealedLightActivity,
    private val title: String,
    private val choices: List<Choice>,
    private val current: String = "",
    private val canType: Boolean = false,
    private val canClear: Boolean = false,
) : LightScreen<String, ChoiceViewModel>(sealedActivity) {

    override val viewModelClass: Class<ChoiceViewModel>
        get() = ChoiceViewModel::class.java

    override fun createViewModel() = ChoiceViewModel()

    @Composable
    override fun Content() {
        BarTheme {
            ChoiceContent(
                title = title,
                choices = choices,
                current = current,
                onPick = { goBack(it) },
                onType = if (canType) ::type else null,
                onClear = if (canClear && current.isNotEmpty()) ({ goBack("") }) else null,
                onBack = { goBack() },
            )
        }
    }

    private fun type() {
        editText(title = title, text = "", singleLine = true, submitLabel = "SAVE") { result ->
            if (result is LightTextEditResult.Submitted && result.text.isNotBlank()) {
                viewModel.afterEdit { goBack(result.text.trim()) }
            }
        }
    }
}

@Composable
internal fun ChoiceContent(
    title: String,
    choices: List<Choice>,
    current: String,
    onPick: (String) -> Unit,
    onType: (() -> Unit)?,
    onClear: (() -> Unit)?,
    onBack: () -> Unit,
) {
    BarPage(title = title, onBack = onBack) {
        choices.forEach { choice ->
            val now = if (choice.value == current) "now" else ""
            ListRow(
                title = choice.title,
                detail = listOf(choice.detail, now).filter { it.isNotEmpty() }.joinToString(" · "),
                onClick = { onPick(choice.value) },
            )
        }
        onType?.let { ListRow(title = "Something else", detail = "Type it", onClick = it) }
        onClear?.let { ActionRow("Clear", it) }
    }
}

// Picks how a list is shown: which part of it, and in what order.
sealed interface Shown<out V, out S> {
    data class View<V>(val view: V) : Shown<V, Nothing>
    data class Sort<S>(val sort: S) : Shown<Nothing, S>
}
