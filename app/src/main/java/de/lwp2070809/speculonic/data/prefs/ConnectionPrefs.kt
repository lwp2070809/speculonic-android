package de.lwp2070809.speculonic.data.prefs

import de.lwp2070809.speculonic.domain.repository.ServerCapabilities
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface ConnectionPrefs {
    val serverUrl: Flow<String>
    val username: Flow<String>
    val password: Flow<String>
    val credentialsResetWarning: StateFlow<Boolean>
    val serverCapabilities: Flow<ServerCapabilities?>
    val allowInsecureConnections: Flow<Boolean>
    val offlineModeEnabled: Flow<Boolean>
    val autoOfflineOnMetered: Flow<Boolean>

    fun getServerUrlSync(): String
    fun getUsernameSync(): String
    fun getPasswordSync(): CharArray
    suspend fun readServerIdentity(): Pair<String, String>
    suspend fun readLastAccountFingerprint(): String?

    fun getServerCapabilitiesSync(): ServerCapabilities?
    fun getLastPingTimeSync(): Long
    fun getAllowInsecureConnectionsSync(): Boolean

    suspend fun saveServerSettings(url: String, user: String, pass: String)
    suspend fun saveServerCapabilities(caps: ServerCapabilities?)
    suspend fun saveLastPingTime(time: Long)
    suspend fun saveAllowInsecureConnections(allow: Boolean)
    suspend fun saveOfflineModeEnabled(enabled: Boolean)
    suspend fun saveAutoOfflineOnMetered(enabled: Boolean)
    suspend fun toggleManualOfflineMode(): Pair<Boolean, Boolean>
}
