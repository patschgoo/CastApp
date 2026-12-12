package io.github.patschgoo.castapp.screenshots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.patschgoo.castapp.R
import io.github.patschgoo.castapp.ui.AllowAlwaysBlockButtons
import io.github.patschgoo.castapp.ui.WholeWordsFitText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 4.14.0: the tab rows whose labels used to split mid-word ("Anm|eldun|g", "Erinner|ungen",
 * "Wind|ows"), built like their screens (add a play list, recordings, add a network source) in
 * the width of a dialog, so the words-broken check of [Audit] sees them in German with a large font.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class FitScreenshots(private val variant: Variant) {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun tabs() = compose.shoot(variant, File(Shots.outDir, "fit_tabs/${variant.name}.png")) {
        Surface(color = MaterialTheme.colorScheme.background) {
            // A dialog's text area on a phone: about 280 dp wide.
            Column(Modifier.padding(horizontal = 40.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Tabs(listOf(stringResource(R.string.tvc_tab_link), stringResource(R.string.tvc_tab_file), stringResource(R.string.tvc_tab_login)), 2)
                Tabs(listOf(stringResource(R.string.iptvx_tab_recordings, 12), stringResource(R.string.iptvx_tab_reminders, 3)), 1)
                Tabs(listOf(stringResource(R.string.net_kind_smb), stringResource(R.string.net_kind_webdav)), 0)
            }
        }
    }

    /** The phone's "may this device cast here?" question (ReceiverPrompt, MultiPrompt): stacked buttons. */
    @Test fun askDialog() = compose.shoot(variant, File(Shots.outDir, "fit_ask/${variant.name}.png")) {
        val focus = remember { FocusRequester() }
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.protect_prompt_title, "Pixel 9 Pro XL")) },
            text = { Text(stringResource(R.string.protect_prompt_text_phone, "192.0.2.24"), style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { AllowAlwaysBlockButtons(focus, onAllow = {}, onAllowAlways = {}, onBlock = {}) },
        )
    }

    @androidx.compose.runtime.Composable
    private fun Tabs(labels: List<String>, picked: Int) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = i == picked,
                    onClick = {},
                    shape = SegmentedButtonDefaults.itemShape(i, labels.size),
                    icon = {},
                ) { WholeWordsFitText(label, textAlign = TextAlign.Center) }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = Variant.parameters()
    }
}
