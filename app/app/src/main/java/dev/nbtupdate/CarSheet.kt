package dev.nbtupdate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The car's data and the saved logs. Needs no connection: that is what it is for. */
@Composable
fun CarSheet(ui: Ui, actions: Actions, close: () -> Unit) = Sheet(tr("О машине", "About the car"), close) {
    LaunchedEffect(Unit) { actions.findLogs() }
    val book = ui.book
    val newest = book.visits.firstOrNull()
    Quiet(
        if (newest == null) tr("Здесь появится всё, что спрашивают о машине, когда приложение в первый раз подключится к голове. Потом это видно и без связи.",
            "What people ask about the car shows up here once the app has connected to the head unit. After that you can read it anywhere.")
        else tr("Так голова ответила ${moment(newest.last)}. Нажми на строку, чтобы скопировать.",
            "As the head unit answered on ${moment(newest.last)}. Tap a line to copy it."),
    )
    OwnFacts(book, actions)
    if (newest != null) Column {
        for ((id, name) in headFacts) newest.known[id]?.let { FactRow(name, factValue(id, it), actions.copy) }
    }
    if (book.text().isNotEmpty()) Button(
        { actions.copy(book.text()) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.large,
    ) { Text(tr("Скопировать всё", "Copy all")) }
    if (ui.logs.isNotEmpty()) Part(tr("Сохранённые логи", "Saved logs")) {
        Quiet(tr("Они лежат в Загрузках. Отправить можно в любое время, связь с машиной не нужна.",
            "They are in Downloads. You can send them any time, away from the car too."))
        for (logs in ui.logs) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(moment(logs.time), style = MaterialTheme.typography.bodyLarge)
                Text(logs.name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            TextButton({ actions.share(logs.file) }, Modifier.heightIn(min = 48.dp)) { Text(tr("Отправить", "Send")) }
        }
    }
    if (book.visits.size > 1) Part(tr("Что менялось", "What changed")) {
        book.visits.zipWithNext { newer, older ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(moment(newer.first), style = MaterialTheme.typography.bodyLarge)
                for (change in changes(newer, older)) Quiet(change)
            }
        }
    }
}

@Composable
private fun Part(title: String, content: @Composable () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(title, style = MaterialTheme.typography.titleMedium)
    content()
}

@Composable
private fun OwnFacts(book: CarBook, actions: Actions) {
    var editing by remember { mutableStateOf(false) }
    if (!editing) {
        val filled = ownFacts.filter { (id, _) -> book.own[id] != null }
        if (filled.isNotEmpty()) Column { for ((id, name) in filled) FactRow(name, book.own.getValue(id), actions.copy) }
        TextButton({ editing = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(if (filled.isEmpty()) tr("Вписать модель и год", "Fill in the model and year")
            else tr("Изменить модель и год", "Change the model and year"))
        }
        return
    }
    val typed = remember { mutableStateMapOf<String, String>().apply { putAll(book.own) } }
    val hints = mapOf("model" to "F30 320d", "year" to "2014", "hud" to tr("Есть или нет",
        "Yes or no"), "level" to "F020-15-07-506")
    Quiet(tr("Этого голова не говорит. Что не знаешь, оставь пустым.",
        "The head unit cannot tell these. Leave empty what you do not know."))
    for ((id, name) in ownFacts) OutlinedTextField(
        typed[id].orEmpty(), { typed[id] = it }, Modifier.fillMaxWidth(), label = { Text(name) },
        placeholder = { Text(hints.getValue(id)) }, singleLine = true, shape = MaterialTheme.shapes.medium,
    )
    Button(
        {
            actions.fillIn(typed.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() })
            editing = false
        },
        Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.large,
    ) { Text(tr("Сохранить", "Save")) }
}
