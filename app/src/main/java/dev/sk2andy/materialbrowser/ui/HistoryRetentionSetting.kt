package dev.sk2andy.materialbrowser.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.data.HistoryRetentionRules
import dev.sk2andy.materialbrowser.shared.ui.settings.settingsSearchTarget

@Composable
internal fun HistoryRetentionSetting(days: Int, onChanged: (Int) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var pendingDays by rememberSaveable { mutableStateOf<Int?>(null) }
    val title = stringResource(R.string.history_retention_title)
    Box {
        SettingsChoice(
            title = title,
            value = retentionLabel(days),
            expanded = expanded,
            onClick = { expanded = true },
            modifier = Modifier.testTag("history_retention").settingsSearchTarget(title),
            inPreferenceGroup = true,
        )
        SettingsDropdown(expanded = expanded, onDismissRequest = { expanded = false }) {
            HistoryRetentionRules.allowedDays.forEach { option ->
                SettingsDropdownItem(
                    label = retentionLabel(option),
                    selected = option == days,
                    onClick = {
                        expanded = false
                        if (days != option) {
                            if (option == 0 || (days > 0 && option > days)) onChanged(option)
                            else pendingDays = option
                        }
                    },
                )
            }
        }
    }
    pendingDays?.let { option ->
        AlertDialog(
            onDismissRequest = { pendingDays = null },
            title = { Text(title) },
            text = { Text(stringResource(R.string.history_retention_confirmation, retentionLabel(option))) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDays = null
                    onChanged(option)
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDays = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun retentionLabel(days: Int): String =
    if (days == 0) stringResource(R.string.tab_lifetime_never)
    else pluralStringResource(R.plurals.tab_lifetime_days, days, days)
