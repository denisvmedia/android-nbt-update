package dev.nbtupdate

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Language(val code: String) { Russian("ru"), English("en") }

/** Compose reads it through [tr], so every text on the screen changes at once. */
var language by mutableStateOf(Language.Russian)
    private set

fun tr(russian: String, english: String) = if (language == Language.English) english else russian

fun loadLanguage(context: Context) {
    val code = context.getSharedPreferences("app", Context.MODE_PRIVATE).getString("language", null)
    language = Language.entries.firstOrNull { it.code == code } ?: Language.Russian
}

fun saveLanguage(context: Context, chosen: Language) {
    language = chosen
    context.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putString("language", chosen.code).apply()
}
