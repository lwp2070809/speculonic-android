package de.lwp2070809.speculonic.ui.screens.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.util.LogEntry
import de.lwp2070809.speculonic.util.LogLevel
import de.lwp2070809.speculonic.util.LogManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal data class EasterEggMessage(val speaker: String, val message: String)

internal data class EasterEggGroup(val id: Int, val messages: List<EasterEggMessage>)

internal sealed interface LogDisplayRow {
    val key: Long

    data class Standard(val entry: LogEntry) : LogDisplayRow {
        override val key: Long get() = entry.id
    }

    data class EasterEgg(
        override val key: Long,
        val timestamp: String,
        val message: EasterEggMessage
    ) : LogDisplayRow
}

internal object LogEasterEggDecorator {
    private const val ASSETS_FILE_NAME = "easter_eggs.json"
    private const val INTRO_GROUP_ID = 1
    private const val INSERTION_MODULO = 5
    private const val KAGUYA_INFO_LABEL = "月見 ヤチヨ"
    private const val HASH_MULTIPLIER = 0x9E3779B97F4A7C15UL
    private const val INTERLUDE_KEY_SHIFT = 8
    private const val INTERLUDE_KEY_OFFSET = 1024L

    private val cachedGroupsByLang = ConcurrentHashMap<String, List<EasterEggGroup>>()

    private val wallpapers = listOf(
        R.drawable.kaguya_bg_1,
        R.drawable.kaguya_bg_2,
        R.drawable.yachiyo_bg_1,
        R.drawable.yachiyo_bg_2
    )

    fun pickRandomWallpaper(): Int = wallpapers.random()

    fun currentTimestamp(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())

    fun getCachedGroups(languageCode: String): List<EasterEggGroup>? =
        cachedGroupsByLang[normalizeLanguage(languageCode)]

    suspend fun loadGroups(context: Context, languageCode: String): List<EasterEggGroup> {
        val lang = normalizeLanguage(languageCode)
        cachedGroupsByLang[lang]?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedGroupsByLang[lang]?.let { return@withContext it }
            try {
                val jsonText = context.assets.open(ASSETS_FILE_NAME).bufferedReader().use { it.readText() }
                parseGroups(jsonText, lang).also { parsed ->
                    if (parsed.isNotEmpty()) {
                        cachedGroupsByLang[lang] = parsed
                    }
                }
            } catch (e: Exception) {
                LogManager.w("LogEasterEggDecorator: Failed loading easter eggs", e)
                emptyList()
            }
        }
    }

    internal fun parseGroups(jsonText: String, languageCode: String): List<EasterEggGroup> {
        val array = JSONArray(jsonText)
        val lang = normalizeLanguage(languageCode)
        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                val groupObj = array.getJSONObject(i)
                val id = groupObj.getInt("id")
                val messagesObj = groupObj.getJSONObject("messages")
                val messagesArray = if (messagesObj.has(lang)) {
                    messagesObj.getJSONArray(lang)
                } else {
                    messagesObj.getJSONArray("en")
                }
                val msgList = buildList(messagesArray.length()) {
                    for (j in 0 until messagesArray.length()) {
                        val msgObj = messagesArray.getJSONObject(j)
                        add(EasterEggMessage(msgObj.getString("speaker"), msgObj.getString("message")))
                    }
                }
                add(EasterEggGroup(id, msgList))
            }
        }
    }

    internal fun decorateLogs(
        entries: List<LogEntry>,
        introTimestamp: String,
        groups: List<EasterEggGroup>
    ): List<LogDisplayRow> {
        val introGroup = groups.find { it.id == INTRO_GROUP_ID }
        val interludeGroups = groups.filter { it.id != INTRO_GROUP_ID }
        return buildList(entries.size + (introGroup?.messages?.size ?: 0)) {
            if (introGroup != null) {
                introGroup.messages.forEachIndexed { idx, msg ->
                    add(
                        LogDisplayRow.EasterEgg(
                            key = -(idx.toLong() + 1L),
                            timestamp = introTimestamp,
                            message = msg
                        )
                    )
                }
            }
            entries.forEach { entry ->
                add(LogDisplayRow.Standard(entry))
                if (interludeGroups.isNotEmpty() && shouldInsertAfter(entry.id)) {
                    val chosen = interludeGroups[selectGroupIndex(entry.id, interludeGroups.size)]
                    chosen.messages.forEachIndexed { idx, msg ->
                        add(
                            LogDisplayRow.EasterEgg(
                                key = -((entry.id shl INTERLUDE_KEY_SHIFT) or (idx.toLong() + 1L)) - INTERLUDE_KEY_OFFSET,
                                timestamp = entry.timestamp,
                                message = msg
                            )
                        )
                    }
                }
            }
        }
    }

    internal fun formatEntry(entry: LogEntry, isKaguya: Boolean): String {
        if (!isKaguya || entry.level != LogLevel.INFO) return entry.format()
        return "[${entry.timestamp}] [${entry.tag}] $KAGUYA_INFO_LABEL: ${entry.message}"
    }

    internal fun formatRow(row: LogDisplayRow, isKaguya: Boolean): String = when (row) {
        is LogDisplayRow.Standard -> formatEntry(row.entry, isKaguya)
        is LogDisplayRow.EasterEgg -> "[${row.timestamp}] ${row.message.speaker}: ${row.message.message}"
    }

    private fun normalizeLanguage(languageCode: String): String =
        if (languageCode.startsWith("zh", ignoreCase = true)) "zh" else "en"

    private fun mixId(entryId: Long): ULong = (entryId.toULong() * HASH_MULTIPLIER)

    private fun shouldInsertAfter(entryId: Long): Boolean =
        (mixId(entryId) % INSERTION_MODULO.toULong()) == 0UL

    private fun selectGroupIndex(entryId: Long, groupCount: Int): Int =
        ((mixId(entryId) / INSERTION_MODULO.toULong()) % groupCount.toULong()).toInt()
}

@Composable
internal fun KaguyaLogBackground(
    wallpaperRes: Int,
    isSystemDark: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.BottomCenter
    ) {
        AsyncImage(
            model = wallpaperRes,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.BottomCenter
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isSystemDark) Color.Black.copy(alpha = 0.65f)
                    else Color.White.copy(alpha = 0.55f)
                )
        )
    }
}
