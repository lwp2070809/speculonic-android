package de.lwp2070809.speculonic.ui.screens.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.playback.SleepTimerMode
import de.lwp2070809.speculonic.ui.components.WheelPicker
import de.lwp2070809.speculonic.util.FormatUtils

@Composable
fun SleepTimerOptionsView(
    currentMode: SleepTimerMode,
    lastMinutes: Int,
    lastSongCount: Int,
    isTimerRunning: Boolean = false,
    remainingMillis: Long = 0L,
    songsRemaining: Int = 0,
    showTimeDialog: Boolean? = null,
    onShowTimeDialogChange: ((Boolean) -> Unit)? = null,
    showSongsDialog: Boolean? = null,
    onShowSongsDialogChange: ((Boolean) -> Unit)? = null,
    onModeSelected: (SleepTimerMode, minutes: Int, songCount: Int) -> Unit,
    onCancelTimer: () -> Unit
) {
    var localShowTimeDialog by rememberSaveable { mutableStateOf(false) }
    var localShowSongsDialog by rememberSaveable { mutableStateOf(false) }
    val isTimeDialogVisible = showTimeDialog ?: localShowTimeDialog
    val setTimeDialogVisible: (Boolean) -> Unit = onShowTimeDialogChange ?: { localShowTimeDialog = it }
    val isSongsDialogVisible = showSongsDialog ?: localShowSongsDialog
    val setSongsDialogVisible: (Boolean) -> Unit = onShowSongsDialogChange ?: { localShowSongsDialog = it }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = stringResource(R.string.sleep_timer),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        // 倒计时选项行
        val timeLabel = if (isTimerRunning && currentMode == SleepTimerMode.TIME) {
            stringResource(R.string.after_time, FormatUtils.formatDuration(remainingMillis))
        } else {
            stringResource(R.string.after_time, FormatUtils.formatDuration(lastMinutes * 60 * 1000L))
        }
        SleepTimerOptionRow(
            label = timeLabel,
            selected = currentMode == SleepTimerMode.TIME,
            onClick = { setTimeDialogVisible(true) }
        )

        // 剩余歌曲数选项行
        val songsLabel = if (isTimerRunning && currentMode == SleepTimerMode.SONG_COUNT) {
            pluralStringResource(R.plurals.after_songs, songsRemaining, songsRemaining)
        } else {
            pluralStringResource(R.plurals.after_songs, lastSongCount, lastSongCount)
        }
        SleepTimerOptionRow(
            label = songsLabel,
            selected = currentMode == SleepTimerMode.SONG_COUNT,
            onClick = { setSongsDialogVisible(true) }
        )

        // 播放列表末尾选项行
        SleepTimerOptionRow(
            label = stringResource(R.string.end_of_playlist),
            selected = currentMode == SleepTimerMode.END_OF_PLAYLIST,
            onClick = { onModeSelected(SleepTimerMode.END_OF_PLAYLIST, 0, 0) }
        )

        if (currentMode != SleepTimerMode.OFF) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            ListItem(
                modifier = Modifier.clickable { onCancelTimer() }
            ) {
                Text(
                    text = stringResource(R.string.cancel_timer),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }

    if (isTimeDialogVisible) {
        val initialMinutes = remember(isTimeDialogVisible) {
            if (isTimerRunning && currentMode == SleepTimerMode.TIME && remainingMillis > 0) {
                ((remainingMillis + 59999L) / 60000L).toInt()
            } else {
                lastMinutes.coerceAtLeast(1)
            }
        }
        val initialHours = remember(initialMinutes) { (initialMinutes / 60).coerceIn(0, 23) }
        val initialMinutesOnly = remember(initialMinutes) { (initialMinutes % 60).coerceIn(0, 59) }

        SleepTimerTimePickerDialog(
            initialHours = initialHours,
            initialMinutes = initialMinutesOnly,
            onDismiss = { setTimeDialogVisible(false) },
            onConfirm = { minutes ->
                onModeSelected(SleepTimerMode.TIME, minutes, 0)
                setTimeDialogVisible(false)
            }
        )
    }

    if (isSongsDialogVisible) {
        val initialCount = remember(isSongsDialogVisible) {
            if (isTimerRunning && currentMode == SleepTimerMode.SONG_COUNT && songsRemaining > 0) {
                songsRemaining.coerceIn(1, 100)
            } else {
                lastSongCount.coerceIn(1, 100)
            }
        }

        SleepTimerSongsPickerDialog(
            initialSongCount = initialCount,
            onDismiss = { setSongsDialogVisible(false) },
            onConfirm = { count ->
                onModeSelected(SleepTimerMode.SONG_COUNT, 0, count)
                setSongsDialogVisible(false)
            }
        )
    }
}

@Composable
private fun SleepTimerOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SleepTimerPickerDialog(
    title: String,
    confirmEnabled: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                content = content
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = confirmEnabled) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun SleepTimerTimePickerDialog(
    initialHours: Int,
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (totalMinutes: Int) -> Unit
) {
    val hoursList = remember { (0..23).toList() }
    val minutesList = remember { (0..59).toList() }
    var selectedHours by rememberSaveable { mutableIntStateOf(initialHours.coerceIn(0, 23)) }
    var selectedMinutes by rememberSaveable { mutableIntStateOf(initialMinutes.coerceIn(0, 59)) }

    SleepTimerPickerDialog(
        title = stringResource(R.string.set_countdown),
        confirmEnabled = selectedHours > 0 || selectedMinutes > 0,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(selectedHours * 60 + selectedMinutes) }
    ) {
        WheelPicker(
            items = hoursList,
            initialSelectedIndex = selectedHours,
            isInfinite = true,
            formatLabel = { it.toString().padStart(2, '0') },
            modifier = Modifier.width(64.dp),
            onSelectedIndexChanged = { selectedHours = hoursList[it] }
        )
        Text(
            text = stringResource(R.string.unit_hours),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, end = 16.dp)
        )
        WheelPicker(
            items = minutesList,
            initialSelectedIndex = selectedMinutes,
            isInfinite = true,
            formatLabel = { it.toString().padStart(2, '0') },
            modifier = Modifier.width(64.dp),
            onSelectedIndexChanged = { selectedMinutes = minutesList[it] }
        )
        Text(
            text = stringResource(R.string.unit_minutes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

@Composable
private fun SleepTimerSongsPickerDialog(
    initialSongCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (count: Int) -> Unit
) {
    val songsList = remember { (1..100).toList() }
    val safeInitialIndex = (initialSongCount - 1).coerceIn(0, songsList.lastIndex)
    var selectedCount by rememberSaveable { mutableIntStateOf(songsList[safeInitialIndex]) }

    SleepTimerPickerDialog(
        title = stringResource(R.string.set_song_count),
        onDismiss = onDismiss,
        onConfirm = { onConfirm(selectedCount) }
    ) {
        WheelPicker(
            items = songsList,
            initialSelectedIndex = (selectedCount - 1).coerceIn(0, songsList.lastIndex),
            isInfinite = false,
            formatLabel = { it.toString() },
            modifier = Modifier.width(72.dp),
            onSelectedIndexChanged = { selectedCount = songsList[it] }
        )
        Text(
            text = stringResource(R.string.unit_songs),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
