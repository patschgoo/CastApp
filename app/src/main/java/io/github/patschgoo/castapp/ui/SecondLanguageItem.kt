package io.github.patschgoo.castapp.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.patschgoo.castapp.R
import io.github.patschgoo.castapp.subtitles.Sidecars
import java.util.Locale

/** The languages offered for the second subtitles: the subtitle languages first, then common ones. */
internal fun secondLanguageChoices(preferred: List<String>): List<String> =
    (preferred + listOf("en", "de", "ja", "fr", "es", "it", "pt", "nl", "pl", "ru", "tr", "ko", "zh")).filter { it.isNotBlank() }.distinct()

/** Settings → Subtitles → Second language: shown at the top next to the subtitles picked. */
@Composable
fun SecondLanguageItem(current: String, onChange: (String) -> Unit) {
    val display = LocalConfiguration.current.locales[0]
    fun name(code: String) = Locale.forLanguageTag(code).getDisplayLanguage(display).replaceFirstChar { it.titlecase(display) }.ifBlank { code }
    var open by remember { mutableStateOf(false) }
    val off = stringResource(R.string.set_second_lang_off)
    ListItem(
        onClick = { open = true },
        supportingContent = { Text((if (current.isBlank()) off else name(current)) + "\n" + stringResource(R.string.set_second_lang_hint)) },
    ) { Text(stringResource(R.string.set_second_lang_title)) }
    if (!open) return
    val options = listOf("") + secondLanguageChoices(remember { Sidecars.preferredLanguages() })
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.set_second_lang_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                for (code in options) {
                    val selected = code == current
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton) {
                            onChange(code)
                            open = false
                        }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(if (code.isBlank()) off else name(code), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.close)) } },
    )
}
