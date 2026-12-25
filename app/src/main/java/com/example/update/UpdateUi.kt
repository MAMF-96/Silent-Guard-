package com.example.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.audio.EmergencyAudioRecordingController
import com.example.recording.RecordingSessionController
import com.example.recording.RecordingState
import kotlinx.coroutines.launch

/** Installing restarts the app, which would end a running capture. */
@Composable
private fun captureRunning(): Boolean {
    val video by RecordingSessionController.recordingState.collectAsState()
    val audio by EmergencyAudioRecordingController.isRecording.collectAsState()
    return audio || video is RecordingState.Active || video is RecordingState.Starting ||
        video is RecordingState.Stopping || video is RecordingState.Saving
}

/** Pop-up when an automatic check finds a newer version. "Later" hides it for that version. */
@Composable
fun UpdateAvailableDialog() {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsState()
    val available = (state as? UpdateState.Available)?.update ?: return
    var hidden by remember(available.versionCode) { mutableStateOf(AppUpdater.isDismissed(context, available)) }
    if (hidden) return
    val scope = rememberCoroutineScope()
    val busy = captureRunning()
    AlertDialog(
        onDismissRequest = { AppUpdater.dismiss(context, available); hidden = true },
        title = { Text(stringResource(R.string.update_available_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.update_available_body, available.versionName, BuildConfig.VERSION_NAME))
                if (busy) Text(stringResource(R.string.update_wait_recording), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    hidden = true
                    startUpdate(context, available, scope)
                },
                modifier = Modifier.testTag("update_now_button")
            ) { Text(stringResource(R.string.update_now)) }
        },
        dismissButton = {
            TextButton(onClick = { AppUpdater.dismiss(context, available); hidden = true }) {
                Text(stringResource(R.string.update_later))
            }
        }
    )
}

private fun startUpdate(
    context: android.content.Context,
    update: AvailableUpdate,
    scope: kotlinx.coroutines.CoroutineScope
) {
    if (!AppUpdater.canInstall(context)) {
        AppUpdater.openInstallPermissionSettings(context)
        return
    }
    scope.launch { AppUpdater.downloadAndInstall(context, update) }
}

/** Settings > About: current version, status, check now, automatic checks. */
@Composable
fun UpdatesPanel(
    switchRow: @Composable (title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by AppUpdater.state.collectAsState()
    val auto by AppUpdater.autoCheck.collectAsState()
    val busy = captureRunning()
    LaunchedEffect(Unit) { AppUpdater.loadSettings(context) }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.update_current, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium
        )
        val status = when (val s = state) {
            UpdateState.Idle -> null
            UpdateState.Checking -> stringResource(R.string.update_checking)
            UpdateState.UpToDate -> stringResource(R.string.update_up_to_date)
            is UpdateState.Available -> stringResource(R.string.update_ready, s.update.versionName)
            is UpdateState.Downloading -> stringResource(R.string.update_downloading, (s.progress * 100).toInt())
            is UpdateState.Installing -> stringResource(R.string.update_installing)
            is UpdateState.Failed -> stringResource(
                when (s.reason) {
                    FailReason.NETWORK -> R.string.update_failed_network
                    FailReason.DOWNLOAD -> R.string.update_failed_download
                    FailReason.SIGNATURE -> R.string.update_failed_signature
                    FailReason.INSTALL -> R.string.update_failed_install
                }
            )
        }
        status?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state is UpdateState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        }
        (state as? UpdateState.Downloading)?.let { s ->
            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
        }
        val available = (state as? UpdateState.Available)?.update
        if (available != null) {
            if (busy) Text(stringResource(R.string.update_wait_recording), color = MaterialTheme.colorScheme.error)
            Button(
                enabled = !busy,
                onClick = { startUpdate(context, available, scope) },
                modifier = Modifier.fillMaxWidth().testTag("update_install_button")
            ) { Text(stringResource(R.string.update_now)) }
        } else {
            val working = state is UpdateState.Checking || state is UpdateState.Downloading || state is UpdateState.Installing
            OutlinedButton(
                enabled = !working,
                onClick = { scope.launch { AppUpdater.check(context) } },
                modifier = Modifier.fillMaxWidth().testTag("update_check_button")
            ) { Text(stringResource(R.string.update_check_now)) }
        }
        switchRow(
            stringResource(R.string.update_auto_title),
            stringResource(R.string.update_auto_desc),
            auto
        ) { AppUpdater.setAutoCheck(context, it) }
    }
}
