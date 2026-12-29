package dev.nbtupdate

import org.json.JSONObject

/** Where the head unit is. The defaults fit a unit whose SSH was opened with UPD01234.bin. */
data class Target(
    val host: String = "169.254.199.99", val port: Int = 31, val password: String = "", val user: String = "root",
) {
    /** An address in the car's own network, reached only over the ENET cable. */
    val inCar get() = host.startsWith(CAR_NET)
}

const val CAR_NET = "169.254."
const val CAR_WIFI = "192.168.105."

/** How the phone reaches the head unit. */
enum class Road { Cable, Wifi }

/** Changing only the login must not drop an active Wi-Fi request. */
data class WifiNetwork(val ssid: String, val key: String, val named: Boolean, val requestOnly: Boolean)

/** The car's network and the login of the head unit in it, see access.py. named: false while only the beginning of the
 *  network's name is known, after an installation from a USB stick. */
data class WifiAccess(
    val ssid: String, val key: String, val host: String, val port: Int, val user: String, val password: String,
    val named: Boolean = true,
    /** A login supplied for this Wi-Fi network must not be reused on a cable or written to a USB stick. */
    val manual: Boolean = false,
) {
    val target get() = Target(host, port, password, user)
    /** Empty network fields mean the owner joined the network in Android. Never persist that session. */
    val joinedOnly get() = ssid.isEmpty()
    val network get() = WifiNetwork(ssid, key, named, requestOnly = manual && !joinedOnly)

    /** For the user. */
    val name get() = if (named) ssid else "${ssid.trim()} …"

    fun json(): JSONObject = JSONObject().put("ssid", ssid).put("key", key).put("host", host).put("port", port)
        .put("user", user).put("password", password).put("named", named).put("manual", manual)

    companion object {
        fun from(json: JSONObject) = WifiAccess(json.getString("ssid"), json.getString("key"), json.getString("host"),
            json.getInt("port"), json.getString("user"), json.getString("password"), json.optBoolean("named", true),
            json.optBoolean("manual", false))
    }
}

sealed interface Link {
    data object None : Link

    /** An adapter is plugged in, but Android has no Ethernet network: no cable signal or no address. */
    data object Adapter : Link

    /** Ethernet tethering is on: the phone plays the router and the static address is not used. */
    data object Sharing : Link

    /** There is a network, but a VPN keeps apps from using it. */
    data object Blocked : Link

    /** Over Wi-Fi only: Android is looking for the car's network or asking the user about it. */
    data object Joining : Link

    /** Over Wi-Fi only: the user said no, or the network was not there. */
    data object Refused : Link

    /** Over Wi-Fi only: the car would start Android Auto and close the way in. */
    data object BluetoothOn : Link

    data class Address(val ip: String) : Link {
        val fitsCar get() = ip.startsWith(CAR_NET) || ip.startsWith(CAR_WIFI)
    }
}

/** The way in over Wi-Fi. able: the running version has it; open: switched on; live: it works without another start. */
data class Entry(val able: Boolean = true, val open: Boolean = false, val live: Boolean = false)

data class Slot(val version: String?, val proven: Boolean)

/** What the head unit reports, see read_state() in nbt.py. */
data class Car(
    val running: Char?,
    val booted: Char?,
    val selected: Char,
    val slots: Map<Char, Slot>,
    /** Handed over and waiting: the head unit's loader moves it into the free slot at the next start. */
    val staged: String? = null,
    /** A phone is chosen in Settings > Connections. Since build 127 nothing connects without that. */
    val ticked: Boolean = true,
    /** BMW's software version, "NBT_K15072A". Bug reports ask for it. */
    val software: String? = null,
    /** An NBT EVO, which this app and the plug-in do not support. */
    val evo: Boolean = false,
    /** The plug-in comes in through SRM instead of the coding, see uncoded.py. */
    val srm: Boolean = false,
    val entry: Entry = Entry(),
) {
    val current get() = running?.let { slots[it]?.version }
}

/** The build that is going to be installed. */
data class Pack(val version: String, val files: Int)

sealed interface Stage {
    data object Starting : Stage
    data object NoCable : Stage
    data object NoNetwork : Stage
    data object Sharing : Stage
    data object VpnInTheWay : Stage
    data class WrongAddress(val ip: String) : Stage
    data object BluetoothOn : Stage
    data object Joining : Stage
    data object NoWifi : Stage
    data object Searching : Stage
    data object Silent : Stage
    data object NeedPassword : Stage
    data class Ready(val car: Car) : Stage
    data class Installing(val done: Int, val total: Int, val file: String) : Stage
    data object Interrupted : Stage

    /** Handed over. refused: a reboot was asked for and did not happen. */
    data class NeedsReboot(val refused: Boolean = false) : Stage

    /** Handed over and restarted, but no plug-in runs: most likely the head unit is not coded. */
    data class NotLoaded(val car: Car) : Stage

    /** proving: the new version runs, its 2 minutes are not over yet. */
    data class Restarting(val since: Long, val proving: Boolean = false, val slow: Boolean = false) : Stage
    data class Done(val car: Car, val fresh: Boolean) : Stage
    data class FellBack(val car: Car) : Stage
    /** step: where it stopped, as in InstrumentPanel. */
    data class Failed(val detail: String, val step: Int) : Stage

    /** The plug-in was removed and the head unit restarted. */
    data object Removed : Stage
}

/** file: what the notice is about; it can be sent from there. */
data class Notice(val text: String, val file: android.net.Uri? = null)

enum class StepStatus { Ok, Bad, Wait }

data class Step(val id: String, val title: String, val status: StepStatus, val note: String, val advice: String)

/** How far Android Auto over Wi-Fi got, see wireless.py. stop: the step to look at, null when it runs. */
data class Wireless(val steps: List<Step>, val stop: String?, val ssid: String?, val password: String?)

/** What reading the car's coding found, see coding.py. verdict: feasible, signed, locked or unknown. */
data class Coding(val verdict: String, val headline: String, val detail: String, val remoteHmi: String?, val report: String)

/** Plug-in settings the app can change, see bridge.py. gain: dB, a multiple of 3 in -24..24 (0 is the default). */
data class Settings(val gain: Int, val logging: Boolean)

data class Ui(
    val stage: Stage = Stage.Starting,
    val link: Link = Link.None,
    /** The head unit at the end of the cable; the user may change it. */
    val cable: Target = Target(),
    val road: Road = Road.Cable,
    /** Known once the way in over Wi-Fi was switched on from this phone. */
    val access: WifiAccess? = null,
    /** A manual login, kept separate until the head unit accepts it. */
    val pendingWifi: WifiAccess? = null,
    /** The switch is being turned right now. */
    val switching: Boolean = false,
    val pack: Pack? = null,
    /** A transfer was cut off. The head unit ignores what is there of it. */
    val resume: Boolean = false,
    val log: List<String> = emptyList(),
    val savingLogs: Boolean = false,
    val wireless: Wireless? = null,
    val wirelessTrouble: String? = null,
    val notice: Notice? = null,
    val book: CarBook = CarBook(),
    /** The archives in Downloads, newest first. */
    val logs: List<SavedLogs> = emptyList(),
    val shelf: Shelf = Shelf(),
    val stick: StickState = StickState(),
    /** The read of the car's coding, and whether one is running. */
    val coding: Coding? = null,
    val codingBusy: Boolean = false,
    /** The plug-in settings read from the head unit. */
    val settings: Settings? = null,
) {
    val wifi get() = (pendingWifi ?: access)?.takeIf { road == Road.Wifi }
    val target get() = wifi?.target ?: cable

    fun tryWifi(login: WifiAccess): Ui = copy(
        road = Road.Wifi, pendingWifi = login, settings = null,
        link = if (wifi?.network == login.network) link else Link.Joining,
    )

    fun verifiedWifi(): Ui {
        val login = pendingWifi ?: return this
        if (road != Road.Wifi || login.joinedOnly) return this
        return copy(access = login, pendingWifi = null)
    }

    /** Not while files are on their way or the head unit starts: the other build would be compared with this one. */
    val mayChangePack get() = pack != null && shelf.fetching == null && stage !is Stage.Installing && stage !is Stage.Restarting
}

/** "2026.12.21.126-5901f8ab" as a date and a build number; anything else as it is. */
fun versionParts(version: String): Pair<String, String?> {
    val match = Regex("""^(\d{4})\.(\d\d)\.(\d\d)(?:\.(\d+))?""").find(version) ?: return version to null
    val (year, month, day, build) = match.destructured
    val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val name = months.getOrNull(month.toInt() - 1) ?: return version to null
    return tr("$day.$month.$year", "$name ${day.toInt()}, $year") to build.ifEmpty { null }?.let { tr("сборка $it", "build $it") }
}
