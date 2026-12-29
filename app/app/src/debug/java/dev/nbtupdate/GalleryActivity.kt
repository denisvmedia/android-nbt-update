package dev.nbtupdate

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** Every screen without a car: adb shell am start -n dev.nbtupdate.debug/dev.nbtupdate.GalleryActivity --ei page 3 --es language en */
class GalleryActivity : ComponentActivity() {
    private var page by mutableStateOf(0)
    private var night by mutableStateOf(false)
    private var scale by mutableStateOf(1f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadLanguage(this)
        window.isNavigationBarContrastEnforced = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        read(intent)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                val (ui, shown) = pages[page % pages.size]
                val sheet = shown ?: Sheet.Wireless.takeIf { ui.wireless != null || ui.wirelessTrouble != null }
                AppTheme(night) { key(page) { UpdateScreen(ui, Actions(speak = { saveLanguage(this, it) }), sheet) } }
                // test/screens.py takes the picture after this
                val name = "${language.code}-%02d".format(page)
                LaunchedEffect(name) {
                    repeat(3) { withFrameNanos {} }
                    Log.i("Gallery", "shows $name of ${pages.size}")
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent) {
        page = intent.getIntExtra("page", 0)
        night = intent.getBooleanExtra("night", false)
        scale = intent.getFloatExtra("scale", 1f)
        Language.entries.firstOrNull { it.code == intent.getStringExtra("language") }?.let { saveLanguage(this, it) }
        val bars = if (night) SystemBarStyle.dark(Color.TRANSPARENT)
        else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
    }

    private companion object {
        const val OLD = "2026.12.24.150-31509936"
        const val NEW = "2026.12.25.154-0d6c4616"
        const val NEXT = "2026.12.25.161-f2580048"
        val before = Car('a', 'a', 'a', mapOf('a' to Slot(OLD, true), 'b' to Slot(null, false)), ticked = false,
            software = "NBT_K15072A")
        val after = Car('b', 'b', 'b', mapOf('a' to Slot(OLD, true), 'b' to Slot(NEW, true)), software = "NBT_K15072A")
        val bare = Car(null, null, 'a', mapOf('a' to Slot(null, false), 'b' to Slot(null, false)), ticked = false, software = "NBT_K15072A")
        val inCar = Ui(link = Link.Address("169.254.250.250"), pack = Pack(NEW, 45), log = listOf("Пакет $NEW"))
        val access = WifiAccess("BMW 12345", "k3v9x2m7q4w8t5zd", "192.168.105.1", 8000, "admin", "h7rk2mzw9ptc4xga")
        val onAir = inCar.copy(road = Road.Wifi, access = access, link = Link.Address("192.168.105.11"))
        val known = mapOf("nbt" to "NBT_K15072A", "plugin" to OLD, "cluster" to "6WA", "layout" to "plain",
            "stick" to "Mercusys MA30N", "channel" to "36", "dpi" to "150", "system" to "QNX 6.5.0, 2013/07/12",
            "restarts" to "Dec 25 15:50", "phone" to "Google Pixel 9, Android 16", "android_auto" to "18.2.664664-release")
        val book = CarBook(own = mapOf("model" to "F30 320d", "year" to "2014")).seen(known, 1_798_214_000_000)
            .seen(known + mapOf("plugin" to NEW, "spare" to OLD, "layout" to "colour"), 1_798_300_000_000)
        val news = """
            ## 🔧 What's fixed

            ### 🧭 Cluster and head-up display
            - **6WA clusters** set themselves up now, no more option files to copy. Your old files still work.
            - **Wireless CarPlay:** the arrow no longer disappears for a few seconds one minute after the start.

            ### 🧰 Speed, installing and logs
            - **Less CPU** with or without a phone.
        """.trimIndent()
        val shelf = Shelf(
            listOf(NEXT, NEW, OLD).map { Release(it, it == NEXT, news, "https://example.org", "", 5_700_009, "") }, 1_798_300_000_000,
        )
        val pages: List<Pair<Ui, Sheet?>> get() = listOf(
            inCar.copy(stage = Stage.NoCable, link = Link.None),
            inCar.copy(stage = Stage.NoNetwork, link = Link.Adapter),
            inCar.copy(stage = Stage.WrongAddress("192.168.1.20"), link = Link.Address("192.168.1.20")),
            inCar.copy(stage = Stage.Searching),
            inCar.copy(stage = Stage.Silent),
            inCar.copy(stage = Stage.NeedPassword),
            inCar.copy(stage = Stage.Ready(before)),
            inCar.copy(stage = Stage.Ready(before.copy(software = "NBTevo_W19354A", evo = true))),
            inCar.copy(stage = Stage.Installing(21, 45, "nbt_carplay")),
            inCar.copy(stage = Stage.Interrupted, resume = true),
            inCar.copy(stage = Stage.NeedsReboot()),
            inCar.copy(stage = Stage.Restarting(SystemClock.elapsedRealtime() - 47_000)),
            inCar.copy(stage = Stage.Restarting(SystemClock.elapsedRealtime() - 96_000, proving = true)),
            inCar.copy(stage = Stage.Done(after.copy(ticked = false), fresh = true)),
            inCar.copy(stage = Stage.FellBack(after.copy(running = 'a'))),
            inCar.copy(stage = Stage.Failed("Unsupported head unit: Cinemo configuration not found.", step = 1)),
            inCar.copy(stage = Stage.Removed),
            inCar.copy(stage = Stage.Sharing, link = Link.Sharing),
            inCar.copy(stage = Stage.VpnInTheWay, link = Link.Blocked),
            inCar.copy(stage = Stage.Done(after, fresh = false), wireless = wireless("switches", StepStatus.Bad,
                tr("Телефон не отмечен для беспроводного режима.", "No phone is ticked for wireless."),
                tr("Settings → Connections → Wireless: отметь свой телефон.",
                    "Settings → Connections → Wireless: tick your phone."))),
            inCar.copy(stage = Stage.Done(after, fresh = false), wireless = wireless("phone", StepStatus.Wait,
                tr("Телефон ещё не спрашивал про Android Auto.", "The phone has not asked for Android Auto yet."),
                tr("Подожди минуту и разблокируй телефон. Не помогло? Выключи и включи на нём Bluetooth и проверь, что в настройках Android Auto включено беспроводное подключение. Если и это не поможет, удали пару на телефоне и в машине и спарь заново.",
                    "Wait a minute and unlock the phone. No luck? Turn its Bluetooth off and on, and check that wireless is enabled in the Android Auto settings. If that does not help either, remove the pairing on the phone and in the car and pair again."))),
            inCar.copy(stage = Stage.Done(after, fresh = false), wireless = wireless(null, StepStatus.Ok, "", "")),
            inCar.copy(stage = Stage.Done(after, fresh = false), wirelessTrouble = tr("Нет связи с головой.",
                "No connection to the head unit.")),
            inCar.copy(stage = Stage.NoCable, link = Link.None, access = access),
            inCar.copy(stage = Stage.Done(after.copy(entry = Entry(open = true)), fresh = true), access = access),
            inCar.copy(stage = Stage.Done(after.copy(entry = Entry(open = true, live = true)), fresh = false), access = access),
            inCar.copy(stage = Stage.Ready(before.copy(ticked = true, entry = Entry(open = true)),), access = access),
            onAir.copy(stage = Stage.BluetoothOn, link = Link.BluetoothOn),
            onAir.copy(stage = Stage.Joining, link = Link.Joining),
            onAir.copy(stage = Stage.NoWifi, link = Link.Refused),
            onAir.copy(stage = Stage.Silent),
            onAir.copy(stage = Stage.Ready(before.copy(ticked = true))),
            onAir.copy(stage = Stage.Installing(21, 48, "nbt_carplay")),
            onAir.copy(stage = Stage.Restarting(SystemClock.elapsedRealtime() - 47_000), link = Link.Refused),
            onAir.copy(stage = Stage.Done(after, fresh = true)),
            inCar.copy(stage = Stage.NoCable, link = Link.None),
            inCar.copy(stage = Stage.NoCable, link = Link.None, shelf = shelf),
            inCar.copy(stage = Stage.Done(after, fresh = false), shelf = shelf, book = book),
            inCar.copy(stage = Stage.Ready(before), shelf = shelf.copy(fetching = Fetching(NEXT, 0.4f))),
            inCar.copy(stage = Stage.Ready(after), pack = Pack(OLD, 45), shelf = shelf),
        ).map { it to null } + listOf(
            inCar.copy(stage = Stage.NoCable, link = Link.None) to Sheet.ManualWifi,
            onAir.copy(stage = Stage.Joining, link = Link.Joining, access = null, pendingWifi = access.copy(ssid = "", key = "")) to null,
            inCar.copy(stage = Stage.NoCable, link = Link.None, access = access, book = book) to Sheet.Car,
            inCar.copy(stage = Stage.Done(after, fresh = false), access = access, settings = Settings(6, true)) to Sheet.Connection,
            inCar.copy(stage = Stage.NoCable, link = Link.None, shelf = shelf, book = book) to Sheet.Versions,
            inCar.copy(stage = Stage.NoCable, link = Link.None, shelf = shelf.copy(fetching = Fetching(NEXT, 0.4f))) to Sheet.Versions,
            inCar.copy(stage = Stage.NoCable, link = Link.None,
                shelf = Shelf(trouble = tr("Список не обновился: нет интернета", "The list was not updated: no internet"))) to Sheet.Versions,
            inCar.copy(stage = Stage.NoCable, link = Link.None) to Sheet.Car,
        ) + if (BuildConfig.EXPERIMENTAL) sticks else emptyList()

        /** Only in the experimental edition. */
        private val sticks: List<Pair<Ui, Sheet?>> get() = listOf(
            inCar.copy(stage = Stage.NoCable, link = Link.None) to null,
            inCar.copy(stage = Stage.NoCable, link = Link.None) to Sheet.Stick,
            inCar.copy(stage = Stage.NoCable, link = Link.None, stick = StickState(Drive("1234-5678", "SanDisk"))) to Sheet.Stick,
            inCar.copy(stage = Stage.NoCable, link = Link.None, stick = StickState(Drive("1234-5678", "SanDisk"), written = true, uncoded = true)) to Sheet.Stick,
            inCar.copy(stage = Stage.NoCable, link = Link.None, stick = StickState(Drive("1234-5678", "SanDisk"),
                trouble = tr("Не получилось: флешка записала не то, что нужно. Попробуй другую",
                    "That did not work: the stick did not keep what was written. Try another one"))) to Sheet.Stick,
            onAir.copy(stage = Stage.Joining, link = Link.Joining, access = access.copy(ssid = "BMW ", named = false)) to null,
            inCar.copy(stage = Stage.Ready(bare)) to null,
            inCar.copy(stage = Stage.Ready(bare), stick = StickState(uncoded = true)) to null,
            inCar.copy(stage = Stage.NoCable, link = Link.None, coding = Coding("feasible",
                tr("Эта голова не подписывает и не блокирует кодировку.", "This head unit does not sign or lock its coding."),
                tr("Включить REMOTE_HMI с телефона выглядит возможным.", "Switching REMOTE_HMI from the phone looks possible."),
                "01 02 00 04 00 06", "coding probe: feasible\n")) to Sheet.Stick,
            inCar.copy(stage = Stage.NoCable, link = Link.None, coding = Coding("signed",
                tr("Эта голова подписывает кодировку.", "This head unit signs its coding."),
                tr("Нужен ключ из данных BMW. Поставь через SRM.", "Needs a key from BMW's data. Use the SRM option."),
                null, "coding probe: signed\n")) to Sheet.Stick,
            inCar.copy(stage = Stage.NotLoaded(bare)) to null,
            inCar.copy(stage = Stage.NotLoaded(bare), stick = StickState(uncoded = true)) to null,
        )

        fun wireless(stop: String?, status: StepStatus, note: String, advice: String): Wireless {
            val done = listOf("version" to tr("Версия плагина", "Plug-in version") to NEW,
            "switches" to tr("Настройки в iDrive",
                "Settings in iDrive") to tr("Отмечено телефонов: 1.",
                "Phones ticked: 1."),
                "stick" to tr("Свисток", "Wi-Fi stick") to "Mercusys MA30N (2c4e:010a)",
                "network" to tr("Сеть Wi-Fi", "Wi-Fi network") to tr("«BMW 12345», канал 36.", "\"BMW 12345\", channel 36."),
                "bluetooth" to tr("Bluetooth головы",
                    "The head unit's Bluetooth") to tr("Голова предлагает телефону Android Auto.",
                    "The head unit offers Android Auto to the phone."),
                "phone" to tr("Ответ телефона",
                    "The phone's answer") to tr("Телефон получил имя сети и пароль.",
                    "The phone got the network's name and password."),
                "joined" to tr("Телефон в сети",
                    "The phone in the network") to tr("Подключён, адрес получил.",
                    "Connected, has an address."),
                "session" to "Android Auto" to tr("Работает.", "Running."))
            val reached = done.indexOfFirst { it.first.first == stop }.takeIf { it >= 0 } ?: done.size
            val steps = done.mapIndexed { index, (name, text) ->
                when {
                    index < reached -> Step(name.first, name.second, StepStatus.Ok, text, "")
                    index == reached -> Step(name.first, name.second, status, note, advice)
                    else -> Step(name.first, name.second, StepStatus.Wait, "", "")
                }
            }
            return Wireless(steps, stop, "BMW 12345", if (reached > 3) "k3v9x2m7q4w8t5zd" else null)
        }
    }
}
