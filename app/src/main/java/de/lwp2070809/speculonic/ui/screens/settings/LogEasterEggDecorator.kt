package de.lwp2070809.speculonic.ui.screens.settings

import android.content.Context
import de.lwp2070809.speculonic.util.LogEntry
import de.lwp2070809.speculonic.util.LogLevel
import de.lwp2070809.speculonic.util.LogManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal data class EasterEggMessage(val speaker: String, val message: String)

internal data class EasterEggGroup(val id: Int, val messages: List<EasterEggMessage>)

internal class EasterEggCatalog(
    val introMessages: List<EasterEggMessage> = emptyList(),
    val interludeGroups: List<EasterEggGroup> = emptyList()
) {
    val isEmpty: Boolean
        get() = introMessages.isEmpty() && interludeGroups.isEmpty()

    companion object {
        val EMPTY = EasterEggCatalog()
    }
}

internal object LogEasterEggDecorator {
    const val OPTION_LABEL = "KAGUYA"

    private const val ASSETS_FILE_NAME = "easter_eggs.json"
    private const val INTRO_GROUP_ID = 1
    private const val INSERTION_MODULO = 5
    private const val KAGUYA_INFO_LABEL = "月見 ヤチヨ"
    private const val SPLIT_MIX_INCREMENT = 0x9E3779B97F4A7C15UL
    private const val SPLIT_MIX_MUL_1 = 0xBF58476D1CE4E5B9UL
    private const val SPLIT_MIX_MUL_2 = 0x94D049BB133111EBUL
    private const val SPLIT_MIX_SHIFT_1 = 30
    private const val SPLIT_MIX_SHIFT_2 = 27
    private const val SPLIT_MIX_SHIFT_3 = 31
    private const val GROUP_SEED_SALT = 0x517CC1B727220A95L
    private const val INTERLUDE_KEY_SHIFT = 8
    private const val INTERLUDE_KEY_OFFSET = 1024L

    private val cachedCatalogsByLang = ConcurrentHashMap<String, EasterEggCatalog>()

    fun nextSessionSeed(): Long = Random.nextLong()

    fun currentTimestamp(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())

    fun getCachedCatalog(languageCode: String): EasterEggCatalog? =
        cachedCatalogsByLang[normalizeLanguage(languageCode)]

    suspend fun loadCatalog(context: Context, languageCode: String): EasterEggCatalog {
        val lang = normalizeLanguage(languageCode)
        cachedCatalogsByLang[lang]?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedCatalogsByLang[lang]?.let { return@withContext it }
            try {
                val jsonText = context.assets.open(ASSETS_FILE_NAME).bufferedReader().use { it.readText() }
                parseCatalog(jsonText, lang).also { parsed ->
                    if (!parsed.isEmpty) {
                        cachedCatalogsByLang[lang] = parsed
                    }
                }
            } catch (e: Exception) {
                LogManager.w("LogEasterEggDecorator: Failed loading easter eggs", e)
                EasterEggCatalog.EMPTY
            }
        }
    }

    internal fun parseCatalog(jsonText: String, languageCode: String): EasterEggCatalog {
        val array = JSONArray(jsonText)
        val lang = normalizeLanguage(languageCode)
        var introMessages: List<EasterEggMessage> = emptyList()
        val interludeGroups = ArrayList<EasterEggGroup>(array.length())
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
            if (id == INTRO_GROUP_ID) {
                introMessages = msgList
            } else if (msgList.isNotEmpty()) {
                interludeGroups.add(EasterEggGroup(id, msgList))
            }
        }
        return EasterEggCatalog(introMessages = introMessages, interludeGroups = interludeGroups)
    }

    internal fun decorateLogs(
        entries: List<LogEntry>,
        introTimestamp: String,
        catalog: EasterEggCatalog,
        sessionSeed: Long
    ): List<LogDisplayRow> {
        val introMessages = catalog.introMessages
        val interludeGroups = catalog.interludeGroups
        return buildList(entries.size + introMessages.size) {
            introMessages.forEachIndexed { idx, msg ->
                add(
                    LogDisplayRow.Decoration(
                        key = -(idx.toLong() + 1L),
                        timestamp = introTimestamp,
                        speaker = msg.speaker,
                        message = msg.message
                    )
                )
            }
            entries.forEach { entry ->
                add(LogDisplayRow.Standard(entry))
                if (interludeGroups.isNotEmpty() && shouldInsertAfter(entry.id, sessionSeed)) {
                    val chosen = interludeGroups[selectGroupIndex(entry.id, interludeGroups.size, sessionSeed)]
                    chosen.messages.forEachIndexed { idx, msg ->
                        add(
                            LogDisplayRow.Decoration(
                                key = -((entry.id shl INTERLUDE_KEY_SHIFT) or (idx.toLong() + 1L)) - INTERLUDE_KEY_OFFSET,
                                timestamp = entry.timestamp,
                                speaker = msg.speaker,
                                message = msg.message
                            )
                        )
                    }
                }
            }
        }
    }

    internal fun formatEntry(entry: LogEntry, isEasterEggEnabled: Boolean): String {
        if (!isEasterEggEnabled || entry.level != LogLevel.INFO) return entry.format()
        return "[${entry.timestamp}] [${entry.tag}] $KAGUYA_INFO_LABEL: ${entry.message}"
    }

    internal fun formatRow(row: LogDisplayRow, isEasterEggEnabled: Boolean): String = when (row) {
        is LogDisplayRow.Standard -> formatEntry(row.entry, isEasterEggEnabled)
        is LogDisplayRow.Decoration -> "[${row.timestamp}] ${row.speaker}: ${row.message}"
    }

    private fun normalizeLanguage(languageCode: String): String =
        if (languageCode.startsWith("zh", ignoreCase = true)) "zh" else "en"

    // SplitMix64 保证低位也具备充分雪崩性（避免黄金比例常量整除 5 导致固定触发和连续重复同一组对话），
    // 同时配合会话级 seed 让单次打开期间行位置稳定、不同次打开随机变化。
    private fun mix64(entryId: Long, seed: Long): ULong {
        var z = (entryId.toULong() xor seed.toULong()) + SPLIT_MIX_INCREMENT
        z = (z xor (z shr SPLIT_MIX_SHIFT_1)) * SPLIT_MIX_MUL_1
        z = (z xor (z shr SPLIT_MIX_SHIFT_2)) * SPLIT_MIX_MUL_2
        return z xor (z shr SPLIT_MIX_SHIFT_3)
    }

    private fun shouldInsertAfter(entryId: Long, sessionSeed: Long): Boolean =
        (mix64(entryId, sessionSeed) % INSERTION_MODULO.toULong()) == 0UL

    private fun selectGroupIndex(entryId: Long, groupCount: Int, sessionSeed: Long): Int =
        (mix64(entryId, sessionSeed xor GROUP_SEED_SALT) % groupCount.toULong()).toInt()
}
