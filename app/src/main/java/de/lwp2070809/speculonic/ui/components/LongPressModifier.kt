package de.lwp2070809.speculonic.ui.components

import android.view.ViewConfiguration
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.PressGestureScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.onLongClick
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 仅注册长按手势、延迟水波纹与长按无障碍语义，避免无短按行为时轻触闪现空水波纹或暴露无效 OnClick 语义。
 */
fun Modifier.longPressAction(
    longClickLabel: String?,
    enabled: Boolean = true,
    onLongPress: () -> Unit
): Modifier = if (enabled) {
    then(LongPressActionElement(longClickLabel = longClickLabel, onLongPress = onLongPress))
} else {
    this
}

private data class LongPressActionElement(
    val longClickLabel: String?,
    val onLongPress: () -> Unit
) : ModifierNodeElement<LongPressActionNode>() {
    override fun create() = LongPressActionNode(longClickLabel, onLongPress)

    override fun update(node: LongPressActionNode) {
        node.update(longClickLabel, onLongPress)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "longPressAction"
        properties["longClickLabel"] = longClickLabel
    }
}

private class LongPressActionNode(
    private var longClickLabel: String?,
    private var onLongPress: () -> Unit
) : DelegatingNode(),
    SemanticsModifierNode,
    CompositionLocalConsumerModifierNode,
    ObserverModifierNode {
    override val shouldMergeDescendantSemantics: Boolean = true

    private val interactionSource = MutableInteractionSource()
    private var indicationNode: DelegatableNode? = null
    private var currentIndicationFactory: IndicationNodeFactory? = null

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                detectTapGestures(
                    onPress = { offset -> handleDelayedPress(offset) },
                    onLongPress = {
                        currentValueOf(LocalHapticFeedback).performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    }
                )
            }
        )
    }

    // 延迟到系统点击超时后再发射水波纹，避免滚动列表或轻触不可短按条目时闪现水波纹
    private suspend fun PressGestureScope.handleDelayedPress(offset: Offset) = coroutineScope {
        val press = PressInteraction.Press(offset)
        var endInteraction: PressInteraction? = null
        val delayJob = launch {
            delay(ViewConfiguration.getTapTimeout().toLong())
            if (interactionSource.tryEmit(press)) {
                endInteraction = PressInteraction.Cancel(press)
            }
        }
        try {
            val released = tryAwaitRelease()
            delayJob.cancel()
            if (endInteraction != null && released) {
                endInteraction = PressInteraction.Release(press)
            }
        } finally {
            delayJob.cancel()
            endInteraction?.let {
                endInteraction = null
                interactionSource.tryEmit(it)
            }
        }
    }

    override fun onAttach() {
        updateIndication()
    }

    override fun onObservedReadsChanged() {
        updateIndication()
    }

    private fun updateIndication() {
        var resolved: Indication? = null
        observeReads {
            resolved = currentValueOf(LocalIndication)
        }
        val factory = resolved as? IndicationNodeFactory
        if (factory != currentIndicationFactory) {
            indicationNode?.let { undelegate(it) }
            currentIndicationFactory = factory
            indicationNode = factory?.create(interactionSource)?.also { delegate(it) }
        }
    }

    fun update(longClickLabel: String?, onLongPress: () -> Unit) {
        this.longClickLabel = longClickLabel
        this.onLongPress = onLongPress
    }

    override fun SemanticsPropertyReceiver.applySemantics() {
        onLongClick(label = longClickLabel) {
            onLongPress()
            true
        }
    }
}
