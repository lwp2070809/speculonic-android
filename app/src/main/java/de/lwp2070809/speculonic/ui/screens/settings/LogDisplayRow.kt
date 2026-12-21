package de.lwp2070809.speculonic.ui.screens.settings

import de.lwp2070809.speculonic.util.LogEntry

internal sealed interface LogDisplayRow {
    val key: Long

    data class Standard(val entry: LogEntry) : LogDisplayRow {
        override val key: Long get() = entry.id
    }

    data class Decoration(
        override val key: Long,
        val timestamp: String,
        val speaker: String,
        val message: String
    ) : LogDisplayRow
}
