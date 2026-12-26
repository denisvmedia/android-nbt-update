package dev.nbtupdate

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What the head unit told about itself, unchanged from the first to the last time it was seen like that. */
data class Visit(val first: Long, val last: Long, val known: Map<String, String>)

/** Everything a bug report asks about the car, kept on the phone: the car may be far away when somebody asks. */
data class CarBook(
    /** Newest first. */
    val visits: List<Visit> = emptyList(),
    /** Typed in by the user: the head unit does not know these. */
    val own: Map<String, String> = emptyMap(),
) {
    fun seen(known: Map<String, String>, now: Long): CarBook {
        val newest = visits.firstOrNull()
        return if (newest?.known == known) copy(visits = listOf(newest.copy(last = now)) + visits.drop(1))
        else copy(visits = (listOf(Visit(now, now, known)) + visits).take(MOST))
    }

    fun json(): JSONObject = JSONObject().put("own", JSONObject(own)).put("visits", JSONArray(visits.map {
        JSONObject().put("first", it.first).put("last", it.last).put("known", JSONObject(it.known))
    }))

    companion object {
        private const val MOST = 100

        fun from(json: JSONObject): CarBook {
            val visits = json.getJSONArray("visits")
            return CarBook(
                List(visits.length()) { index ->
                    val visit = visits.getJSONObject(index)
                    Visit(visit.getLong("first"), visit.getLong("last"), visit.getJSONObject("known").strings())
                },
                json.getJSONObject("own").strings(),
            )
        }

        private fun JSONObject.strings() = keys().asSequence().associateWith { getString(it) }
    }
}

class CarBookStore(context: Context) {
    private val file = File(context.filesDir, "car.json")

    fun load(): CarBook = try {
        if (file.exists()) CarBook.from(JSONObject(file.readText())) else CarBook()
    } catch (_: JSONException) {
        CarBook()
    }

    fun save(book: CarBook) {
        val fresh = File(file.path + ".tmp")
        fresh.writeText(book.json().toString())
        fresh.renameTo(file)
    }
}

/** The names of the facts, in the order in which they are shown. The user fills in the first ones. */
val ownFacts get() = listOf(
    "model" to tr("Модель", "Car model"), "year" to tr("Год выпуска", "Build year"),
    "hud" to tr("Проекция (HUD)", "Head-up display"), "level" to "I-Stufe",
)
val headFacts get() = listOf(
    "nbt" to tr("Версия NBT", "NBT version"), "plugin" to tr("Плагин", "Plug-in"),
    "spare" to tr("В запасе", "In the other slot"), "cluster" to tr("Приборка", "Instrument cluster"),
    "layout" to tr("Раскладка стрелок", "Arrow layout"), "stick" to tr("Свисток", "Wi-Fi stick"),
    "channel" to tr("Канал Wi-Fi", "Wi-Fi channel"), "dpi" to "DPI", "system" to tr("Система", "System"),
    "restarts" to tr("Сбои по данным BMW (UTC)", "Restarts by BMW's watchdog (UTC)"),
    "phone" to tr("Телефон", "Phone"), "android_auto" to "Android Auto",
)

fun factValue(name: String, value: String) = when {
    name == "layout" && value == "colour" -> tr("цветная, для HUD", "color HUD layout")
    name == "layout" && value == "plain" -> tr("простая", "plain layout")
    else -> value
}

/** For a message or a form: one fact a line. */
fun CarBook.text(): String {
    val known = visits.firstOrNull()?.known.orEmpty()
    return (ownFacts.mapNotNull { (id, name) -> own[id]?.let { "$name: $it" } } +
        headFacts.mapNotNull { (id, name) -> known[id]?.let { "$name: ${factValue(id, it)}" } }).joinToString("\n")
}

/** What is different from the visit before. */
fun changes(newer: Visit, older: Visit?): List<String> = headFacts.mapNotNull { (id, name) ->
    val now = newer.known[id]?.let { factValue(id, it) }
    val before = older?.known?.get(id)?.let { factValue(id, it) }
    if (older == null || now == before) null else "$name: ${before ?: "—"} → ${now ?: "—"}"
}

fun moment(time: Long): String =
    SimpleDateFormat(tr("dd.MM.yyyy HH:mm", "MMM d, yyyy HH:mm"), Locale.ENGLISH).format(Date(time))

data class SavedLogs(val name: String, val file: Uri, val time: Long)

/** The archives this app has put into Downloads. The user may have deleted some: Android's own list knows. */
fun savedLogs(context: Context): List<SavedLogs> {
    val columns = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.DATE_ADDED)
    val all = MediaStore.Downloads.EXTERNAL_CONTENT_URI
    val found = context.contentResolver.query(all, columns, "${MediaStore.Downloads.DISPLAY_NAME} LIKE 'nbt-logs-%'",
        null, "${MediaStore.Downloads.DATE_ADDED} DESC") ?: return emptyList()
    return found.use {
        buildList {
            while (it.moveToNext()) {
                add(SavedLogs(it.getString(1), ContentUris.withAppendedId(all, it.getLong(0)), it.getLong(2) * 1000))
            }
        }
    }
}
