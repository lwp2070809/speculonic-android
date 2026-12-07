package de.lwp2070809.speculonic.ui.screens.details

import de.lwp2070809.speculonic.data.DownloadTracker
import de.lwp2070809.speculonic.data.PreferencesManager
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal fun CoroutineScope.observeSongListDependencies(
    preferencesManager: PreferencesManager,
    downloadTracker: DownloadTracker,
    onTranscodeChanged: (Boolean) -> Unit,
    onActiveDownloadsChanged: (Set<String>) -> Unit,
    onDownloadedIdsChanged: (Set<String>) -> Unit
) {
    launch { preferencesManager.transcodeIncompatibleFormats.collectLatest(onTranscodeChanged) }
    launch { downloadTracker.activeDownloadIds.collectLatest(onActiveDownloadsChanged) }
    launch { downloadTracker.downloadedSongIds.collectLatest(onDownloadedIdsChanged) }
}

internal fun CoroutineScope.launchStarSong(
    tag: String,
    repository: SubsonicRepository,
    songId: String,
    star: Boolean
) {
    launch {
        try {
            repository.starSong(songId, star)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogManager.e("$tag: toggleStarSong failed", e)
        }
    }
}
