package dev.nbtupdate

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Finds out by itself where the update stands and moves the screen along; the user only starts the changes. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class UpdateModel(private val app: Application) : AndroidViewModel(app) {
    private val store = AccessStore(app)
    private val books = CarBookStore(app)
    private val releases = Releases(app)
    private val state = MutableStateFlow(Ui(access = store.load(), book = books.load()))
    val ui = state.asStateFlow()

    private val headUnit = HeadUnit(app) { line -> state.update { it.copy(log = (it.log + line).takeLast(LOG_LINES)) } }
    /** Goes up to ask Android for the car's network once more. */
    private val attempt = MutableStateFlow(0)
    private var search: Job? = null
    private var examination: Job? = null
    private var drives: Job? = null

    /** No plug-in runs in this car yet. Only then there is a question whether it is coded. */
    private var bare = false

    /** This app has restarted the head unit since the last transfer. */
    private var restarted = false

    /** An install or a reboot. While it runs, a change of the link must not restart the search. */
    private var work: Job? = null
    private val working get() = work?.isActive == true

    init {
        viewModelScope.launch {
            val shelf = releases.remembered()
            state.update { it.copy(shelf = shelf) }
            val pack = try {
                firstPack()
            } catch (e: Exception) {
                return@launch show(Stage.Failed(
                    tr("Пакет в приложении не читается: ${e.message}",
                        "The package in the app cannot be read: ${e.message}"), step = 0))
            }
            take(pack)
            launch { releases.online().collect { askGitHub() } }
            val network = state.map { it.wifi?.network }
            combine(network.distinctUntilChanged(), attempt) { wifi, _ -> wifi }.flatMapLatest { wifi ->
                val links = if (wifi == null) ethernetLink(app) else carWifiLink(app, wifi)
                links.map { wifi to it }
            }.collect { (wifi, link) ->
                if (wifi != state.value.wifi?.network) return@collect
                state.update { it.copy(link = link) }
                if (!working) look()
            }
        }
    }

    /** The build the user chose, or the one inside the app. */
    private suspend fun firstPack(): Pack {
        val chosen = releases.chosen() ?: return headUnit.load(releases.fromApp())
        return try {
            headUnit.load(chosen)
        } catch (_: Exception) {
            releases.choose(null)
            headUnit.load(releases.fromApp())
        }
    }

    private fun take(pack: Pack) = state.update { it.copy(pack = pack, log = it.log + tr(
        "Пакет ${pack.version}, файлов: ${pack.files}", "Package ${pack.version}, ${pack.files} files")) }

    /** Looks for new releases, not more often than once an hour unless the user wants it now. */
    fun askGitHub(now: Boolean = false) {
        // Before that the list from last time is not there yet, and online() asks right after it
        if (state.value.pack == null) return
        val shelf = state.value.shelf
        val late = System.currentTimeMillis() - shelf.asked !in 0..ASK_GITHUB_AGAIN
        if (shelf.asking || !now && !late) return
        viewModelScope.launch {
            shelve { it.copy(asking = true, trouble = null) }
            try {
                val found = releases.ask()
                shelve { it.copy(releases = found, asked = System.currentTimeMillis(), asking = false) }
            } catch (e: IOException) {
                shelve { it.copy(asking = false, trouble = tr("Список не обновился: ${e.message}",
                    "The list was not updated: ${e.message}")) }
            }
        }
    }

    /** This release instead of the one the app has now. Nothing happens in the car yet. */
    fun choose(release: Release) {
        if (!state.value.mayChangePack || working) return
        viewModelScope.launch {
            shelve { it.copy(fetching = Fetching(release.version, 0f), trouble = null) }
            try {
                val archive = if (release.version == releases.bundled) releases.fromApp()
                else releases.fetch(release) { part -> shelve { it.copy(fetching = Fetching(release.version, part)) } }
                val pack = headUnit.load(archive)
                releases.choose(release.version)
                take(pack)
                val build = versionParts(pack.version).second ?: pack.version
                state.update { it.copy(shelf = it.shelf.copy(fetching = null), notice = Notice(
                    tr("Теперь в приложении $build", "The app now has $build"))) }
                look()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                shelve { it.copy(fetching = null, trouble = tr("Не получилось: ${e.message}", "That did not work: ${e.message}")) }
            }
        }
    }

    private fun shelve(change: (Shelf) -> Shelf) = state.update { it.copy(shelf = change(it.shelf)) }

    /** From the cable to the head unit's versions; keeps asking until the head unit answers. */
    fun look() {
        search?.cancel()
        search = viewModelScope.launch {
            val link = state.value.link
            if (state.value.road == Road.Wifi) {
                when (link) {
                    Link.BluetoothOn -> return@launch show(Stage.BluetoothOn)
                    Link.Refused -> return@launch show(Stage.NoWifi)
                    Link.Blocked -> return@launch show(Stage.VpnInTheWay)
                    is Link.Address -> if (!link.ip.startsWith(CAR_WIFI)) return@launch show(Stage.Joining)
                    else -> return@launch show(Stage.Joining)
                }
            } else if (state.value.target.inCar) {
                when (link) {
                    Link.None -> return@launch show(Stage.NoCable)
                    Link.Adapter -> return@launch show(Stage.NoNetwork)
                    Link.Sharing -> return@launch show(Stage.Sharing)
                    Link.Blocked -> return@launch show(Stage.VpnInTheWay)
                    // Still the other road's, its own first report is on the way
                    Link.Joining, Link.Refused, Link.BluetoothOn -> return@launch show(Stage.NoCable)
                    is Link.Address -> if (!link.fitsCar) return@launch show(Stage.WrongAddress(link.ip))
                }
            }
            if (state.value.stage != Stage.Silent) show(Stage.Searching)
            while (true) {
                when (val reply = ask()) {
                    is Reply.Ok -> return@launch settle(reply.value)
                    is Reply.Failed -> when (reply.trouble) {
                        Trouble.Password -> return@launch show(Stage.NeedPassword)
                        Trouble.Unsupported -> return@launch show(Stage.Failed(reply.detail, step = 0))
                        else -> show(Stage.Silent)
                    }
                }
                delay(ASK_AGAIN)
            }
        }
    }

    /** What the head unit says. Over the cable it may only answer on the plug-in's own port: an installation without
     *  coding closes port 31 when HU Tool has opened it. */
    private suspend fun ask(): Reply<Car> {
        val now = state.value
        val reply = headUnit.state(now.target)
        val silent = reply is Reply.Failed && (reply.trouble == Trouble.Unreachable || reply.trouble == Trouble.Dropped)
        if (!silent || now.road != Road.Cable || now.access == null || now.access.manual) return reply
        val other = now.access.target.copy(host = now.cable.host)
        if (other == now.cable) return reply
        val second = headUnit.state(other)
        if (second is Reply.Ok) state.update { it.copy(cable = other) }
        return if (second is Reply.Ok) second else reply
    }

    private suspend fun settle(car: Car) {
        val now = state.value
        val verified = now.verifiedWifi()
        if (verified !== now) {
            store.save(verified.access)
            state.value = verified
        }
        bare = car.running == null
        writeDown()
        learnName()
        val chosen = car.slots[car.selected]
        val pack = state.value.pack?.version
        when {
            // It was restarted before, or somebody would not look again
            car.staged != null && same(car.staged, pack) && bare && restarted -> show(Stage.NotLoaded(car))
            car.staged != null && same(car.staged, pack) -> show(Stage.NeedsReboot())
            chosen?.version == null || pack == null || !same(chosen.version, pack) -> show(Stage.Ready(car))
            car.running == car.selected && chosen?.proven == true -> show(Stage.Done(car, fresh = false))
            car.booted != null && car.booted != car.selected -> show(Stage.NeedsReboot())
            else -> watch()
        }
    }

    fun install() = work {
        show(Stage.Installing(0, state.value.pack?.files ?: 0, ""))
        val withoutCoding = BuildConfig.EXPERIMENTAL && bare && state.value.stick.uncoded
        val reply = headUnit.install(state.value.target, withoutCoding) { done, total, file ->
            show(Stage.Installing(done, total, file))
        }
        when (reply) {
            is Reply.Ok -> {
                reply.value?.let { access ->
                    store.save(access)
                    state.update { it.copy(access = access) }
                }
                restarted = false
                state.update { it.copy(resume = false) }
                show(Stage.NeedsReboot())
            }
            is Reply.Failed -> when (reply.trouble) {
                Trouble.Dropped, Trouble.Unreachable -> {
                    state.update { it.copy(resume = true) }
                    show(Stage.Interrupted)
                }
                else -> show(Stage.Failed(reply.detail, step = 1))
            }
        }
    }

    fun reboot() = work {
        show(Stage.Restarting(SystemClock.elapsedRealtime()))
        val reply = headUnit.reboot(state.value.target)
        // A link that drops here is the reboot itself
        if (reply is Reply.Failed && reply.trouble != Trouble.Dropped) {
            show(if (reply.trouble == Trouble.Unreachable) Stage.Silent else Stage.Failed(reply.detail, step = 2))
        } else {
            restarted = true
            watch()
        }
    }

    /** A start with nothing to install: it makes the way in over Wi-Fi work. */
    fun restart() = work { rebootAndSettle() }

    /** Start the other slot, to go back to the version there. The app picks a slot that has a version. */
    fun goBack(slot: Char) = work {
        when (val reply = headUnit.selectSlot(state.value.target, slot)) {
            is Reply.Ok -> rebootAndSettle()
            is Reply.Failed -> show(Stage.Failed(reply.detail, step = 2))
        }
    }

    /** Remove the plug-in and restart; the head unit goes back to plain iDrive. */
    fun remove() = work {
        when (val reply = headUnit.uninstall(state.value.target)) {
            is Reply.Ok -> rebootAndSettle(removing = true)
            is Reply.Failed -> show(Stage.Failed(reply.detail, step = 2))
        }
    }

    /** Reboot, then read the head unit until it has settled. removing: wait for the plug-in to be gone instead. */
    private suspend fun rebootAndSettle(removing: Boolean = false) {
        val since = SystemClock.elapsedRealtime()
        show(Stage.Restarting(since))
        val reply = headUnit.reboot(state.value.target)
        if (reply is Reply.Failed && reply.trouble != Trouble.Dropped) {
            return show(if (reply.trouble == Trouble.Unreachable) Stage.Silent else Stage.Failed(reply.detail, step = 2))
        }
        // The old boot still answers for a moment
        withTimeoutOrNull(STILL_UP) { while (ask() is Reply.Ok) delay(ASK_AGAIN) }
        while (true) {
            val car = (ask() as? Reply.Ok)?.value
            if (removing) {
                if (car != null && car.running == null && car.slots.values.all { it.version == null }) return show(Stage.Removed)
            } else if (car?.running != null && (car.entry.live || !car.entry.open)) {
                return settle(car)
            }
            show(Stage.Restarting(since, slow = SystemClock.elapsedRealtime() - since > SLOW))
            delay(ASK_AGAIN)
        }
    }

    /** Until the head unit itself says how the new version did. */
    private suspend fun watch() {
        val since = SystemClock.elapsedRealtime()
        val pack = state.value.pack?.version
        var joins = 0
        while (true) {
            // Android gives up on a network that is not back in time
            if (state.value.road == Road.Wifi && state.value.link == Link.Refused && joins++ < MOST_JOINS) joinAgain()
            val waited = SystemClock.elapsedRealtime() - since
            val car = (ask() as? Reply.Ok)?.value
            val slot = car?.selected
            when {
                // SSH answers long before iDrive loads anything, but not this long
                car != null && car.running == null && bare && waited > NOT_LOADED -> return show(Stage.NotLoaded(car))
                car == null || car.running == null ->
                    show(Stage.Restarting(since, slow = waited > SLOW))
                // Still the boot from before the install
                car.staged != null -> {
                    if (waited > STILL_UP) return show(Stage.NeedsReboot(refused = true))
                    show(Stage.Restarting(since))
                }
                car.slots[slot]?.version.let { it == null || !same(it, pack) } ->
                    return show(Stage.Failed(
                        tr("Голова перезагрузилась, но новую версию не взяла. Работает ${car.current}.",
                            "The head unit restarted but did not take the new version. It runs ${car.current}."), step = 2))
                car.running == slot && car.slots[slot]?.proven == true -> {
                    writeDown()
                    return show(Stage.Done(car, fresh = true))
                }
                car.running == slot ->
                    show(Stage.Restarting(since, proving = true, slow = waited > SLOW))
                // The loader was told to start the new slot and runs the other one: the new version crashed
                car.booted == slot ->
                    return show(Stage.FellBack(car))
                // The slot was chosen in iDrive, its reboot is still to come
                waited > STILL_UP ->
                    return show(Stage.NeedsReboot(refused = true))
            }
            delay(ASK_AGAIN)
        }
    }

    /** Over the cable or, once it was switched on, over the car's Wi-Fi. */
    fun travel(road: Road) {
        if (working || road == state.value.road) return
        search?.cancel()
        state.update { it.copy(road = road, pendingWifi = null, settings = null,
            link = if (road == Road.Wifi) Link.Joining else Link.None) }
        look()
    }

    fun connectWifi(login: WifiAccess) {
        if (working || state.value.switching || state.value.savingLogs) return
        state.update { it.tryWifi(login) }
        if (state.value.link == Link.Refused) joinAgain() else look()
    }

    /** For the next time: asked for by its full name, Android joins the network without a list to choose from. Not used right
     *  away, a new request would drop the connection. */
    private suspend fun learnName() {
        val access = state.value.wifi?.takeIf { !it.named } ?: return
        val (ssid, key) = (headUnit.network(state.value.target) as? Reply.Ok)?.value ?: return
        store.save(access.copy(ssid = ssid, key = key, named = true))
    }

    /** Looks for a USB stick while the page about it is open. */
    fun watchDrives(open: Boolean) {
        drives?.cancel()
        if (!open) return
        drives = viewModelScope.launch {
            while (true) {
                val drive = withContext(Dispatchers.IO) { findDrive(app) }
                // Another stick has nothing on it yet
                stick {
                    if (it.drive == drive) it
                    else if (drive == null) it.copy(drive = null, file = null)
                    else it.copy(drive = drive, written = false, file = null)
                }
                delay(DRIVES_AGAIN)
            }
        }
    }

    /** target: what the user chose on Android's page, null when they went back. */
    fun writeStick(target: Uri?) {
        if (target == null || state.value.stick.writing) return
        viewModelScope.launch {
            stick { it.copy(writing = true, written = false, trouble = null) }
            val file = File(app.cacheDir, "stick.bin")
            val trouble = try {
                // The file always has the plug-in's own user and port
                val before = state.value.access?.takeIf { !it.manual && it.user == "admin" && it.port == 8000 }
                val update = headUnit.updateFile(file, before, state.value.stick.uncoded)
                put(app, update, target)
                val access = before ?: update.access
                store.save(access)
                state.update { it.copy(access = access) }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tr("Не получилось: ${e.message}", "That did not work: ${e.message}")
            } finally {
                file.delete()
            }
            // After a failure the user picks the place again
            stick { it.copy(writing = false, written = trouble == null, trouble = trouble, file = target.takeIf { trouble == null }) }
        }
    }

    /** Reads the plug-in settings from the head unit. */
    fun readSettings() {
        viewModelScope.launch {
            val found = (headUnit.settings(state.value.target) as? Reply.Ok)?.value
            if (found != null) state.update { it.copy(settings = found) }
        }
    }

    /** Set the audio gain (a multiple of 3 in -24..24). Takes effect live. */
    fun setGain(db: Int) = changeSetting({ it.copy(gain = db) }) { headUnit.setGain(state.value.target, db) }

    /** Turn persistent logging on or off. Takes effect after a restart. */
    fun setLogging(on: Boolean) = changeSetting({ it.copy(logging = on) }) { headUnit.setLogging(state.value.target, on) }

    private fun changeSetting(apply: (Settings) -> Settings, write: suspend () -> Reply<Unit>) {
        val now = state.value.settings ?: return
        state.update { it.copy(settings = apply(now)) }      // show it at once
        viewModelScope.launch {
            if (write() is Reply.Failed) {
                state.update { it.copy(settings = now, notice = Notice(tr("Не удалось изменить настройку.",
                    "Could not change the setting."))) }
            }
        }
    }

    /** Reads the car's coding over the cable. Read only; changes nothing in the car. */
    fun readCoding() {
        if (state.value.codingBusy) return
        viewModelScope.launch {
            state.update { it.copy(codingBusy = true) }
            val coding = (headUnit.coding() as? Reply.Ok)?.value
            state.update { ui ->
                ui.copy(codingBusy = false, coding = coding,
                    notice = if (coding == null) Notice(tr("Не удалось прочитать кодировку. Проверь кабель и зажигание.",
                        "Could not read the coding. Check the cable and the ignition.")) else ui.notice)
            }
        }
    }

    /** What is on the stick already was made for the other kind of car. */
    fun setUncoded(uncoded: Boolean) = stick { it.copy(uncoded = uncoded, written = false) }

    private fun stick(change: (StickState) -> StickState) = state.update { it.copy(stick = change(it.stick)) }

    fun joinAgain() = attempt.update { it + 1 }

    fun openWifi() = turn {
        when (val reply = headUnit.openWifi(state.value.target)) {
            is Reply.Ok -> {
                store.save(reply.value)
                state.update { it.copy(access = reply.value) }
                null
            }
            is Reply.Failed -> reply.detail.takeIf { reply.trouble == Trouble.Other } ?: tr("Не получилось: голова не отвечает",
                "That did not work: the head unit does not answer")
        }
    }

    fun closeWifi() = turn {
        when (headUnit.closeWifi(state.value.target)) {
            is Reply.Ok -> {
                store.save(null)
                state.update { it.copy(access = null, pendingWifi = null, road = Road.Cable) }
                tr("Доступ по Wi-Fi выключен. Голова закроет его при следующем запуске.",
                    "Access over Wi-Fi is off. The head unit closes it at its next start.")
            }
            is Reply.Failed -> tr("Не получилось: голова не отвечает",
                "That did not work: the head unit does not answer")
        }
    }

    /** change: what to tell the user, null when the page shows it by itself. */
    private fun turn(change: suspend () -> String?) {
        if (state.value.switching || working) return
        viewModelScope.launch {
            state.update { it.copy(switching = true) }
            val text = change()
            val car = (ask() as? Reply.Ok)?.value
            state.update { ui ->
                val stage = when (val stage = ui.stage) {
                    is Stage.Ready -> car?.let { Stage.Ready(it) }
                    is Stage.Done -> car?.let { stage.copy(car = it) }
                    else -> null
                }
                ui.copy(switching = false, stage = stage ?: ui.stage, notice = text?.let { Notice(it) } ?: ui.notice)
            }
        }
    }

    /** Repeats while the page is open: the user tries things on the phone and in iDrive and watches the steps. */
    fun examine(open: Boolean) {
        examination?.cancel()
        if (!open) return
        examination = viewModelScope.launch {
            state.update { it.copy(wireless = null, wirelessTrouble = null) }
            withContext(Dispatchers.IO) { refreshCarServices(app) }
            while (true) {
                val facts = withContext(Dispatchers.IO) { phoneFacts(app) }
                when (val reply = headUnit.wireless(state.value.target, facts)) {
                    is Reply.Ok -> state.update { it.copy(wireless = reply.value, wirelessTrouble = null) }
                    is Reply.Failed -> state.update { it.copy(wirelessTrouble = tr("Нет связи с головой.",
                        "No connection to the head unit.")) }
                }
                delay(ASK_AGAIN)
            }
        }
    }

    /** Into the phone's record of the car. It must not hold up an update, so it runs beside it. */
    private fun writeDown() = viewModelScope.launch {
        val known = (headUnit.car(state.value.target) as? Reply.Ok)?.value ?: return@launch
        val phone = JSONObject(phoneFacts(app))
        val all = known + listOf("phone", "android_auto").mapNotNull { name ->
            phone.optString(name).takeIf { it.isNotEmpty() && it != "null" }?.let { name to it }
        }
        keep(state.value.book.seen(all, System.currentTimeMillis()))
    }

    fun fillIn(own: Map<String, String>) {
        viewModelScope.launch { keep(state.value.book.copy(own = own)) }
    }

    private suspend fun keep(book: CarBook) {
        state.update { it.copy(book = book) }
        withContext(Dispatchers.IO) { books.save(book) }
    }

    fun findLogs() {
        viewModelScope.launch {
            val logs = withContext(Dispatchers.IO) { savedLogs(app) }
            state.update { it.copy(logs = logs) }
        }
    }

    fun speak(chosen: Language) {
        saveLanguage(app, chosen)
        viewModelScope.launch { if (state.value.pack != null) headUnit.speak(chosen) }
    }

    fun saveLogs() {
        if (state.value.savingLogs) return
        viewModelScope.launch {
            state.update { it.copy(savingLogs = true) }
            val notice = when (val reply = headUnit.logs(state.value.target, app.cacheDir, phoneFacts(app))) {
                is Reply.Ok -> try {
                    val name = reply.value.name
                    Notice(tr("Сохранено в Загрузки: $name", "Saved to Downloads: $name"), moveToDownloads(reply.value))
                } catch (e: IOException) {
                    Notice(tr("Логи не сохранились: ${e.message}", "The logs were not saved: ${e.message}"))
                }
                is Reply.Failed -> Notice(
                    tr("Логи не сохранились: голова не отвечает",
                        "The logs were not saved: the head unit does not answer"))
            }
            state.update { it.copy(savingLogs = false, notice = notice) }
        }
    }

    fun noticeShown() = state.update { it.copy(notice = null) }

    fun connectTo(target: Target) {
        val access = state.value.wifi
        if (access != null) return connectWifi(access.copy(user = target.user, password = target.password))
        state.update { it.copy(cable = target) }
        if (!working) look()
    }

    private fun show(stage: Stage) = state.update { it.copy(stage = stage) }

    private fun work(block: suspend () -> Unit) {
        // The build is being changed right now
        if (state.value.shelf.fetching != null) return
        // Waiting for a reboot may be replaced by another reboot, a transfer may not
        if (working && state.value.stage !is Stage.Restarting) return
        search?.cancel()
        work?.cancel()
        work = viewModelScope.launch { block() }
    }

    private suspend fun moveToDownloads(file: File): Uri = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val resolver = app.contentResolver
        val target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException(tr("нет доступа к Загрузкам", "no access to Downloads"))
        resolver.openOutputStream(target)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            ?: throw IOException(tr("файл не открылся", "the file did not open"))
        file.delete()
        target
    }

    private companion object {
        const val LOG_LINES = 2_000
        const val ASK_AGAIN = 4_000L
        const val ASK_GITHUB_AGAIN = 3_600_000L
        const val STILL_UP = 60_000L
        const val NOT_LOADED = 4 * 60_000L
        const val DRIVES_AGAIN = 1_500L
        const val MOST_JOINS = 5
        const val SLOW = 6 * 60_000L
    }
}
