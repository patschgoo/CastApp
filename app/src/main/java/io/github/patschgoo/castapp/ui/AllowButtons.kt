package io.github.patschgoo.castapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.patschgoo.castapp.R

/**
 * Allow / Allow always / Block for a phone's "may this device connect?" questions, one full-width
 * button per row like the update window (4.13.1): side by side, German labels ("Immer erlauben",
 * "Blockieren") squeezed and broke mid-word. Allow is filled and gets the focus, Block is last.
 */
@Composable
fun AllowAlwaysBlockButtons(focus: FocusRequester, onAllow: () -> Unit, onAllowAlways: () -> Unit, onBlock: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = onAllow, modifier = Modifier.fillMaxWidth().focusRequester(focus).focusRing()) {
            Text(stringResource(R.string.protect_allow), textAlign = TextAlign.Center)
        }
        OutlinedButton(onClick = onAllowAlways, modifier = Modifier.fillMaxWidth().focusRing()) {
            Text(stringResource(R.string.protect_allow_always), textAlign = TextAlign.Center)
        }
        TextButton(onClick = onBlock, modifier = Modifier.fillMaxWidth().focusRing()) {
            Text(stringResource(R.string.protect_block), textAlign = TextAlign.Center)
        }
    }
}
