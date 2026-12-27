package dev.nbtupdate

import android.content.Context
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class Trouble { Unreachable, Password, Unsupported, Dropped, Other }

sealed interface Reply<out T> {
    data class Ok<T>(val value: T) : Reply<T>
    data class Failed(val trouble: Trouble, val detail: String) : Reply<Nothing>
}

/** Called by bridge.py, which looks the methods up by name. */
class Sink(private val onLine: (String) -> Unit, private val onProgress: (Int, Int, String) -> Unit) {
    fun line(text: String) = onLine(text)
    fun progress(done: Int, total: Int, file: String) = onProgress(done, total, file)
}

/** The Python installer that comes with each release. One thread: its calls block and must not overlap. */
class HeadUnit(private val context: Context, private val onLine: (String) -> Unit) {
    private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private lateinit var bridge: PyObject

    /** Checks this release and works with it from now on. Throws when it is no good, and the one before stays. */
    suspend fun load(archive: File): Pack = withContext(thread) {
        if (!Python.isStarted()) Python.start(AndroidPlatform(context))
        bridge = Python.getInstance().getModule("bridge")
        bridge.callAttr("speak", language.code)
        val pack = JSONObject(
            bridge.callAttr("prepare", archive.path, File(context.filesDir, "package").path).toString(),
        )
        Pack(pack.getString("version"), pack.getInt("files"))
    }

    suspend fun state(target: Target): Reply<Car> = call("state", target) { json ->
        val slots = json.getJSONObject("slots")
        Car(
            running = json.slot("running"),
            booted = json.slot("booted"),
            selected = json.slot("selected") ?: 'a',
            slots = listOf('a', 'b').associateWith { name ->
                val slot = slots.getJSONObject(name.toString())
                Slot(if (slot.isNull("version")) null else slot.getString("version"), slot.getBoolean("proven"))
            },
            staged = json.text("staged"),
            ticked = json.getBoolean("ticked"),
            software = json.text("software"),
            evo = json.optBoolean("evo", false),
            srm = json.optBoolean("srm", false),
            entry = json.getJSONObject("access").let {
                Entry(it.getBoolean("able"), it.getBoolean("open"), it.getBoolean("live"))
            },
        )
    }

    /** withoutCoding: into a head unit that has no REMOTE_HMI. The answer is then the way in after the restart. */
    suspend fun install(
        target: Target, withoutCoding: Boolean, onProgress: (Int, Int, String) -> Unit,
    ): Reply<WifiAccess?> = call("install", target, Sink(onLine, onProgress), withoutCoding) { json ->
        json.optJSONObject("access")?.let(WifiAccess::from)
    }

    suspend fun reboot(target: Target): Reply<Unit> = call("reboot", target, sink()) {}

    /** Queue the plug-in's removal; it is gone after the next restart. */
    suspend fun uninstall(target: Target): Reply<Unit> = call("uninstall", target, sink()) {}

    /** Choose which slot the head unit starts next. The restart is a separate step. */
    suspend fun selectSlot(target: Target, slot: Char): Reply<Unit> =
        call("select_slot", target, slot.toString(), sink()) {}

    /** What a bug report asks about the car, see about.py. */
    suspend fun car(target: Target): Reply<Map<String, String>> = call("car", target) { json ->
        val known = json.getJSONArray("known")
        List(known.length()) { known.getJSONArray(it) }.associate { it.getString(0) to it.getString(1) }
    }

    suspend fun speak(language: Language) = withContext(thread) { bridge.callAttr("speak", language.code) }

    suspend fun openWifi(target: Target): Reply<WifiAccess> = call("open_wifi", target, sink(), read = WifiAccess::from)

    suspend fun closeWifi(target: Target): Reply<Unit> = call("close_wifi", target, sink()) {}

    /** The plug-in settings the app can change. */
    suspend fun settings(target: Target): Reply<Settings> =
        call("settings", target) { Settings(it.getInt("gain"), it.getBoolean("logging")) }

    suspend fun setGain(target: Target, db: Int): Reply<Unit> = call("set_gain", target, db, sink()) {}

    suspend fun setLogging(target: Target, on: Boolean): Reply<Unit> = call("set_logging", target, on, sink()) {}

    /** Reads the car's coding over the cable, read only. Needs no head unit login: it talks to the gateway. */
    suspend fun coding(): Reply<Coding> = withContext(thread) {
        val json = JSONObject(bridge.callAttr("coding_probe").toString())
        if (json.getBoolean("ok")) {
            Reply.Ok(Coding(json.getString("verdict"), json.getString("headline"), json.getString("detail"),
                if (json.isNull("remote_hmi")) null else json.getString("remote_hmi"), json.getString("report")))
        } else {
            val trouble = Trouble.entries.first { it.name.equals(json.getString("kind"), ignoreCase = true) }
            Reply.Failed(trouble, json.getString("detail"))
        }
    }

    /** The full name of the car's network and its password. */
    suspend fun network(target: Target): Reply<Pair<String, String>?> = call("network", target) { json ->
        json.text("ssid")?.let { ssid -> json.text("key")?.let { ssid to it } }
    }

    /** With the login of an earlier stick, if there is one: that stick may be in the car already. */
    suspend fun updateFile(file: File, before: WifiAccess?, srm: Boolean): UpdateFile = withContext(thread) {
        val answer = bridge.callAttr("update_file", file.path, before?.password ?: "", before?.key ?: "", srm)
        val json = JSONObject(answer.toString())
        UpdateFile(file, json.getString("name"), json.getString("sha256"), WifiAccess.from(json.getJSONObject("access")))
    }

    suspend fun wireless(target: Target, facts: String): Reply<Wireless> = call("wireless", target, facts) { json ->
        val steps = json.getJSONArray("steps")
        Wireless(
            steps = List(steps.length()) { index ->
                val step = steps.getJSONObject(index)
                Step(step.getString("id"), step.getString("title"),
                    StepStatus.entries.first { it.name.equals(step.getString("status"), ignoreCase = true) },
                    step.getString("note"), step.getString("advice"))
            },
            stop = json.text("stop"), ssid = json.text("ssid"), password = json.text("password"),
        )
    }

    suspend fun logs(target: Target, folder: File, facts: String): Reply<File> =
        call("logs", target, folder.path, facts, sink()) { File(it.getString("file")) }

    private fun sink() = Sink(onLine) { _, _, _ -> }

    private suspend fun <T> call(
        name: String, target: Target, vararg more: Any, read: (JSONObject) -> T,
    ): Reply<T> = withContext(thread) {
        val json = JSONObject(bridge.callAttr(name, target.host, target.port, target.user, target.password, *more).toString())
        if (json.getBoolean("ok")) {
            Reply.Ok(read(json))
        } else {
            val trouble = Trouble.entries.first { it.name.equals(json.getString("kind"), ignoreCase = true) }
            Reply.Failed(trouble, json.getString("detail"))
        }
    }

    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key)

    private fun JSONObject.slot(key: String): Char? =
        if (isNull(key)) null else getString(key).firstOrNull()?.takeIf { it == 'a' || it == 'b' }
}
