package io.github.patschgoo.castapp.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.patschgoo.castapp.R
import io.github.patschgoo.castapp.party.Party

/** The casting card's "Party" chip: opens the party dialog; selected while guests can join. */
@Composable
fun PartyChip() {
    val info by Party.info.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val icon = @Composable { Icon(Icons.Rounded.Celebration, contentDescription = null, modifier = Modifier.size(18.dp)) }
    if (info == null) {
        AssistChip(onClick = { open = true }, label = { Text(stringResource(R.string.party_chip)) }, leadingIcon = icon)
    } else {
        FilterChip(selected = true, onClick = { open = true }, label = { Text(stringResource(R.string.party_chip_on)) }, leadingIcon = icon)
    }
    if (open) PartyDialog(onDismiss = { open = false })
    PartyLinkAsk()
}

/** R7 (4.11.0): a guest's link from an unknown site plays only after the host's OK. */
@Composable
private fun PartyLinkAsk() {
    val asks by Party.asks.collectAsStateWithLifecycle()
    val ask = asks.firstOrNull() ?: return
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.party_link_ask_title)) },
        text = { Text(stringResource(R.string.party_link_ask_text, ask.guest, ask.site)) },
        confirmButton = { TextButton(onClick = { Party.answerLink(ask.id, true) }) { Text(stringResource(R.string.party_link_allow)) } },
        dismissButton = { TextButton(onClick = { Party.answerLink(ask.id, false) }) { Text(stringResource(R.string.party_link_decline)) } },
    )
}

@Composable
private fun PartyDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val info by Party.info.collectAsStateWithLifecycle()
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.party_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val running = info
                if (running == null) {
                    Text(stringResource(R.string.party_explain))
                    if (failed) Text(stringResource(R.string.party_no_wifi), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(R.string.party_scan))
                    val qr = remember(running.url) { qrBitmap(running.url, 512) }
                    Image(
                        qr.asImageBitmap(),
                        contentDescription = stringResource(R.string.party_qr_description),
                        modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White)
                            .align(Alignment.CenterHorizontally),
                    )
                    Text(running.url, style = MaterialTheme.typography.bodySmall)
                    Row(
                        Modifier.fillMaxWidth().toggleable(running.allowControl, role = Role.Switch) { Party.setAllowControl(it) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.party_control_title))
                            Text(stringResource(R.string.party_control_summary), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = running.allowControl, onCheckedChange = null)
                    }
                    Text(stringResource(R.string.party_counts, running.guests, running.added), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (info == null) {
                TextButton(onClick = { failed = !Party.start(context) }) { Text(stringResource(R.string.party_start)) }
            } else {
                TextButton(onClick = { Party.stop() }) { Text(stringResource(R.string.party_stop)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

/** [text] as a black-on-white QR code, [size] pixels square. */
fun qrBitmap(text: String, size: Int): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val pixels = IntArray(size * size) { i -> if (matrix.get(i % size, i / size)) Color.BLACK else Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}
