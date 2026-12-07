package de.lwp2070809.speculonic.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val DataStore<Preferences>.safeData: Flow<Preferences>
    get() = data.catch { e ->
        if (e is IOException) {
            LogManager.e("Prefs: Failed reading DataStore preferences, falling back to empty.", e)
            emit(emptyPreferences())
        } else {
            throw e
        }
    }

internal fun <T> DataStore<Preferences>.observe(key: Preferences.Key<T>, defaultValue: T): Flow<T> =
    safeData.map { it[key] ?: defaultValue }.distinctUntilChanged()

internal fun <T> DataStore<Preferences>.observe(key: Preferences.Key<T>): Flow<T?> =
    safeData.map { it[key] }.distinctUntilChanged()

internal inline fun <reified T : Enum<T>> DataStore<Preferences>.observeEnum(
    key: Preferences.Key<String>,
    defaultValue: T
): Flow<T> = safeData.map { prefs ->
    val raw = prefs[key] ?: return@map defaultValue
    try {
        enumValueOf<T>(raw)
    } catch (e: IllegalArgumentException) {
        LogManager.w("Prefs: Invalid ${T::class.simpleName} value '$raw', using default.", e)
        defaultValue
    }
}.distinctUntilChanged()

internal suspend fun <T> DataStore<Preferences>.set(key: Preferences.Key<T>, value: T?) {
    edit { it.setOrRemove(key, value) }
}

internal fun <T> MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
    if (value == null) remove(key) else this[key] = value
}
