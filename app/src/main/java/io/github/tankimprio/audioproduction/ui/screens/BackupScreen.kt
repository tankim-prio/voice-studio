package io.github.tankimprio.audioproduction.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.BackupManager
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.ConfirmDeleteDialog
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.WorkProgress
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme

/**
 * Backup and restore (blueprint step 7): all projects, recordings and edits in one ZIP file the user keeps
 * wherever they like. Restoring replaces what is in the app, so it is confirmed first and finished by a restart.
 */
@Composable
fun BackupScreen() {
    val container = LocalAppContainer.current
    val backup = container.backup
    val context = LocalContext.current
    val status by backup.status.collectAsStateWithLifecycle()
    val sessionState by container.session.state.collectAsStateWithLifecycle()
    var confirmRestore by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { backup.clear() }

    val working = status is BackupManager.Status.Working
    // Never while a take is being recorded or saved, or a file is being exported.
    val canStart = !working && !sessionState.busy && !container.exporter.busy && status != BackupManager.Status.RestoreReady

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) backup.backup(uri)
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) backup.restore(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StudioCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.backup_make_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.backup_make_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            ActionButton(
                text = stringResource(R.string.backup_make),
                onClick = { saveLauncher.launch(BackupManager.fileName()) },
                enabled = canStart,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        StudioCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.backup_restore_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.backup_restore_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            QuietButton(
                text = stringResource(R.string.backup_restore),
                icon = StudioIcons.History,
                onClick = { confirmRestore = true },
                enabled = canStart,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        BackupStatus(status, onCancel = backup::cancel, onRestart = { restartApp(context) })

        Text(
            stringResource(R.string.backup_keep_safe),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (confirmRestore) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.backup_restore_confirm_title),
            message = stringResource(R.string.backup_restore_confirm_body),
            onConfirm = {
                confirmRestore = false
                openLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            },
            onDismiss = { confirmRestore = false },
            confirmText = stringResource(R.string.backup_restore_confirm),
        )
    }
}

@Composable
private fun BackupStatus(status: BackupManager.Status?, onCancel: () -> Unit, onRestart: () -> Unit) {
    when (status) {
        null -> Unit
        is BackupManager.Status.Working -> StudioCard(Modifier.fillMaxWidth()) {
            WorkProgress(stringResource(R.string.backup_working), status.fraction)
            QuietButton(stringResource(R.string.action_cancel), onCancel, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        BackupManager.Status.BackupDone -> StatusLine(stringResource(R.string.backup_done), ok = true)
        BackupManager.Status.RestoreReady -> StudioCard(Modifier.fillMaxWidth()) {
            StatusLine(stringResource(R.string.backup_restore_ready), ok = true)
            ActionButton(
                text = stringResource(R.string.backup_restart),
                onClick = onRestart,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
        BackupManager.Status.Failed -> StatusLine(stringResource(R.string.backup_failed), ok = false)
        BackupManager.Status.NotABackup -> StatusLine(stringResource(R.string.backup_not_a_backup), ok = false)
        BackupManager.Status.TooNew -> StatusLine(stringResource(R.string.backup_too_new), ok = false)
        BackupManager.Status.NoSpace -> StatusLine(stringResource(R.string.backup_no_space), ok = false)
    }
}

/** A result in words with a matching icon, never colour alone. */
@Composable
private fun StatusLine(text: String, ok: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Icon(
            if (ok) StudioIcons.Check else StudioIcons.Warning,
            contentDescription = null,
            tint = if (ok) StudioTheme.colors.successText else StudioTheme.colors.dangerText,
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (ok) MaterialTheme.colorScheme.onSurface else StudioTheme.colors.dangerText,
        )
    }
}

/** Starts the app again in a fresh process, which swaps in the restored backup before anything else runs. */
private fun restartApp(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    val restart = Intent.makeRestartActivityTask(launch.component)
    context.startActivity(restart)
    Runtime.getRuntime().exit(0)
}
