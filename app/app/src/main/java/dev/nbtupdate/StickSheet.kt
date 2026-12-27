package dev.nbtupdate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

const val ISSUES = "https://github.com/denisvmedia/android-nbt-update/issues"
private const val CODING = "https://github.com/valinet/nbt-aacp#requirements-before-you-start"

/** Only in the experimental edition: the way in for a car without the plug-in and without SSH. */
@Composable
fun StickCard(open: () -> Unit) {
    if (!BuildConfig.EXPERIMENTAL) return
    Card {
        Text(tr("Плагина в машине ещё нет?", "No plug-in in the car yet?"), style = MaterialTheme.typography.titleMedium)
        Quiet(tr("Его можно поставить с USB-флешки: без ноутбука, кабеля ENET и открытого SSH.",
            "You can install it from a USB stick: no laptop, no ENET cable, and no SSH."))
        CardButton(tr("Поставить с флешки", "Install from a USB stick"), true, open)
    }
}

@Composable
fun StickSheet(ui: Ui, actions: Actions, close: () -> Unit) = Sheet(tr("Установка с флешки", "Install from a USB stick"), close) {
    DisposableEffect(Unit) {
        actions.watchDrives(true)
        onDispose { actions.watchDrives(false) }
    }
    val stick = ui.stick
    Hint(tr("Эксперимент: в машине так ещё никто не пробовал. Может не сработать, а в худшем случае iDrive не запустится как надо. " +
        "Тогда положи на флешку пустой файл disable_aacp.txt вместо этого, вставь её и перезагрузи голову.",
        "An experiment: nobody has tried this in a car yet. It may not work, and at worst iDrive does not start properly. " +
            "In that case put an empty file disable_aacp.txt on the stick instead, plug it in, and restart the head unit."))
    Card {
        Text(tr("Что нужно", "What you need"), style = MaterialTheme.typography.titleMedium)
        Bullet(tr("BMW с оригинальной головой NBT.", "A BMW with an original NBT head unit."))
        Bullet(tr("Флешка в формате FAT32, до 32 ГБ, и переходник на USB-C, если нужен.",
            "A USB stick with FAT32, up to 32 GB, and a USB-C adapter if it needs one."))
        Bullet(tr("Wi-Fi-свисток, который поддерживает плагин. Без него приложение потом не войдёт.",
            "A USB Wi-Fi stick that the plug-in supports. The app cannot get in without it later."))
        TextButton({ actions.browse(CODING) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(tr("Подробнее о требованиях", "More about the requirements"))
        }
    }
    Card {
        Numbered(1, tr("Запиши файл на флешку", "Put the file on the stick"),
            if (stick.drive == null) tr("Вставь флешку в телефон.", "Plug the stick into the phone.")
            else tr("Нашлась: ${stick.drive.name}. Откроется окно сохранения, имя файла не меняй.",
                "Found: ${stick.drive.name}. Android asks where to save, keep the name of the file."))
        UncodedSwitch(ui, actions, tr("запиши флешку ещё раз", "write the stick again"))
        stick.trouble?.let { Hint(it) }
        if (stick.written) Hint(tr("Записано и проверено. Извлеки флешку через уведомление Android, потом вынимай.",
            "Written and checked. Eject the stick in Android's notification before you pull it out."))
        Button(
            actions.writeStick, Modifier.fillMaxWidth().heightIn(min = 52.dp),
            enabled = stick.drive != null && !stick.writing && ui.pack != null && ui.shelf.fetching == null,
            shape = MaterialTheme.shapes.large,
        ) {
            Text(if (stick.writing) tr("Записываем…", "Writing…") else if (stick.written) tr("Записать ещё раз", "Write it again")
            else tr("Записать на флешку", "Write to the stick"))
        }
        Line()
        Numbered(2, tr("Поставь в машине", "Install it in the car"),
            tr("Включи зажигание, вставь флешку и открой MENU → Settings → Software update. iDrive покажет ошибку, так и должно быть.",
                "Turn the ignition on, plug the stick in, and open MENU → Settings → Software update. iDrive reports an error, that is expected."))
        Line()
        Numbered(3, tr("Перезагрузи голову", "Restart the head unit"),
            tr("Вынь флешку и зажми крутилку громкости секунд на 30–60. Потом не выключай зажигание 2 минуты, пока полоска внизу " +
                "экрана не станет зелёной. Её нет? Закрой машину на 10 минут и включи снова.",
                "Take the stick out and hold the volume knob for 30 to 60 seconds. Then leave the ignition on for 2 minutes, until " +
                    "the box at the bottom of the screen turns green. No box? Lock the car for 10 minutes and turn it on again."))
        Line()
        Numbered(4, tr("Отметь телефон", "Tick the phone"),
            tr("Вставь Wi-Fi-свисток, спарь телефон по Bluetooth. Удерживай BACK, нажми OPTION, Settings → Connections → Wireless.",
                "Plug the Wi-Fi stick in and pair the phone over Bluetooth. Hold BACK, press OPTION, Settings → Connections → Wireless."))
        Line()
        Numbered(5, tr("Подключись приложением", "Connect with the app"),
            tr("Выключи Bluetooth на телефоне и нажми «Подключиться по Wi-Fi». Android спросит про сеть BMW: выбери её.",
                "Turn Bluetooth off on the phone and tap \"Connect over Wi-Fi\". Android asks about a network called BMW: choose it."))
    }
    CodingCard(ui, actions)
    TextButton({ actions.browse(ISSUES) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(tr("Рассказать, что получилось", "Tell us how it went"))
    }
}

/** For a head unit without REMOTE_HMI in its coding: SRM, the plug-in authors' way around it. again: what to repeat with it. */
@Composable
fun UncodedSwitch(ui: Ui, actions: Actions, again: String) {
    val stick = ui.stick
    val free = !stick.writing
    Row(
        Modifier.fillMaxWidth()
            .toggleable(stick.uncoded, enabled = free, role = Role.Switch, onValueChange = actions.setUncoded),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(tr("В машине не включён REMOTE_HMI", "REMOTE_HMI is not coded"), style = MaterialTheme.typography.titleSmall)
            Quiet(tr("Часто он включён с завода. Не знаешь? Оставь выключенным. Если после установки долгое нажатие BACK " +
                "ничего не открывает, включи это и $again.",
                "Many cars have it from the factory. Not sure? Leave this off. If holding BACK opens nothing after the " +
                    "installation, switch this on and $again."))
        }
        Switch(stick.uncoded, null, enabled = free)
    }
    if (stick.uncoded) Hint(tr("Это обход авторов плагина, SRM. Проверен на эмуляторе, но мы не знаем ни одной некодированной машины, " +
        "где он заработал. Если SSH открывали через HU Tool, порт 31 закроется.",
        "This is SRM, the plug-in authors' way around the coding. It works in an emulator, but we know of no car without the " +
            "coding where it has. If SSH was opened with HU Tool, port 31 closes."))
}

/** The same question for an installation over the cable. Only while no plug-in runs: a car that loads it is coded. */
@Composable
fun UncodedCard(ui: Ui, car: Car, actions: Actions) {
    if (!BuildConfig.EXPERIMENTAL || car.running != null) return
    Card {
        UncodedSwitch(ui, actions, tr("поставь ещё раз", "install again"))
        if (ui.stick.uncoded) Quiet(tr("Сначала приложение откроет другой вход: SSH самого плагина на порту 8000, со случайным " +
            "паролем, который оно запомнит. После перезагрузки оно подключится через него, по кабелю или по Wi-Fi.",
            "The app opens another way in first: the plug-in's own SSH on port 8000, with a random password that it remembers. " +
                "After the restart it connects through that, over the cable or over Wi-Fi."))
    }
}

/** Reads the car's coding over the cable (read only) and says whether coding from the phone is possible on this car. */
@Composable
private fun CodingCard(ui: Ui, actions: Actions) {
    val coding = ui.coding
    Card {
        Text(tr("Можно ли кодировать эту машину с телефона?", "Can this car be coded from the phone?"),
            style = MaterialTheme.typography.titleMedium)
        Quiet(tr("Плагину нужен включённый REMOTE_HMI. Приложение может прочитать кодировку по кабелю и сказать, реально ли " +
            "включить его с телефона. Только чтение, в машине ничего не меняется.",
            "The plug-in needs REMOTE_HMI on. The app can read the coding over the cable and say whether switching it on from " +
                "the phone is possible. Read only, nothing in the car changes."))
        if (coding != null) {
            val tint = when (coding.verdict) {
                "feasible" -> Panel.green
                "signed", "locked" -> Panel.red
                else -> Panel.amber
            }
            Text(coding.headline, color = tint, style = MaterialTheme.typography.titleSmall)
            Quiet(coding.detail)
            coding.remoteHmi?.let { CopyRow(tr("Блок 3000", "Block 3000"), it, actions.copy) }
            TextButton({ actions.copy(coding.report) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(tr("Скопировать отчёт", "Copy the report"))
            }
        }
        CardButton(if (ui.codingBusy) tr("Читаем…", "Reading…")
        else if (coding == null) tr("Прочитать кодировку", "Read the coding")
        else tr("Прочитать ещё раз", "Read again"), !ui.codingBusy, actions.readCoding)
    }
}
