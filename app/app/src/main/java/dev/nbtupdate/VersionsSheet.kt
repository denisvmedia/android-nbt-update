package dev.nbtupdate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

private val previewTag get() = tr("предварительная", "pre-release")

/** That a newer build is out, that one is on its way, or just which one the app has. */
@Composable
fun PackCard(ui: Ui, open: () -> Unit, onlyNews: Boolean = false) {
    val pack = ui.pack ?: return
    val fetching = ui.shelf.fetching
    val news = ui.shelf.news(pack.version)
    when {
        fetching != null -> Card {
            Version(tr("Скачиваем", "Downloading"), fetching.version, null)
            Progress(fetching.part)
        }
        news != null -> Card {
            Version(tr("Вышла новая версия", "A new version is out"), news.version, previewTag.takeIf { news.preview }, highlight = true)
            CardButton(tr("Что нового", "What's new"), true, open)
        }
        !onlyNews -> Card {
            Version(tr("В приложении", "In the app"), pack.version, previewTag.takeIf { ui.shelf.preview(pack.version) })
            CardButton(tr("Версии и что нового", "Versions and what's new"), true, open)
        }
    }
}

/** The releases on GitHub, to read about them and to choose one instead of the build inside the app. */
@Composable
fun VersionsSheet(ui: Ui, actions: Actions, close: () -> Unit) = Sheet(tr("Версии", "Versions"), close) {
    LaunchedEffect(Unit) { actions.askGitHub(false) }
    val shelf = ui.shelf
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            when {
                shelf.asking -> tr("Спрашиваем GitHub…", "Asking GitHub…")
                shelf.asked == 0L -> tr("Список релизов ещё не загружен.", "The list of releases is not loaded yet.")
                else -> tr("Проверено ${moment(shelf.asked)}", "Checked ${moment(shelf.asked)}")
            },
            Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
        TextButton({ actions.askGitHub(true) }, Modifier.heightIn(min = 48.dp), enabled = !shelf.asking) {
            Text(tr("Проверить", "Check"))
        }
    }
    shelf.trouble?.let { Hint(it) }
    // Without the list there is still the build the app has
    if (shelf.releases.isEmpty()) Version(tr("В приложении", "In the app"), ui.pack?.version, null)
    for ((index, release) in shelf.releases.withIndex()) {
        if (index > 0) Line()
        Entry(release, ui, actions, unfolded = index == 0)
    }
}

@Composable
private fun Entry(release: Release, ui: Ui, actions: Actions, unfolded: Boolean) {
    var open by rememberSaveable(release.version) { mutableStateOf(unfolded) }
    val here = same(release.version, ui.pack?.version)
    val inCar = same(release.version, ui.book.visits.firstOrNull()?.known?.get("plugin"))
    val bundled = same(release.version, BuildConfig.VERSION_NAME)
    val fetching = ui.shelf.fetching?.takeIf { it.version == release.version }
    val label = listOfNotNull(tr("в приложении", "in the app").takeIf { here }, tr("в машине", "in the car").takeIf { inCar })
        .joinToString(tr(" и ", " and ")).replaceFirstChar { it.uppercase() }.ifEmpty { if (bundled) tr("Пришла с приложением", "Came with the app") else tr("На GitHub", "On GitHub") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Version(label, release.version, previewTag.takeIf { release.preview }, highlight = here)
        if (fetching != null) Progress(fetching.part)
        else if (!here) Button(
            { actions.choose(release) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = ui.mayChangePack,
            shape = MaterialTheme.shapes.large,
        ) {
            // The one that came with the app is not downloaded again
            Text(if (bundled) tr("Вернуть в приложение", "Put back into the app")
            else tr("Скачать, %.1f МБ", "Download, %.1f MB").format(release.size / 1e6))
        }
        if (open) News(release, actions)
        else TextButton({ open = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Что нового", "What's new")) }
    }
}

@Composable
private fun News(release: Release, actions: Actions) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val notes = remember(release.notes) { notes(release.notes) }
    if (language == Language.Russian && notes.isNotEmpty()) Quiet("Авторы пишут по-английски.")
    for (note in notes) when (note.kind) {
        Note.Kind.Head -> Text(
            note.text, Modifier.padding(top = 6.dp).semantics { heading() },
            style = if (note.level > 2) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
        )
        Note.Kind.Point -> Bullet(styled(note))
        Note.Kind.Text -> Text(styled(note), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
    }
    TextButton({ actions.browse(release.page) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(tr("Открыть на GitHub", "Open on GitHub"))
    }
}

private fun styled(note: Note): AnnotatedString = buildAnnotatedString {
    for (span in note.spans) {
        if (span.bold) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(span.text) } else append(span.text)
    }
}
