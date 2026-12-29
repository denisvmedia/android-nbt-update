package dev.nbtupdate

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Everything the user can do. */
class Actions(
    val look: () -> Unit = {},
    val install: () -> Unit = {},
    val reboot: () -> Unit = {},
    val saveLogs: () -> Unit = {},
    val findLogs: () -> Unit = {},
    val fillIn: (Map<String, String>) -> Unit = {},
    val speak: (Language) -> Unit = {},
    val examine: (Boolean) -> Unit = {},
    val askForBluetooth: () -> Unit = {},
    val connectTo: (Target) -> Unit = {},
    val connectWifi: (WifiAccess) -> Unit = {},
    val wifiSettings: () -> Unit = {},
    val travel: (Road) -> Unit = {},
    val joinAgain: () -> Unit = {},
    val openWifi: () -> Unit = {},
    val closeWifi: () -> Unit = {},
    val restart: () -> Unit = {},
    val bluetoothSettings: () -> Unit = {},
    val networkSettings: () -> Unit = {},
    val sharingSettings: () -> Unit = {},
    val vpnSettings: () -> Unit = {},
    val copy: (String) -> Unit = {},
    val share: (android.net.Uri) -> Unit = {},
    /** true: the user wants it now. */
    val askGitHub: (Boolean) -> Unit = {},
    val choose: (Release) -> Unit = {},
    val browse: (String) -> Unit = {},
    val watchDrives: (Boolean) -> Unit = {},
    val writeStick: () -> Unit = {},
    val setUncoded: (Boolean) -> Unit = {},
    val readCoding: () -> Unit = {},
    val goBack: (Char) -> Unit = {},
    val remove: () -> Unit = {},
    val readSettings: () -> Unit = {},
    val setGain: (Int) -> Unit = {},
    val setLogging: (Boolean) -> Unit = {},
    val noticeShown: () -> Unit = {},
)

enum class Sheet { Log, Connection, ManualWifi, Wireless, Car, Versions, Stick }

@Composable
fun UpdateScreen(ui: Ui, actions: Actions, open: Sheet? = null) {
    var sheet by rememberSaveable(open) { mutableStateOf(open) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(ui.notice) {
        val notice = ui.notice ?: return@LaunchedEffect
        // The bar would appear behind the sheet
        sheet = null
        // With an action the bar would stay until it is closed, on top of the next steps
        val result = snackbar.showSnackbar(notice.text, if (notice.file != null) tr("Отправить",
            "Send") else null, true, SnackbarDuration.Long)
        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) notice.file?.let(actions.share)
        actions.noticeShown()
    }
    Scaffold(
        topBar = { TopBar(actions.speak) { sheet = it } },
        bottomBar = {
            BottomActions(ui, actions, { sheet = Sheet.ManualWifi }) {
                actions.askForBluetooth()
                sheet = Sheet.Wireless
            }
        },
        snackbarHost = { SnackbarHost(snackbar) { Snackbar(it, shape = MaterialTheme.shapes.medium) } },
        contentWindowInsets = WindowInsets.systemBars,
    ) { inner ->
        Box(
            Modifier.padding(top = inner.calculateTopPadding()).imePadding().fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                    .padding(top = 4.dp, bottom = inner.calculateBottomPadding() + 8.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                InstrumentPanel(ui.wire(), ui.step(), ui.stopped(), ui.phoneCaption(), ui.headCaption())
                // Progress changes inside a page must not fade the page itself
                AnimatedContent(
                    ui, contentKey = { it.stage::class },
                    transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "page",
                ) { Page(it, actions, { sheet = Sheet.Versions }) { sheet = Sheet.Stick } }
            }
        }
    }
    when (sheet) {
        Sheet.Log -> LogSheet(ui, actions) { sheet = null }
        Sheet.Connection -> ConnectionSheet(ui, actions, { sheet = Sheet.ManualWifi }) { sheet = null }
        Sheet.ManualWifi -> ManualWifiSheet(ui, actions) { sheet = null }
        Sheet.Wireless -> WirelessSheet(ui, actions) { sheet = null }
        Sheet.Car -> CarSheet(ui, actions) { sheet = null }
        Sheet.Versions -> VersionsSheet(ui, actions) { sheet = null }
        Sheet.Stick -> StickSheet(ui, actions) { sheet = null }
        null -> Unit
    }
}

@Composable
private fun TopBar(speak: (Language) -> Unit, open: (Sheet) -> Unit) = Row(
    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text("NBT Update", style = MaterialTheme.typography.titleLarge)
        if (BuildConfig.EXPERIMENTAL) Text(tr("экспериментальная", "experimental"), color = MaterialTheme.colorScheme.secondary,
            style = MaterialTheme.typography.labelMedium)
    }
    val other = if (language == Language.Russian) Language.English else Language.Russian
    TextButton({ speak(other) }, Modifier.semantics { contentDescription = if (other == Language.English) "Switch to English" else "Переключить на русский" }) {
        Text(other.code.uppercase())
    }
    IconButton({ open(Sheet.Car) }) { Icon(painterResource(R.drawable.ic_car), tr("О машине", "About the car")) }
    IconButton({ open(Sheet.Log) }) { Icon(painterResource(R.drawable.ic_log), tr("Журнал", "Log")) }
    IconButton({ open(Sheet.Connection) }) { Icon(painterResource(R.drawable.ic_tune),
        tr("Параметры подключения", "Connection settings")) }
}

// ------------------------------------------------------------------------------------------------ the panel

private fun Ui.wire(): Wire {
    val reached = (road == Road.Cable && !target.inCar) || (link as? Link.Address)?.fitsCar == true
    return when (stage) {
        Stage.Starting, Stage.NoCable, Stage.NoNetwork, Stage.Sharing, Stage.VpnInTheWay, is Stage.WrongAddress,
        Stage.BluetoothOn, Stage.NoWifi, Stage.Removed -> Wire.Off
        Stage.Joining, Stage.Searching -> Wire.Reaching
        Stage.Silent -> if (reached) Wire.Reaching else Wire.Off
        is Stage.Installing -> Wire.Sending
        Stage.Interrupted -> Wire.Broken
        is Stage.NotLoaded -> Wire.Linked
        is Stage.Restarting -> if (!reached) Wire.Off else if (stage.proving) Wire.Linked else Wire.Reaching
        Stage.NeedPassword, is Stage.Ready, is Stage.NeedsReboot, is Stage.Done, is Stage.FellBack, is Stage.Failed ->
            if (reached && pack != null) Wire.Linked else Wire.Off
    }
}

private fun Ui.step() = when (stage) {
    is Stage.Ready, is Stage.Installing, Stage.Interrupted -> 1
    is Stage.NeedsReboot, is Stage.Restarting, is Stage.FellBack, is Stage.NotLoaded -> 2
    is Stage.Done -> 3
    is Stage.Failed -> stage.step
    else -> 0
}

private fun Ui.stopped() = stage is Stage.Failed || stage is Stage.FellBack || stage is Stage.NotLoaded || stage == Stage.Interrupted

private fun Ui.phoneCaption() = when (val link = link) {
    is Link.Address -> link.ip
    Link.Adapter -> tr("нет адреса", "no address")
    Link.Sharing -> tr("режим модема", "tethering is on")
    Link.Blocked -> tr("мешает VPN", "VPN in the way")
    Link.Joining -> tr("ищет Wi-Fi", "joining Wi-Fi")
    Link.Refused -> tr("нет Wi-Fi", "no Wi-Fi")
    Link.BluetoothOn -> tr("мешает Bluetooth", "Bluetooth is on")
    Link.None -> if (target.inCar) tr("нет кабеля", "no cable") else tr("без кабеля", "no cable")
}

private fun Ui.headCaption(): String {
    val car = when (stage) {
        is Stage.Ready -> stage.car
        is Stage.Done -> stage.car
        is Stage.FellBack -> stage.car
        else -> null
    }
    return when {
        car != null -> car.current?.let { versionParts(it).first } ?: tr("на связи", "connected")
        stage is Stage.Restarting -> if (stage.proving) tr("проверяется", "being checked")
        else tr("загружается", "starting")
        wire() == Wire.Linked || wire() == Wire.Sending -> tr("на связи", "connected")
        else -> tr("не видна", "not found")
    }
}

// ------------------------------------------------------------------------------------------------ the pages

@Composable
private fun Page(ui: Ui, actions: Actions, versions: () -> Unit, stick: () -> Unit) = Column(
    verticalArrangement = Arrangement.spacedBy(20.dp),
) {
    val stage = ui.stage
    when (stage) {
        Stage.Starting -> Heading(tr("Готовим пакет", "Getting the package ready"),
            tr("Проверяем файлы обновления внутри приложения.", "Checking the update files inside the app."))

        Stage.NoCable -> {
            Heading(tr("Подключи телефон к машине", "Connect the phone to the car"),
                tr("Плагин уже стоит? Подключись по Wi-Fi. Кабель ENET приложение заметит само.",
                    "Already have the plug-in? Connect over Wi-Fi. The app detects an ENET cable automatically."))
            PackCard(ui, versions)
            Card {
                Numbered(1, tr("Включи зажигание", "Turn the ignition on"),
                    tr("Лучше завести двигатель: так аккумулятор точно не сядет.",
                        "Better to run the engine, so the battery cannot go flat."))
                Line()
                Numbered(2, tr("Вставь ENET в разъём OBD2", "Plug the ENET cable into the OBD2 port"),
                    tr("Он под рулём, слева у водителя.", "It is under the steering wheel, on the driver's left."))
                Line()
                Numbered(3, tr("Соедини его с телефоном", "Connect it to the phone"),
                    tr("Через адаптер USB-C → Ethernet.", "Through a USB-C to Ethernet adapter."))
            }
            if (ui.resume) ResumeNote()
            StickCard(stick)
        }

        Stage.BluetoothOn -> {
            Heading(tr("Выключи Bluetooth", "Turn Bluetooth off"),
                tr("Иначе машина запустит Android Auto и займёт свой Wi-Fi.",
                    "Otherwise the car starts Android Auto and takes its Wi-Fi for that."))
            Card {
                Bullet(tr("Выключи его в настройках: кнопка в шторке иногда оставляет машину подключённой.",
                    "Use the settings page: the quick toggle sometimes keeps the car connected."))
                Bullet(tr("Если Android Auto только что работал, голове нужна пара минут, чтобы снова открыть доступ.",
                    "If Android Auto was just running, the head unit needs a couple of minutes to open access again."))
                Bullet(tr("После обновления включи Bluetooth обратно.", "Turn Bluetooth back on after the update."))
            }
        }

        Stage.Joining -> {
            Heading(tr("Подключаемся к Wi-Fi машины", "Joining the car's Wi-Fi"),
                if (ui.wifi?.joinedOnly == true) tr("Выбери сеть BMW в настройках Wi-Fi и останься в ней без интернета. Затем вернись сюда.",
                    "Join the BMW network in Wi-Fi settings, stay connected without internet, then return here.")
                else tr("Когда Android спросит про сеть «${ui.wifi?.name}», разреши подключение.",
                    "When Android asks about the network \"${ui.wifi?.name}\", allow it."))
            Card {
                Bullet(
                    tr("Зажигание включено, экран iDrive горит.", "The ignition is on and the iDrive screen is lit."))
                Bullet(tr("Свисток вставлен в USB машины.", "The Wi-Fi stick is in the car's USB port."))
                Bullet(tr("После запуска голове нужна минута, чтобы включить Wi-Fi.",
                    "After a start the head unit needs a minute to bring its Wi-Fi up."))
            }
        }

        Stage.NoWifi -> {
            Heading(tr("Не подключились к Wi-Fi", "Could not join the Wi-Fi"),
                tr("Проверь имя сети «${ui.wifi?.name}» и пароль Wi-Fi. Разреши Android подключиться.",
                    "Check the network name \"${ui.wifi?.name}\" and Wi-Fi password. Allow Android to connect."))
            Card {
                Bullet(tr("Проверь зажигание и свисток в USB машины.",
                    "Check the ignition and the Wi-Fi stick in the car's USB port."))
                Bullet(tr("Телефон должен быть отмечен в Settings → Connections → Wireless.",
                    "The phone has to be ticked in Settings → Connections → Wireless."))
                Bullet(tr("Чтобы изменить данные сети, нажми на ползунки вверху и выбери «Параметры Wi-Fi».",
                    "To change the network details, tap the sliders above and choose Wi-Fi connection details."))
            }
        }

        Stage.NoNetwork -> {
            Heading(tr("Адаптер есть, сети пока нет", "The adapter is there, but no network yet"),
                tr("Обычно дело в одном из двух.", "It is usually one of two things."))
            Card {
                Numbered(1, tr("Машина молчит", "The car is silent"),
                    tr("Проверь зажигание и что кабель сидит в OBD2 до упора.",
                        "Check the ignition and that the cable sits firmly in the OBD2 port."))
                Line()
                Numbered(2, tr("У телефона нет адреса", "The phone has no address"),
                    tr("Задай его: Другие настройки → Ethernet. Нажми на строку, чтобы скопировать.",
                        "Set one: More connection settings → Ethernet. Tap a line to copy it."))
                AddressTable(actions.copy)
            }
        }

        Stage.Sharing -> {
            Heading(tr("Выключи Ethernet-модем", "Turn Ethernet tethering off"),
                tr("Телефон сам раздаёт сеть по кабелю, поэтому адрес для машины не действует.",
                    "The phone shares its own network over the cable, so the address for the car is not used."))
            Card {
                Bullet(tr("Открой настройки точки доступа и модема.", "Open the hotspot and tethering settings."))
                Bullet(tr("Выключи «Ethernet-модем» и вернись сюда.",
                    "Turn \"Ethernet tethering\" off and come back here."))
            }
        }

        Stage.VpnInTheWay -> {
            Heading(tr("Выключи VPN", "Turn the VPN off"),
                tr("Пока он включён, Android не пускает приложение в сеть машины.",
                    "While it is on, Android keeps the app out of the car's network."))
            Hint(tr("Не помогло? Проверь, что в параметрах VPN выключено «Постоянная VPN».",
                "No luck? Check that \"Always-on VPN\" is off in the VPN settings."))
        }

        is Stage.WrongAddress -> {
            Heading(tr("Смени адрес Ethernet", "Change the Ethernet address"),
                tr("Сейчас у телефона ${stage.ip}. Голову видно только из сети 169.254.x.x.",
                    "The phone has ${stage.ip}. The head unit can only be reached from 169.254.x.x."))
            Card {
                Text(tr("Другие настройки → Ethernet → Статический IP",
                    "More connection settings → Ethernet → Static IP"), style = MaterialTheme.typography.titleMedium)
                Text(tr("Нажми на строку, чтобы скопировать.",
                    "Tap a line to copy it."), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
                AddressTable(actions.copy)
            }
            Hint(tr("Кнопка «Сохранить» неактивна? Выключи Ethernet переключателем, сохрани адрес и включи обратно.",
                "Is \"Save\" grayed out? Switch Ethernet off, save the address, and switch it back on."))
        }

        Stage.Searching -> Heading(tr("Ищем голову", "Looking for the head unit"),
            tr("Телефон в сети машины. Это займёт несколько секунд.",
                "The phone is in the car's network. This takes a few seconds."))

        Stage.Silent -> {
            Heading(tr("Голова не отвечает", "The head unit does not answer"),
                tr("Проверяем снова каждые несколько секунд.", "Trying again every few seconds."))
            if (ui.road == Road.Wifi) Card {
                Bullet(tr("Телефон в сети машины, но голова ещё не открыла доступ.",
                    "The phone is in the car's network, but the head unit has not opened access yet."))
                Bullet(tr("После запуска или Android Auto ей нужна пара минут.",
                    "After a start or after Android Auto it needs a couple of minutes."))
                Bullet(tr("Доступ включали только что? Он заработает после перезагрузки головы.",
                    "Access was switched on just now? It works after the head unit restarts."))
                Bullet(tr("Проверь в Developer Options обе настройки порта 8000 — веб-интерфейс и SSH.",
                    "In Developer Options, check both port 8000 settings, the web interface and SSH."))
            } else Card {
                Bullet(
                    tr("Зажигание включено, экран iDrive горит.", "The ignition is on and the iDrive screen is lit."))
                Bullet(tr("VPN на телефоне выключен.", "VPN on the phone is off."))
                Bullet(tr("После перезагрузки голове нужна пара минут, чтобы вернуться на свой адрес.",
                    "After a restart the head unit needs a couple of minutes to get its address back."))
                Bullet(tr("Не помогло? Закрой машину на 15 минут и попробуй ещё раз.",
                    "No luck? Lock the car for 15 minutes and try again."))
            }
        }

        Stage.NeedPassword -> {
            Heading(tr("Пароль не подошёл",
                "Wrong password"), if (ui.road == Road.Wifi) tr("Введи пароль, который задан на странице головы.",
                    "Enter the password that was set on the head unit's page.")
                else tr("Введи пароль root, который задан на этой голове.",
                    "Enter the root password of this head unit."))
            PasswordForm(ui.target, actions.connectTo)
        }

        is Stage.Ready -> ReadyPage(ui, stage.car, actions, versions)

        is Stage.Installing -> {
            Heading(tr("Передаём файлы",
                "Sending the files"), if (ui.road == Road.Wifi) tr("Не включай Bluetooth и не сворачивай приложение.",
                    "Keep Bluetooth off and the app open.")
                else tr("Не отключай кабель и не сворачивай приложение.", "Keep the cable connected and the app open."))
            Card {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${stage.done}", style = MaterialTheme.typography.displaySmall)
                    Text(tr("из ${stage.total}", "of ${stage.total}"), Modifier.padding(bottom = 6.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
                }
                Progress(if (stage.total > 0) stage.done / stage.total.toFloat() else 0f)
                Mono(stage.file.ifEmpty { tr("проверяем голову", "checking the head unit") })
            }
            Quiet(tr("До перезагрузки голова продолжает работать на прежней версии.",
                "The head unit keeps running the old version until it restarts."))
        }

        Stage.Interrupted -> {
            Heading(tr("Связь прервалась", "The connection was lost"),
                tr("Машина работает как раньше, на прежней версии.", "The car works as before, on the old version."))
            Hint(if (ui.road == Road.Wifi) tr("Проверь, что Bluetooth выключен, и повтори. Передача пойдёт с начала.",
                "Check that Bluetooth is off and try again. The transfer starts over.")
                else tr("Проверь кабель и повтори. Передача пойдёт с начала.",
                    "Check the cable and try again. The transfer starts over."))
        }

        is Stage.NeedsReboot -> {
            if (stage.refused) {
                Heading(tr("Голова не перезагрузилась", "The head unit did not restart"),
                    tr("Файлы на месте, новая версия ждёт запуска.",
                        "The files are there and the new version is waiting to start."))
                Hint(tr("Попробуй ещё раз или зажми крутилку громкости секунд на 30, пока экран не погаснет.",
                    "Try again, or hold the volume knob for about 30 seconds until the screen goes dark."))
            } else {
                Heading(tr("Осталось перезагрузить", "Now restart the head unit"),
                    tr("Файлы на голове. Она установит их при следующем запуске.",
                        "The files are on the head unit. It installs them at its next start."))
                Card {
                    Bullet(tr("Экран погаснет, музыка и навигация прервутся.",
                        "The screen goes dark, music and navigation stop."))
                    Bullet(tr("Голова сама установит новую версию, поэтому загрузка может идти дольше обычного.",
                        "The head unit installs the new version by itself, so the start may take longer than usual."))
                    Bullet(tr("Не выключай зажигание, пока приложение не покажет «Готово».",
                        "Leave the ignition on until the app says \"Done\"."))
                }
            }
        }

        is Stage.Restarting -> {
            if (stage.proving) {
                Heading(tr("Новая версия запустилась", "The new version is running"),
                    tr("Голова подтвердит её, когда та проработает 2 минуты.",
                        "The head unit accepts it after it has run for 2 minutes."))
            } else {
                Heading(tr("Голова загружается",
                    "The head unit is starting"), if (ui.road == Road.Wifi) tr("Когда Android снова спросит про сеть машины, разреши подключение.",
                        "When Android asks about the car's network again, allow it.")
                    else tr("Связь вернётся сама, ничего нажимать не нужно.",
                        "The connection comes back by itself, there is nothing to do."))
            }
            Card {
                Elapsed(stage.since)
                Progress(null)
                Text(tr("Не выключай зажигание.", "Leave the ignition on."), style = MaterialTheme.typography.bodyLarge)
            }
            if (ui.link == Link.Refused) Hint(tr("Телефон не подключён к Wi-Fi машины. Нажми «Подключиться к Wi-Fi».",
                "The phone is not in the car's Wi-Fi. Tap \"Join the Wi-Fi\"."))
            if (stage.slow) Hint(tr("Долго. Проверь, горит ли экран iDrive. Если он чёрный, зажми крутилку громкости секунд на 30.",
                "This is taking long. Check the iDrive screen. If it is black, hold the volume knob for about 30 seconds."))
        }

        is Stage.Done -> DonePage(ui, stage, actions, versions)

        is Stage.NotLoaded -> {
            Heading(tr("Плагин не запустился", "The plug-in did not start"),
                tr("Файлы на голове, но iDrive их не загрузил. Машина работает как раньше.",
                    "The files are on the head unit, but iDrive has not loaded them. The car works as before."))
            Card {
                Bullet(tr("Закрой машину на 10 минут, включи зажигание и подожди 3 минуты: только так голова выключается совсем.",
                    "Lock the car for 10 minutes, turn the ignition on, and wait 3 minutes: only then is the head unit really off."))
                Bullet(if (stage.car.srm) tr("Обход кодирования уже включён, и он не помог. Сохрани логи и расскажи об этом.",
                    "The way around the coding is on already and did not help. Save the logs and tell us about it.")
                    else tr("Не помогло? Скорее всего, в машине не включён REMOTE_HMI.",
                        "No luck? Most likely REMOTE_HMI is not coded in this car."))
            }
            if (!stage.car.srm) {
                if (BuildConfig.EXPERIMENTAL) UncodedCard(ui, stage.car, actions)
                else Quiet(tr("Включи его через E-Sys или BimmerCode. Поставить без кодирования может экспериментальная версия приложения.",
                    "Switch it on with E-Sys or BimmerCode. The experimental edition of this app can install without it."))
            }
        }

        is Stage.FellBack -> {
            Heading(tr("Голова вернулась к прежней версии", "The head unit went back to the old version"),
                tr("Новая не проработала 2 минуты. Машина работает как раньше.",
                    "The new one did not last 2 minutes. The car works as before."))
            Hint(tr("Сохрани логи: по ним видно, что случилось.", "Save the logs: they show what happened."))
        }

        is Stage.Failed -> {
            Heading(tr("Не получилось", "That did not work"),
                tr("Машина работает как раньше. Вот что ответила голова:",
                    "The car works as before. The head unit answered:"))
            Card { Mono(stage.detail, lines = 12) }
        }

        Stage.Removed -> {
            Heading(tr("Плагин удалён", "The plug-in is removed"),
                tr("Голова работает как обычный iDrive. Настройки и пара с телефоном стёрты.",
                    "The head unit is plain iDrive again. The settings and the phone pairing are gone."))
            Card {
                Bullet(tr("Поставить снова можно этим же приложением, когда захочешь.",
                    "You can install it again with this app whenever you want."))
                Bullet(tr("Прежняя версия больше не хранится в слотах.",
                    "The old versions are no longer kept in the slots."))
            }
        }
    }
    when (stage) {
        // No car yet: time to read what is new
        Stage.NoNetwork, Stage.Sharing, Stage.VpnInTheWay, is Stage.WrongAddress, Stage.BluetoothOn, Stage.NoWifi, Stage.Silent -> {
            PackCard(ui, versions)
            StickCard(stick)
        }
        else -> Unit
    }
}

@Composable
private fun ReadyPage(ui: Ui, car: Car, actions: Actions, versions: () -> Unit) {
    if (car.evo) {
        Heading(tr("Это NBT EVO", "This is an NBT EVO"),
            tr("Приложение и плагин рассчитаны на оригинальную NBT. На EVO ставить нельзя, нужен отдельный способ.",
                "The app and the plug-in are for the original NBT. Do not install on an EVO; it needs a different method."))
        Card { Software(car, actions.copy) }
        return
    }
    val next = when (car.running) { 'a' -> 'b'; 'b' -> 'a'; else -> car.selected }
    if (ui.resume) {
        Heading(tr("Можно повторить", "Ready to try again"),
            tr("Прошлая передача прервалась, голова её не использует.",
                "The last transfer was cut off. The head unit does not use it."))
    } else if (car.current != null && ui.pack != null && newer(car.current!!, ui.pack.version)) {
        Heading(tr("В машине версия новее", "The car has a newer version"),
            tr("В приложении выбрана старая. Её можно поставить, если новая работает хуже.",
                "The app holds an older one. You can install it if the newer one works worse."))
    } else {
        Heading(tr("Можно обновлять", "Ready to update"),
            tr("Это займёт несколько минут.", "This takes a few minutes."))
    }
    Card {
        Version(tr("Сейчас", "Now"), car.current, car.running)
        Line()
        Version(tr("Будет", "After the update"), ui.pack?.version, next, highlight = true)
        Software(car, actions.copy)
    }
    // Which build it is stands right above
    PackCard(ui, versions, onlyNews = true)
    UncodedCard(ui, car, actions)
    Card {
        car.running?.let { Bullet(tr("Прежняя версия останется в слоте ${it.uppercase()}, к ней можно вернуться.",
            "The old version stays in slot ${it.uppercase()}, and you can go back to it.")) }
        Bullet(tr("Настройки Android Auto и CarPlay сохранятся.", "Android Auto and CarPlay settings are kept."))
        if (!car.ticked) Bullet(tr("После обновления нужно будет отметить телефон в iDrive. Приложение покажет где.",
            "After the update the phone has to be ticked in iDrive. The app shows where."))
    }
    WifiCard(ui, car, actions, updating = true)
}

@Composable
private fun DonePage(ui: Ui, stage: Stage.Done, actions: Actions, versions: () -> Unit) {
    val car = stage.car
    if (stage.fresh) {
        Heading(tr("Готово", "Done"),
            tr("Новая версия работает, голова её подтвердила.",
                "The new version is running and the head unit has accepted it."))
    } else {
        Heading(tr("Уже обновлено", "Up to date"),
            tr("На голове та же версия, что в приложении.", "The head unit has the same version as the app."))
    }
    if (!car.ticked) Card {
        Text(tr("Отметь телефон в iDrive", "Tick the phone in iDrive"), style = MaterialTheme.typography.titleMedium)
        Quiet(tr("Эта версия подключает только отмеченные телефоны, по Wi-Fi и по кабелю.",
            "This version only connects ticked phones, over Wi-Fi and by cable."))
        Numbered(1, tr("Открой настройки", "Open the settings"),
            tr("Удерживай BACK, потом нажми OPTION и выбери Settings.",
                "Hold BACK, then press OPTION and choose Settings."))
        Line()
        Numbered(2, "Connections → Wireless",
            tr("Отметь свой телефон, свисток должен быть в USB.",
                "Tick your phone. The Wi-Fi stick has to be plugged in."))
        Line()
        Numbered(3, "Connections → Wired",
            tr("То же для кабеля: телефон появится там, когда ты его подключишь.",
                "The same for the cable: the phone shows up there once it is plugged in."))
    }
    Card {
        Version(tr("Работает", "Running"), car.current, car.running, highlight = true)
        val other = car.slots.entries.firstOrNull { it.key != car.running && it.value.version != null }
        if (other != null) {
            Line()
            Version(tr("В запасе", "In the other slot"), other.value.version, other.key)
            CardButton(tr("Вернуться на ${versionParts(other.value.version!!).first}",
                "Go back to ${versionParts(other.value.version!!).first}"), !ui.codingBusy) { actions.goBack(other.key) }
        }
        Software(car, actions.copy)
    }
    Card {
        Bullet(tr("Android Auto открывается долгим нажатием BACK.", "Hold BACK to open Android Auto."))
        Bullet(if (ui.road == Road.Wifi) tr("Включи Bluetooth обратно, без него Android Auto по Wi-Fi не запустится.",
            "Turn Bluetooth back on. Wireless Android Auto does not start without it.")
            else tr("Верни домашний адрес в настройках Ethernet, если менял его.",
                "Set your home address back in the Ethernet settings if you changed it."))
    }
    WifiCard(ui, car, actions, updating = false)
    PackCard(ui, versions)
}

/** The offer to do without the cable next time, and what became of it. */
@Composable
private fun WifiCard(ui: Ui, car: Car, actions: Actions, updating: Boolean) {
    if (ui.road == Road.Wifi || !car.entry.able) return
    val ready = ui.access != null && car.entry.open
    Card {
        Text(if (ready) tr("Доступ по Wi-Fi включён", "Access over Wi-Fi is on")
        else tr("В следующий раз без кабеля", "No cable next time"), style = MaterialTheme.typography.titleMedium)
        when {
            !ready -> {
                Quiet(tr("Голова будет пускать это приложение по Wi-Fi машины. Пароль приложение придумает и запомнит само.",
                    "The head unit will let this app in over the car's Wi-Fi. The app makes up a password and remembers it."))
                CardButton(if (ui.switching) tr("Включаем…", "Switching on…")
                else tr("Включить доступ по Wi-Fi", "Switch on access over Wi-Fi"), !ui.switching, actions.openWifi)
            }
            car.entry.live -> {
                Quiet(tr("Кабель можно отключить.", "You can unplug the cable."))
                CardButton(tr("Перейти на Wi-Fi", "Switch to Wi-Fi"), !ui.switching) { actions.travel(Road.Wifi) }
            }
            updating -> Quiet(tr("Он заработает после обновления, когда голова перезагрузится.",
                "It works after the update, once the head unit has restarted."))
            else -> {
                Quiet(tr("Он заработает, когда голова перезагрузится.", "It works once the head unit has restarted."))
                CardButton(tr("Перезагрузить голову", "Restart the head unit"), !ui.switching, actions.restart)
            }
        }
    }
}

@Composable
fun CardButton(text: String, enabled: Boolean, action: () -> Unit) = FilledTonalButton(
    action, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled, shape = MaterialTheme.shapes.medium,
) { Text(text) }

// ------------------------------------------------------------------------------------------------ the buttons

@Composable
private fun BottomActions(ui: Ui, actions: Actions, manualWifi: () -> Unit, openWireless: () -> Unit) {
    val stage = ui.stage
    val logs = tr("Сохранить логи", "Save logs") to actions.saveLogs
    val wireless = tr("Проверить Android Auto по Wi-Fi", "Check wireless Android Auto") to openWireless
    val cable = tr("По кабелю", "Use the cable") to { actions.travel(Road.Cable) }
    val wifi = tr("Подключиться по Wi-Fi", "Connect over Wi-Fi") to {
        if (ui.access == null) manualWifi() else actions.travel(Road.Wifi)
    }
    val editWifi = tr("Параметры Wi-Fi", "Wi-Fi connection details") to manualWifi
    val install = if (ui.shelf.fetching != null) tr("Скачиваем…", "Downloading…")
    else if (ui.resume) tr("Повторить", "Try again") else tr("Установить", "Install")
    val (main, more) = when (stage) {
        Stage.NoCable -> wifi to (tr("Настройки сети", "Network settings") to actions.networkSettings)
        Stage.BluetoothOn -> (tr("Настройки Bluetooth", "Bluetooth settings") to actions.bluetoothSettings) to cable
        Stage.Joining -> (tr("Настройки Wi-Fi", "Wi-Fi settings") to actions.wifiSettings)
            .takeIf { ui.wifi?.joinedOnly == true } to cable
        Stage.NoWifi -> (tr("Подключиться ещё раз", "Try again") to actions.joinAgain) to cable
        Stage.NoNetwork, is Stage.WrongAddress ->
            (tr("Открыть настройки", "Open settings") to actions.networkSettings) to wifi
        Stage.Sharing -> (tr("Открыть настройки", "Open settings") to actions.sharingSettings) to wifi
        Stage.VpnInTheWay -> (tr("Открыть настройки VPN", "Open VPN settings") to actions.vpnSettings) to cable.takeIf { ui.road == Road.Wifi }
        Stage.Silent -> if (ui.road == Road.Wifi) editWifi to cable
        else wifi to (tr("Проверить сейчас", "Check now") to actions.look)
        is Stage.Ready -> if (stage.car.evo) null to logs else (install to actions.install) to
            (if (ui.road == Road.Cable) wireless else logs)
        Stage.Interrupted -> (tr("Повторить", "Try again") to actions.install) to null
        is Stage.NeedsReboot -> (tr("Перезагрузить голову", "Restart the head unit") to actions.reboot) to null
        is Stage.Restarting -> (if (ui.link == Link.Refused) tr("Подключиться к Wi-Fi",
            "Join the Wi-Fi") to actions.joinAgain else null) to (if (stage.slow) tr("Перезагрузить ещё раз",
                "Restart again") to actions.reboot else null)
        is Stage.Done -> if (ui.road == Road.Cable) wireless to logs else logs to null
        is Stage.NotLoaded -> if (BuildConfig.EXPERIMENTAL && ui.stick.uncoded && !stage.car.srm)
            (tr("Поставить без кодирования", "Install without coding") to actions.install) to logs
        else logs to (tr("Проверить ещё раз", "Check again") to actions.look)
        is Stage.FellBack -> logs to (tr("Установить ещё раз", "Install again") to actions.install)
        is Stage.Failed -> if (ui.pack == null) null to null else (
            tr("Проверить ещё раз", "Check again") to actions.look) to logs
        Stage.Removed -> (tr("Проверить ещё раз", "Check again") to actions.look) to null
        Stage.NeedPassword -> if (ui.road == Road.Wifi) editWifi to cable else null to null
        Stage.Starting, Stage.Searching, is Stage.Installing -> null to null
    }
    if (main == null && more == null) return
    val back = MaterialTheme.colorScheme.background
    Box(
        // The page fades out under the buttons: there is more to scroll to
        Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to back.copy(alpha = 0f), 0.2f to back))
            .navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 28.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val label = Modifier.fillMaxWidth()
            main?.let { (text, action) ->
                val busy = ui.savingLogs && main == logs || ui.shelf.fetching != null && stage is Stage.Ready
                Button(action, label.heightIn(min = 56.dp), enabled = !busy,
                    shape = MaterialTheme.shapes.large) {
                    Text(if (ui.savingLogs && main == logs) tr("Сохраняем…", "Saving…") else text)
                }
            }
            more?.let { (text, action) ->
                TextButton(action, label.heightIn(min = 48.dp), enabled = !(ui.savingLogs && more == logs)) {
                    Text(if (ui.savingLogs && more == logs) tr("Сохраняем…", "Saving…") else text)
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ the parts

@Composable
private fun Heading(title: String, body: String) = Column(
    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
    Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
}

@Composable
fun Card(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.shapes.large)
        .padding(18.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp), content = content,
)

@Composable
fun Line() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun Numbered(number: Int, title: String, body: String) =
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier.size(28.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.titleSmall)
        }
        Column(Modifier.weight(1f).padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }

@Composable
fun Bullet(text: String) = Bullet(AnnotatedString(text))

@Composable
fun Bullet(text: AnnotatedString) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Box(Modifier.padding(top = 8.dp).size(6.dp).background(MaterialTheme.colorScheme.outline, CircleShape))
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun Quiet(text: String) = Text(
    text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
)

@Composable
fun Hint(text: String) = Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.large)
        .padding(16.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    val ink = MaterialTheme.colorScheme.onSecondaryContainer
    Icon(painterResource(R.drawable.ic_alert), null, Modifier.size(22.dp), tint = ink)
    Text(text, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun ResumeNote() =
    Hint(tr("Прошлая передача прервалась. Машина работает на прежней версии, передачу нужно повторить.",
        "The last transfer was cut off. The car runs the old version, and the transfer has to be repeated."))

private val address get() = listOf(
    "IP" to "169.254.250.250", tr("Маска", "Mask") to "255.255.0.0",
        tr("Шлюз", "Gateway") to "169.254.199.99", "DNS" to "1.1.1.1",
)

/** A name over its value: these are too long for one line. */
@Composable
fun FactRow(name: String, value: String, copy: (String) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
        .clickable(onClickLabel = tr("Скопировать",
            "Copy")) { copy(value) }.heightIn(min = 48.dp).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
    Icon(painterResource(R.drawable.ic_copy), null, Modifier.size(18.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AddressTable(copy: (String) -> Unit) = Column {
    for ((name, value) in address) CopyRow(name, value, copy)
}

@Composable
fun CopyRow(name: String, value: String, copy: (String) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
        .clickable(onClickLabel = tr("Скопировать", "Copy")) { copy(value) }.heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    // A long value goes on a second line, not the label
    Text(name, softWrap = false, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium)
    Text(value, Modifier.weight(1f), textAlign = TextAlign.End, fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.bodyLarge)
    Icon(painterResource(R.drawable.ic_copy), null, Modifier.size(18.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Version(label: String, version: String?, slot: Char?, highlight: Boolean = false) =
    Version(label, version, slot?.let { tr("Слот ${it.uppercase()}", "Slot ${it.uppercase()}") }, highlight)

@Composable
fun Version(label: String, version: String?, tag: String?, highlight: Boolean = false) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val (date, build) = version?.let(::versionParts) ?: (tr("не установлено", "not installed") to null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Text(date, style = MaterialTheme.typography.titleLarge)
            build?.let {
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (tag != null) {
            val colors = MaterialTheme.colorScheme
            Text(
                tag,
                Modifier.background(if (highlight) colors.tertiaryContainer else colors.surfaceVariant, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                color = if (highlight) colors.onTertiaryContainer else colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }

/** BMW's own software. A tap copies it: bug reports ask for it. */
@Composable
private fun Software(car: Car, copy: (String) -> Unit) = car.software?.let {
    Line()
    CopyRow(tr("Версия NBT", "NBT version"), it, copy)
}

@Composable
fun Progress(part: Float?) {
    val shape = Modifier.fillMaxWidth().heightIn(min = 8.dp).clip(CircleShape)
    val color = progressColor()
    val track = MaterialTheme.colorScheme.surfaceVariant
    if (part == null) LinearProgressIndicator(shape, color, track)
    else LinearProgressIndicator({ part }, shape, color, track, gapSize = 0.dp, drawStopIndicator = {})
}

@Composable
private fun Mono(text: String, lines: Int = 1) = Text(
    text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace,
    maxLines = lines, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
)

@Composable
private fun Elapsed(since: Long) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(since) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    val seconds = ((now - since) / 1000).coerceAtLeast(0)
    Text("%d:%02d".format(seconds / 60, seconds % 60), style = MaterialTheme.typography.displaySmall)
}

@Composable
private fun PasswordForm(target: Target, connect: (Target) -> Unit) {
    var password by remember { mutableStateOf("") }
    val send = { if (password.isNotEmpty()) connect(target.copy(password = password)) }
    val form = remember { BringIntoViewRequester() }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(keyboard) { if (keyboard > 0) form.bringIntoView() }
    Column(Modifier.bringIntoViewRequester(form), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        OutlinedTextField(
            password, { password = it }, Modifier.fillMaxWidth(), label = { Text(
                tr("Пароль", "Password")) }, singleLine = true,
            shape = MaterialTheme.shapes.medium, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { send() }),
        )
        Button(send, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = password.isNotEmpty(),
            shape = MaterialTheme.shapes.large) { Text(tr("Подключиться", "Connect")) }
    }
}
