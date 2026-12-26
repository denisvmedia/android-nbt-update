package dev.nbtupdate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/** How far Android Auto over Wi-Fi gets. Asks the head unit again and again while it is open. */
@Composable
fun WirelessSheet(ui: Ui, actions: Actions, close: () -> Unit) = Sheet(
    tr("Android Auto по Wi-Fi", "Wireless Android Auto"), close, scrolls = false) {
    DisposableEffect(Unit) {
        actions.examine(true)
        onDispose { actions.examine(false) }
    }
    val wireless = ui.wireless
    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ui.wirelessTrouble?.let {
            Hint(if (wireless == null) it
            else tr("$it Ниже то, что было видно в последний раз.", "$it Below is what was seen last."))
        }
        if (wireless == null) {
            if (ui.wirelessTrouble == null) Row(
                Modifier.fillMaxWidth().heightIn(min = 120.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(24.dp), color = progressColor(), strokeWidth = 3.dp)
                Text(tr("Читаем настройки и логи головы",
                    "Reading the head unit's settings and logs"), style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            Verdict(wireless)
            if (wireless.password != null) Network(wireless, actions.copy)
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                wireless.steps.forEach { StepRow(it, stopped = it.id == wireless.stop) }
            }
            if (wireless.password == null) Network(wireless, actions.copy)
        }
    }
    if (wireless != null) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(actions.saveLogs, Modifier.fillMaxWidth().heightIn(min = 56.dp),
            enabled = !ui.savingLogs && ui.wirelessTrouble == null, shape = MaterialTheme.shapes.large) {
            Text(if (ui.savingLogs) tr("Собираем отчёт…", "Collecting the report…")
            else tr("Сохранить отчёт", "Save the report"))
        }
        Quiet(tr("Логи головы и эта проверка лягут в Загрузки. Интернет не нужен, отправить можно потом. Пароля от Wi-Fi в отчёте нет.",
            "The head unit's logs and this check go to Downloads. No internet needed, you can send them later. The Wi-Fi password is not in the report."))
    }
}

@Composable
private fun Verdict(wireless: Wireless) {
    val stop = wireless.steps.firstOrNull { it.id == wireless.stop }
    val colors = MaterialTheme.colorScheme
    val (back, ink) = when (stop?.status) {
        null -> colors.tertiaryContainer to colors.onTertiaryContainer
        StepStatus.Bad -> colors.errorContainer to colors.onErrorContainer
        else -> colors.secondaryContainer to colors.onSecondaryContainer
    }
    Column(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
            .background(back, MaterialTheme.shapes.large).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stop?.note ?: tr("Всё работает.",
            "Everything works."), color = ink, style = MaterialTheme.typography.titleMedium)
        if (stop != null && stop.advice.isNotEmpty()) {
            Text(stop.advice, color = ink, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun StepRow(step: Step, stopped: Boolean) {
    val colors = MaterialTheme.colorScheme
    val state = when (step.status) {
        StepStatus.Ok -> tr("готово", "done")
        StepStatus.Bad -> tr("ошибка", "error")
        StepStatus.Wait -> tr("ещё нет", "not yet")
    }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { stateDescription = state },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val (back, ink) = when {
            step.status == StepStatus.Ok -> colors.tertiaryContainer to colors.onTertiaryContainer
            step.status == StepStatus.Bad -> colors.errorContainer to colors.onErrorContainer
            stopped -> colors.secondaryContainer to colors.onSecondaryContainer
            else -> colors.surfaceVariant to colors.onSurfaceVariant
        }
        Box(Modifier.size(28.dp).background(back, CircleShape), contentAlignment = Alignment.Center) {
            when (step.status) {
                StepStatus.Ok -> Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), tint = ink)
                StepStatus.Bad -> Icon(painterResource(R.drawable.ic_alert), null, Modifier.size(18.dp), tint = ink)
                StepStatus.Wait -> Box(Modifier.size(8.dp).background(ink, CircleShape))
            }
        }
        Column(Modifier.weight(1f).padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(step.title, style = MaterialTheme.typography.titleMedium,
                color = if (step.status == StepStatus.Wait && !stopped) colors.onSurfaceVariant else colors.onSurface)
            // The obstacle's own note is the verdict above
            if (step.note.isNotEmpty() && !stopped) Quiet(step.note)
        }
    }
}

@Composable
private fun Network(wireless: Wireless, copy: (String) -> Unit) = Column(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)
        .padding(horizontal = 16.dp, vertical = 14.dp),
) {
    Text(tr("Wi-Fi машины", "The car's Wi-Fi"), style = MaterialTheme.typography.titleMedium)
    wireless.ssid?.let { CopyRow(tr("Сеть", "Network"), it, copy) }
    if (wireless.password != null) {
        CopyRow(tr("Пароль", "Password"), wireless.password, copy)
    } else {
        Quiet(tr("Пароль голова придумает сама, когда сеть заработает в первый раз.",
            "The head unit makes up a password when the network first comes up."))
    }
}
