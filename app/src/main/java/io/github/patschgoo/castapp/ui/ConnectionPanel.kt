package io.github.patschgoo.castapp.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.patschgoo.castapp.BuildConfig
import io.github.patschgoo.castapp.R
import io.github.patschgoo.castapp.service.CastState
import io.github.patschgoo.castapp.settings.CastSettings
import io.github.patschgoo.castapp.support.CastJournal
import io.github.patschgoo.castapp.support.LiveStats
import kotlinx.coroutines.delay

/** The phone's Wi-Fi as Android reports it; null when not on Wi-Fi. */
private data class WifiNow(val rssi: Int, val linkMbps: Int, val band: String)

@Suppress("DEPRECATION")
private fun wifiNow(context: Context): WifiNow? = try {
    val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    val info = wm?.connectionInfo
    if (info == null || info.networkId == -1 && info.linkSpeed <= 0) {
        null
    } else {
        val f = info.frequency
        WifiNow(info.rssi, info.linkSpeed, if (f >= 5900) "6 GHz" else if (f >= 4900) "5 GHz" else if (f > 0) "2.4 GHz" else "?")
    }
} catch (_: Exception) {
    null
}

/**
 * "Connection" on the casting card while mirroring: live numbers (how far behind the TV is, what is sent,
 * skipped and caught up, the phone's Wi-Fi) and Copy, which puts a text report of the last minute on the clipboard.
 */
@Composable
fun ConnectionDialog(state: CastState.Active, settings: CastSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var stats by remember { mutableStateOf(LiveStats.current()) }
    var wifi by remember { mutableStateOf(wifiNow(context)) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            stats = LiveStats.current()
            wifi = wifiNow(context)
            delay(1000)
        }
    }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2500)
            copied = false
        }
    }
    val s = stats
    val last = s.last
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.conn_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!s.running) {
                    Text(stringResource(R.string.conn_not_running))
                    return@Column
                }
                val behind = when {
                    last?.lagS != null -> stringResource(R.string.conn_behind_value, String.format(locale, "%.1f", last.lagS))
                    s.lagS == null && s.seconds < 15 -> stringResource(R.string.conn_behind_waiting)
                    s.lagS == null -> stringResource(R.string.conn_behind_unknown)
                    else -> stringResource(R.string.conn_behind_value, String.format(locale, "%.1f", s.lagS))
                }
                Stat(stringResource(R.string.conn_behind), behind, big = true)
                if (last != null) {
                    Stat(stringResource(R.string.conn_sending), stringResource(R.string.conn_sending_value, last.sentKbps, last.targetKbps))
                    if (s.video.isNotEmpty()) Stat(stringResource(R.string.conn_picture), stringResource(R.string.conn_picture_value, s.video, last.fps))
                    Stat(stringResource(R.string.conn_backlog), stringResource(R.string.conn_backlog_value, last.backlogMs))
                }
                Stat(stringResource(R.string.conn_fixes), stringResource(R.string.conn_fixes_value, s.drops, s.catchUps, s.restarts))
                val w = wifi
                Stat(
                    stringResource(R.string.conn_wifi),
                    if (w == null) stringResource(R.string.conn_wifi_unknown) else stringResource(R.string.conn_wifi_value, w.rssi, w.linkMbps, w.band),
                )
                if (s.playerRes != 0) Stat(stringResource(R.string.conn_player), stringResource(s.playerRes, s.playerArg))
                Text(stringResource(R.string.conn_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                enabled = s.running || s.last != null,
                onClick = {
                    val text = LiveStats.report(reportHeader(state, settings, wifi), CastJournal.lines())
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("CastApp connection test", text))
                    copied = true
                },
            ) { Text(stringResource(if (copied) R.string.conn_copied else R.string.conn_copy)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.conn_close)) } },
    )
}

@Composable
private fun Stat(label: String, value: String, big: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            value,
            style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (big) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1.3f),
        )
    }
}

/** English lines for the copied report: app, phone, TV, settings and Wi-Fi (no addresses). */
private fun reportHeader(state: CastState.Active, settings: CastSettings, wifi: WifiNow?): List<String> = listOf(
    "CastApp ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
    "TV: ${state.device.kind}" + (state.device.model?.let { ", $it" } ?: "") + if (state.device.isCastAppTv) ", CastApp TV" else "",
    "Settings: ${settings.resolution.short} ${settings.fps} fps, bitrate ${if (settings.bitrateMbps == 0) "auto" else "${settings.bitrateMbps} Mbit/s"}, " +
        "mode ${settings.streamMode}, codec ${settings.videoCodec}, adaptive ${settings.adaptiveQuality}, lower delay ${settings.lowDelay}",
    "Phone Wi-Fi: " + (wifi?.let { "${it.rssi} dBm, link ${it.linkMbps} Mbit/s, ${it.band}" } ?: "not on Wi-Fi"),
)
