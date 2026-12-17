package de.lwp2070809.speculonic.ui.screens.download

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.data.DownloadTaskInfo
import de.lwp2070809.speculonic.ui.components.EmptyStateView
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.composition.LocalDownloadController
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset
import de.lwp2070809.speculonic.ui.screens.settings.components.BindSettingsTopBar

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun DownloadManagerScreen(
    topBarState: TopBarState,
    isVisible: Boolean,
    viewModel: DownloadManagerViewModel
) {
    val title = stringResource(R.string.download_manager)
    BindSettingsTopBar(topBarState = topBarState, title = title)

    val downloadController = LocalDownloadController.current

    val allDownloads by viewModel.allDownloadsFlow.collectAsStateWithLifecycle()
    if (isVisible) {
        val lifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(lifecycleOwner, viewModel) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.requestProgressWhileVisible()
            }
        }
    }

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }

    val manualDownloads = remember(allDownloads) {
        sortDownloadTasks(allDownloads, isSilent = false)
    }

    val silentDownloads = remember(allDownloads) {
        sortDownloadTasks(allDownloads, isSilent = true)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            PrimaryTabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = Color.Transparent
            ) {
                Tab(
                    selected = selectedTabIndex == 0,
                    onClick = { selectedTabIndex = 0 },
                    text = { Text(stringResource(R.string.offline_downloads)) }
                )
                Tab(
                    selected = selectedTabIndex == 1,
                    onClick = { selectedTabIndex = 1 },
                    text = { Text(stringResource(R.string.silent_cache_tab)) }
                )
            }

            val currentTasks = if (selectedTabIndex == 0) manualDownloads else silentDownloads

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DownloadBatchActionButton(
                    icon = painterResource(R.drawable.ic_symbol_clear_all),
                    label = stringResource(R.string.clear_queue_keep_cache),
                    emphasize = true
                ) {
                    currentTasks
                        .filter { it.state != Download.STATE_DOWNLOADING }
                        .forEach { downloadController.cancelDownloadTaskOnly(it.task.request.id) }
                }
                DownloadBatchActionButton(
                    icon = painterResource(R.drawable.ic_symbol_pause),
                    label = stringResource(R.string.pause_all)
                ) {
                    currentTasks
                        .filter { it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_QUEUED }
                        .forEach { downloadController.pauseDownload(it.task.request.id) }
                }
                DownloadBatchActionButton(
                    icon = rememberVectorPainter(Icons.Default.PlayArrow),
                    label = stringResource(R.string.resume_all)
                ) {
                    currentTasks
                        .filter { it.state == Download.STATE_STOPPED }
                        .forEach { downloadController.resumeDownload(it.task.request.id) }
                }
            }

            if (currentTasks.isEmpty()) {
                EmptyStateView(
                    message = stringResource(R.string.no_download_tasks),
                    icon = painterResource(R.drawable.ic_symbol_download),
                    iconSize = 48.dp,
                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    messageStyle = MaterialTheme.typography.bodyMedium,
                    messageColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 340.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 16.dp,
                        bottom = 16.dp + LocalMiniPlayerBottomInset.current
                    )
                ) {
                    items(
                        items = currentTasks,
                        key = { it.task.request.id },
                        contentType = { "download_task" }
                    ) { info ->
                        DownloadTaskItem(
                            info = info,
                            onPauseClick = { downloadController.pauseDownload(info.task.request.id) },
                            onResumeClick = { downloadController.resumeDownload(info.task.request.id) },
                            onCancelClick = { downloadController.cancelDownloadTaskOnly(info.task.request.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.DownloadBatchActionButton(
    icon: Painter,
    label: String,
    emphasize: Boolean = false,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        colors = if (emphasize) {
            ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
        } else {
            ButtonDefaults.textButtonColors()
        },
        modifier = Modifier.weight(1f)
    ) {
        Icon(painter = icon, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private const val DOWNLOAD_PRIORITY_ACTIVE = 0
private const val DOWNLOAD_PRIORITY_QUEUED = 1
private const val DOWNLOAD_PRIORITY_INACTIVE = 2
private const val DOWNLOAD_PRIORITY_COMPLETED = 3
private const val DOWNLOAD_PRIORITY_OTHER = 4

@androidx.annotation.OptIn(UnstableApi::class)
internal fun downloadStatePriority(state: Int): Int = when (state) {
    Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> DOWNLOAD_PRIORITY_ACTIVE
    Download.STATE_QUEUED -> DOWNLOAD_PRIORITY_QUEUED
    Download.STATE_STOPPED, Download.STATE_FAILED, Download.STATE_REMOVING -> DOWNLOAD_PRIORITY_INACTIVE
    Download.STATE_COMPLETED -> DOWNLOAD_PRIORITY_COMPLETED
    else -> DOWNLOAD_PRIORITY_OTHER
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun sortDownloadTasks(
    downloads: List<DownloadTaskInfo>,
    isSilent: Boolean
): List<DownloadTaskInfo> {
    return downloads
        .asSequence()
        .withIndex()
        .filter { it.value.isSilent == isSilent }
        .sortedWith { a, b ->
            val priorityA = downloadStatePriority(a.value.state)
            val priorityB = downloadStatePriority(b.value.state)
            if (priorityA != priorityB) {
                return@sortedWith priorityA.compareTo(priorityB)
            }
            val infoA = a.value
            val infoB = b.value
            when (priorityA) {
                // 正在下载与排队任务按入队时间正序，与 Media3 实际调度顺序一致
                0, 1 -> {
                    val timeCmp = infoA.task.startTimeMs.compareTo(infoB.task.startTimeMs)
                    if (timeCmp != 0) timeCmp else a.index.compareTo(b.index)
                }
                // 暂停、失败与已完成任务按最近更新时间倒序，方便查看刚结束或操作过的任务
                else -> {
                    val timeCmp = infoB.task.updateTimeMs.compareTo(infoA.task.updateTimeMs)
                    if (timeCmp != 0) timeCmp else b.index.compareTo(a.index)
                }
            }
        }
        .map { it.value }
        .toList()
}
