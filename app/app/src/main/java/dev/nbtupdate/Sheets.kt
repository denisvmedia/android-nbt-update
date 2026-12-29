package dev.nbtupdate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, close: () -> Unit, scrolls: Boolean = true, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    Column(
        (if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

/** What the installer printed: for the curious and for bug reports. */
@Composable
fun LogSheet(ui: Ui, actions: Actions, close: () -> Unit) = Sheet(tr("Журнал", "Log"), close) {
    val list = rememberLazyListState()
    LaunchedEffect(ui.log.size) { if (ui.log.isNotEmpty()) list.scrollToItem(ui.log.lastIndex) }
    LazyColumn(
        Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 420.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium).padding(14.dp),
        state = list, verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items(ui.log.size) { index ->
            Text(ui.log[index], fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton({ actions.copy(ui.log.joinToString("\n")) }, Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text(tr("Скопировать", "Copy"))
        }
        TextButton({ actions.saveLogs(); close() }, Modifier.weight(1f).heightIn(min = 48.dp),
            enabled = !ui.savingLogs) { Text(tr("Логи с головы", "Head unit logs")) }
    }
}

@Composable
fun ConnectionSheet(ui: Ui, actions: Actions, manualWifi: () -> Unit, close: () -> Unit) = Sheet(tr("Подключение", "Connection"), close) {
    if (ui.road == Road.Cable) HeadUnitForm(ui.cable, actions, close)
    if (ui.canConfigureWifi) {
        CardButton(tr("Параметры Wi-Fi", "Wi-Fi connection details"), true, manualWifi)
        if (ui.road == Road.Wifi) TextButton({ actions.travel(Road.Cable); close() }, Modifier.fillMaxWidth()) {
            Text(tr("По кабелю", "Use the cable"))
        }
    }
    if (ui.pendingWifi == null) ui.access?.let { WifiLogin(it, ui, actions) }
    if (ui.stage is Stage.Ready || ui.stage is Stage.Done) {
        PluginSettings(ui, actions)
        RemovePluginSection(actions, close)
    }
}

private val Ui.canConfigureWifi get() = !switching && !savingLogs && pack != null &&
    stage !is Stage.Installing && stage !is Stage.Restarting && stage !is Stage.NeedsReboot

@Composable
fun ManualWifiSheet(ui: Ui, actions: Actions, close: () -> Unit) = Sheet(
    tr("Подключение по Wi-Fi", "Connect over Wi-Fi"), close,
) {
    // Keep credentials out of saved instance state. Never fill in a saved password for another car.
    var form by remember {
        val previous = ui.pendingWifi
        mutableStateOf(if (previous == null) ManualWifi() else ManualWifi(previous.user, previous.password,
            previous.port.toString(), !previous.joinedOnly, previous.ssid, previous.key))
    }
    Quiet(tr("На голове удерживай BACK, нажми OPTION → Settings → System → Developer Options. Включи веб-интерфейс и SSH/SFTP на порту 8000.",
        "Hold BACK, press OPTION → Settings → System → Developer Options. Enable the web interface and SSH/SFTP on port 8000."))
    Quiet(tr("Выключи Bluetooth, чтобы отключить Android Auto. Подключись к Wi-Fi машины и вернись сюда.",
        "Turn off Bluetooth to disconnect Android Auto. Join the car’s Wi-Fi and return here."))
    CardButton(tr("Настройки Wi-Fi", "Wi-Fi settings"), true, actions.wifiSettings)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(form.user, { form = form.copy(user = it) }, Modifier.weight(2f),
            label = { Text(tr("Имя пользователя", "Username")) }, singleLine = true)
        OutlinedTextField(form.port, { form = form.copy(port = it) }, Modifier.weight(1f),
            label = { Text(tr("Порт", "Port")) }, singleLine = true, isError = form.portNumber == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
    SecretField(tr("Пароль головы", "Head unit password"), form.password) { form = form.copy(password = it) }
    Quiet(tr("Используй пароль веб-интерфейса. Заводской пароль смени на вкладке Password по адресу https://192.168.105.1:8000/",
        "Use the web interface password. Change the factory password on the Password tab at https://192.168.105.1:8000/"))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Запомнить сеть и вход", "Remember network and login"), Modifier.weight(1f))
        Switch(form.rememberNetwork, { form = form.copy(rememberNetwork = it) })
    }
    if (form.rememberNetwork) {
        Quiet(tr("Для подключения из приложения введи данные сети. После успешного входа они заменят сохранённые на телефоне.",
            "Enter the Wi-Fi details so the app can join for you. A successful login replaces the saved connection on this phone."))
        OutlinedTextField(form.ssid, { form = form.copy(ssid = it) }, Modifier.fillMaxWidth(),
            label = { Text(tr("Имя сети Wi-Fi", "Wi-Fi network name")) }, singleLine = true,
            isError = form.ssid.isNotEmpty() && !form.validName)
        SecretField(tr("Пароль Wi-Fi", "Wi-Fi password"), form.key, form.key.isNotEmpty() && !form.validKey) {
            form = form.copy(key = it)
        }
        Quiet(tr("Пароль Wi-Fi — от 8 до 63 символов ASCII.", "Wi-Fi password length is 8 to 63 ASCII characters."))
    }
    val login = form.login()
    Button({ login?.let { actions.connectWifi(it); close() } }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
        enabled = login != null && ui.canConfigureWifi, shape = MaterialTheme.shapes.large) {
        Text(tr("Подключиться", "Connect"))
    }
}

@Composable
private fun SecretField(label: String, value: String, invalid: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        isError = invalid, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}

/** Audio gain and persistent logging, read from the head unit and changed over SSH. */
@Composable
private fun PluginSettings(ui: Ui, actions: Actions) {
    LaunchedEffect(Unit) { actions.readSettings() }
    val settings = ui.settings
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(tr("Настройки плагина", "Plug-in settings"), style = MaterialTheme.typography.titleMedium)
    if (settings == null) {
        Text(tr("Читаем…", "Reading…"), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr("Усиление звука", "Audio gain"), style = MaterialTheme.typography.bodyLarge)
            Text(tr("0 dB — обычное. Тише или громче телефона относительно других источников.",
                "0 dB is normal. The phone louder or quieter than other sources."),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        TextButton({ actions.setGain(settings.gain - 3) }, enabled = settings.gain > -24) { Text("−3") }
        Text("%+d dB".format(settings.gain), Modifier.widthIn(min = 64.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium)
        TextButton({ actions.setGain(settings.gain + 3) }, enabled = settings.gain < 24) { Text("+3") }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr("Постоянные логи", "Keep logs after a restart"), style = MaterialTheme.typography.bodyLarge)
            Text(tr("Для отчётов об ошибках. Применится после перезагрузки головы.",
                "For bug reports. Takes effect after the head unit restarts."),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Switch(settings.logging, { actions.setLogging(it) })
    }
}

/** Removes CarPlay / Android Auto from the head unit, as iDrive's own Uninstall does. Behind a confirmation. */
@Composable
private fun RemovePluginSection(actions: Actions, close: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(tr("Удалить плагин", "Remove the plug-in"), style = MaterialTheme.typography.titleMedium)
    Text(tr("Голова вернётся к обычному iDrive. Настройки и пара с телефоном сотрутся. Поставить обратно можно этим же приложением.",
        "The head unit goes back to plain iDrive. The settings and the phone pairing are erased. You can install it again with this app."),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    if (!confirm) {
        TextButton({ confirm = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(tr("Удалить CarPlay / Android Auto", "Remove CarPlay / Android Auto"))
        }
    } else {
        Button({ actions.remove(); close() }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.large,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError)) {
            Text(tr("Точно удалить? Перезагрузит голову", "Remove for sure? Restarts the head unit"))
        }
    }
}

/** For the head unit's own page in a browser, which has the same login. */
@Composable
private fun WifiLogin(access: WifiAccess, ui: Ui, actions: Actions) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(tr("Доступ по Wi-Fi", "Access over Wi-Fi"), style = MaterialTheme.typography.titleMedium)
    Text(tr("С этими данными страница головы откроется и в браузере. Они дают полный доступ к голове, никому их не отправляй.",
        "The head unit's page opens in a browser with these too. They give full access to the head unit, so do not share them."),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    Column {
        CopyRow(tr("Сеть", "Network"), access.name, actions.copy)
        if (!access.manual) CopyRow(tr("Пароль сети", "Network password"), access.key, actions.copy)
        CopyRow(tr("Адрес", "Address"), "https://${access.host}:${access.port}/", actions.copy)
        CopyRow(tr("Имя", "User"), access.user, actions.copy)
        if (!access.manual) CopyRow(tr("Пароль", "Password"), access.password, actions.copy)
    }
    val connected = ui.stage is Stage.Ready || ui.stage is Stage.Done
    TextButton(actions.closeWifi, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = connected && !ui.switching) {
        Text(if (connected) tr("Выключить доступ по Wi-Fi", "Switch off access over Wi-Fi")
        else tr("Выключить можно, когда голова на связи", "Can be switched off while connected"))
    }
}

@Composable
private fun HeadUnitForm(target: Target, actions: Actions, close: () -> Unit) {
    var host by remember { mutableStateOf(target.host) }
    var port by remember { mutableStateOf(target.port.toString()) }
    var password by remember { mutableStateOf(target.password) }
    val number = port.toIntOrNull()?.takeIf { it in 1..65535 }
    Text(tr("Менять нужно, только если голова отвечает по другому адресу.",
        "Change this only if the head unit answers at another address."),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(host, { host = it.trim() }, Modifier.weight(2f), label = { Text(
            tr("Адрес головы", "Head unit address")) },
            singleLine = true, isError = host.isEmpty(), shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(port, { port = it }, Modifier.weight(1f), label = { Text(tr("Порт", "Port")) },
            singleLine = true, isError = number == null, shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text(
        tr("Пароль root", "Root password")) },
        placeholder = { Text(tr("стандартный", "the standard one")) }, supportingText = { Text(
            tr("Оставь пустым, если пароль не менялся", "Leave empty if it was never changed")) },
        singleLine = true, shape = MaterialTheme.shapes.medium, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    Button(
        { actions.connectTo(Target(host, number!!, password)); close() },
        Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = host.isNotEmpty() && number != null,
        shape = MaterialTheme.shapes.large,
    ) { Text(tr("Подключиться", "Connect")) }
    if (Target(host, number ?: 0, password) != Target()) {
        TextButton({ Target().let { host = it.host; port = "${it.port}"; password = it.password } },
            Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(
                tr("Вернуть стандартные", "Back to the standard ones")) }
    }
}
