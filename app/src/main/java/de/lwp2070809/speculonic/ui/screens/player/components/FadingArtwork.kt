package de.lwp2070809.speculonic.ui.screens.player.components

import android.net.Uri
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.data.PlayerBackgroundMode
import de.lwp2070809.speculonic.ui.composition.CoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import kotlinx.coroutines.delay

private const val BLUR_BACKGROUND_DEBOUNCE_MS = 150L

private val ArtworkCardShape = RoundedCornerShape(24.dp)

@Composable
fun SquareArtworkCard(
    artworkId: String?,
    artworkUri: Uri?,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    transitionProgressProvider: (() -> Float)? = null,
    onClick: (() -> Unit)? = null
) {
    val scrimColor = MaterialTheme.colorScheme.scrim
    val ambientColor = remember(scrimColor) { scrimColor.copy(alpha = 0.3f) }
    val spotColor = remember(scrimColor) { scrimColor.copy(alpha = 0.5f) }
    val playPauseProgressState = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "ArtworkPlayPauseScale"
    )

    Box(
        modifier = modifier
            .layout { measurable, constraints ->
                val side = minOf(constraints.maxWidth, constraints.maxHeight)
                val placeable = measurable.measure(Constraints.fixed(side, side))
                layout(side, side) { placeable.placeRelative(0, 0) }
            }
            .graphicsLayer {
                val playProgress = playPauseProgressState.value
                val transitionProgress = transitionProgressProvider?.invoke()?.coerceIn(0f, 1f) ?: 1f
                val playScale = 0.92f + 0.08f * playProgress
                val transitionScale = 0.92f + 0.08f * transitionProgress
                val scale = playScale * transitionScale
                alpha = transitionProgress
                scaleX = scale
                scaleY = scale
                shadowElevation = ((6f + 12f * playProgress) * transitionProgress).coerceAtLeast(0f).dp.toPx()
                shape = ArtworkCardShape
                clip = true
                ambientShadowColor = ambientColor
                spotShadowColor = spotColor
            }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        ArtworkView(artworkId = artworkId, artworkUri = artworkUri)
    }
}

@Composable
fun ArtworkView(
    artworkId: String?,
    artworkUri: Uri?,
    coverRequester: CoverArtRequester = LocalCoverArtRequester.current
) {
    if (artworkUri != null || artworkId != null) {
        val context = LocalContext.current
        val requestModel = remember(artworkId, artworkUri, coverRequester, context) {
            coverRequester.buildCoverArtRequest(
                id = artworkId,
                context = context,
                preferLocal = true,
                crossfade = false,
                fallbackUri = artworkUri
            )
        }

        DualSlotCrossfadeImage(
            requestModel = requestModel,
            durationMillis = 500,
            maxAlpha = 1f,
            animateTransitions = true,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_symbol_music_note),
                contentDescription = null,
                modifier = Modifier.size(120.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
fun PlayerBlurBackground(
    artworkId: String?,
    artworkUri: Uri?,
    playerBackgroundMode: PlayerBackgroundMode,
    modifier: Modifier = Modifier
) {
    if (playerBackgroundMode != PlayerBackgroundMode.GAUSSIAN_BLUR) return

    val coverRequester = LocalCoverArtRequester.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var debouncedArtworkId by remember { mutableStateOf(artworkId) }
    var debouncedArtworkUri by remember { mutableStateOf(artworkUri) }

    LaunchedEffect(artworkId, artworkUri) {
        delay(BLUR_BACKGROUND_DEBOUNCE_MS)
        debouncedArtworkId = artworkId
        debouncedArtworkUri = artworkUri
    }

    val requestModel = remember(debouncedArtworkId, debouncedArtworkUri, coverRequester, context) {
        if (debouncedArtworkId == null && debouncedArtworkUri == null) {
            null
        } else {
            coverRequester.buildCoverArtRequest(
                id = debouncedArtworkId,
                context = context,
                preferLocal = true,
                size = 300,
                crossfade = false,
                fallbackUri = debouncedArtworkUri
            )
        }
    }

    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val isAppVisible = lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    DualSlotCrossfadeImage(
        requestModel = requestModel,
        durationMillis = 800,
        maxAlpha = 0.5f,
        animateTransitions = isAppVisible,
        contentScale = ContentScale.Crop,
        modifier = modifier.fillMaxSize(),
        imageModifier = Modifier.blur(50.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    )
}

private data class ArtworkSlot(
    val model: Any? = null,
    val ready: Boolean = false,
    val failed: Boolean = false,
    val attempt: Int = 0
)

private data class ArtworkCrossfadeState(
    val slots: List<ArtworkSlot> = listOf(ArtworkSlot(), ArtworkSlot()),
    val displayedSlot: Int = 0,
    val targetSlot: Int = 0,
    val hasDisplayedInitialArtwork: Boolean = false
) {
    val isReadyToDisplay: Boolean
        get() = targetSlot != -1 && slots[displayedSlot].ready

    private fun updateSlot(index: Int, transform: (ArtworkSlot) -> ArtworkSlot): List<ArtworkSlot> =
        slots.mapIndexed { i, slot -> if (i == index) transform(slot) else slot }

    fun onRequestChanged(requestModel: Any?): ArtworkCrossfadeState {
        if (requestModel == null) return copy(targetSlot = -1)
        val matchedIndex = slots.indexOfFirst { it.model == requestModel }
        if (matchedIndex != -1) {
            val matched = slots[matchedIndex]
            return copy(
                targetSlot = matchedIndex,
                displayedSlot = if (matched.ready) matchedIndex else displayedSlot,
                slots = if (matched.failed) {
                    updateSlot(matchedIndex) { it.copy(failed = false, attempt = it.attempt + 1) }
                } else {
                    slots
                }
            )
        }
        val nextSlot = if (displayedSlot == 0 && slots[0].model != null) 1 else 0
        return copy(
            targetSlot = nextSlot,
            slots = updateSlot(nextSlot) { it.copy(model = requestModel, ready = false, failed = false) }
        )
    }

    fun onSlotResult(slotIndex: Int, model: Any?, success: Boolean): ArtworkCrossfadeState {
        if (slots[slotIndex].model != model) return this
        return copy(
            slots = updateSlot(slotIndex) { it.copy(ready = success, failed = !success) },
            displayedSlot = if (targetSlot == slotIndex) slotIndex else displayedSlot
        )
    }

    fun onInitialArtworkCommitted(): ArtworkCrossfadeState =
        if (!hasDisplayedInitialArtwork && isReadyToDisplay) copy(hasDisplayedInitialArtwork = true) else this
}

/**
 * 共享双槽位封面交叉淡入淡出组件（收敛 P1-09 与 P3-02）：
 * 先将候选槽位的就绪状态置 false 再换模型，完全依托 displayedSlot 与 animateFloatAsState 驱动淡入淡出，
 * 并通过 attempt 在失败后切回同一模型时强制触发重载、首帧就绪时跳过淡入延迟。
 */
@Composable
private fun DualSlotCrossfadeImage(
    requestModel: Any?,
    durationMillis: Int,
    maxAlpha: Float,
    animateTransitions: Boolean,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
    imageModifier: Modifier = Modifier
) {
    var state by remember { mutableStateOf(ArtworkCrossfadeState()) }

    LaunchedEffect(requestModel) { state = state.onRequestChanged(requestModel) }
    LaunchedEffect(state.isReadyToDisplay) {
        if (state.isReadyToDisplay) state = state.onInitialArtworkCommitted()
    }

    val animSpec = if (animateTransitions && state.hasDisplayedInitialArtwork) {
        tween<Float>(durationMillis = durationMillis, easing = EaseInOut)
    } else {
        snap()
    }

    Box(modifier = modifier) {
        state.slots.forEachIndexed { index, slot ->
            val alpha = animateFloatAsState(
                targetValue = if (state.targetSlot != -1 && state.displayedSlot == index && slot.ready) maxAlpha else 0f,
                animationSpec = animSpec,
                label = "crossfadeAlpha$index"
            )
            ArtworkSlotImage(
                model = slot.model,
                attempt = slot.attempt,
                alpha = alpha,
                contentScale = contentScale,
                modifier = imageModifier,
                onResult = { model, success -> state = state.onSlotResult(index, model, success) }
            )
        }
    }
}

@Composable
private fun ArtworkSlotImage(
    model: Any?,
    attempt: Int,
    alpha: State<Float>,
    contentScale: ContentScale,
    modifier: Modifier,
    onResult: (model: Any, success: Boolean) -> Unit
) {
    if (model == null) return
    key(attempt) {
        AsyncImage(
            model = model,
            contentDescription = null,
            onSuccess = { onResult(model, true) },
            onError = { onResult(model, false) },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha.value }
                .then(modifier),
            contentScale = contentScale
        )
    }
}
