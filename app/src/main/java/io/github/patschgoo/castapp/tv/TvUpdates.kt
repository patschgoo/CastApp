package io.github.patschgoo.castapp.tv

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.patschgoo.castapp.BuildConfig
import io.github.patschgoo.castapp.R
import io.github.patschgoo.castapp.support.UpdateUi
import io.github.patschgoo.castapp.support.Updates

/** The home row's short answer: the installed version, or the newer one the last check found. */
@Composable
internal fun tvUpdateValue(): String {
    val found = Updates.found(LocalContext.current).collectAsStateWithLifecycle().value
    return if (found != null) stringResource(R.string.tv_update_new, found)
    else stringResource(R.string.tv_version, BuildConfig.VERSION_NAME)
}

/**
 * "Check for updates" on CastApp TV, made for the remote: the same check and download as the
 * phone's Settings, shown as a [TvPanel] instead of a dialog. It only checks when the user asks.
 */
@Composable
internal fun TvUpdatePanel(onClose: () -> Unit) {
    val context = LocalContext.current
    val state by Updates.ui.collectAsStateWithLifecycle()
    fun close() {
        // A running download keeps going; Android's installer opens when it is done.
        if (state !is UpdateUi.Downloading) Updates.dismiss()
        onClose()
    }
    TvPanel(stringResource(R.string.check_updates_title), ::close, width = 560.dp) { first ->
        val body = tvText(TvSize.body)
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        when (val s = state) {
            null, UpdateUi.Checking -> {
                Text(stringResource(R.string.update_checking), style = body)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
            }
            is UpdateUi.UpToDate -> {
                Text(stringResource(R.string.update_uptodate_title), style = tvText(TvSize.label))
                Text(stringResource(R.string.update_uptodate_text, s.version), style = body, color = muted)
                TvButton(stringResource(R.string.tv_update_again), primary = true, modifier = Modifier.focusRequester(first)) { Updates.checkNow(context) }
            }
            UpdateUi.NoRelease -> {
                Text(stringResource(R.string.update_norelease_title), style = tvText(TvSize.label))
                Text(stringResource(R.string.tv_update_norelease), style = body, color = muted)
                TvButton(stringResource(R.string.tv_update_again), primary = true, modifier = Modifier.focusRequester(first)) { Updates.checkNow(context) }
            }
            is UpdateUi.Failed -> {
                Text(stringResource(R.string.update_failed_title), style = tvText(TvSize.label))
                Text(s.reason, style = body, color = muted)
                TvButton(stringResource(R.string.tv_update_again), primary = true, modifier = Modifier.focusRequester(first)) { Updates.checkNow(context) }
            }
            is UpdateUi.Available -> {
                Text(stringResource(R.string.update_title_available, s.release.version), style = tvText(TvSize.label))
                Text(stringResource(R.string.update_current, BuildConfig.VERSION_NAME), style = tvText(TvSize.small), color = muted)
                Text(s.release.notes.ifEmpty { stringResource(R.string.update_no_notes) }, style = tvText(TvSize.value))
                if (s.release.apkUrl != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 8.dp)) {
                        TvButton(stringResource(R.string.update_install), primary = true, modifier = Modifier.focusRequester(first)) {
                            Updates.downloadAndInstall(context, s.release)
                        }
                        TvButton(stringResource(R.string.update_later)) { close() }
                    }
                    Text(stringResource(R.string.tv_update_keeps_running), style = tvText(TvSize.small), color = muted)
                    Text(stringResource(R.string.update_checks_line), style = tvText(TvSize.small), color = muted)
                } else {
                    Text(stringResource(R.string.tv_update_no_apk), style = body, color = MaterialTheme.colorScheme.error)
                }
            }
            is UpdateUi.Downloading -> {
                Text(stringResource(R.string.update_downloading, s.release.version), style = body)
                if (s.total > 0) {
                    LinearProgressIndicator(progress = { (s.done.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                }
                Text(stringResource(R.string.tv_update_installer), style = tvText(TvSize.small), color = muted)
            }
            is UpdateUi.NeedsInstallPermission -> {
                Text(stringResource(R.string.update_permission_title), style = tvText(TvSize.label))
                Text(stringResource(R.string.tv_update_permission), style = body, color = muted)
                TvButton(stringResource(R.string.update_open_settings), primary = true, modifier = Modifier.focusRequester(first)) {
                    if (!Updates.openInstallPermission(context)) {
                        Toast.makeText(context, R.string.tv_update_permission, Toast.LENGTH_LONG).show()
                    }
                    // Back from the settings, the user starts the download again.
                    Updates.checkNow(context)
                }
            }
        }
        // 4.13.0: updates by themselves (on by default); Android 11 TVs still ask once when CastApp TV opens
        var auto by remember { mutableStateOf(Updates.autoInstallOn(context)) }
        TvButton(
            stringResource(R.string.tv_auto_install) + ": " + stringResource(if (auto) R.string.tv_auto_install_on else R.string.tv_auto_install_off),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            auto = !auto
            if (auto) io.github.patschgoo.castapp.support.SupportPrefs.of(context).edit()
                .putBoolean(io.github.patschgoo.castapp.support.SupportPrefs.AUTO_UPDATE_CHECK, true).apply()
            Updates.setAutoInstall(context, auto)
        }
        Text(
            stringResource(if (io.github.patschgoo.castapp.support.SelfInstall.silentPossible()) R.string.auto_install_summary else R.string.auto_install_summary_old),
            style = tvText(TvSize.small), color = muted,
        )
        // 4.16.0: Android doesn't let CastApp install apps yet: said here instead of an update that never comes
        var mayInstall by remember { mutableStateOf(Updates.mayInstall(context)) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { mayInstall = Updates.mayInstall(context) }
        if (auto && !mayInstall && state !is UpdateUi.NeedsInstallPermission) {
            Text(stringResource(R.string.auto_install_blocked), style = tvText(TvSize.small), color = MaterialTheme.colorScheme.error)
            TvButton(stringResource(R.string.auto_install_allow)) {
                if (!Updates.openInstallPermission(context)) {
                    Toast.makeText(context, R.string.tv_update_permission, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
