package dev.nbtupdate

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A release of the plug-in on GitHub. notes: what its authors wrote about it, in Markdown. */
data class Release(
    val version: String, val preview: Boolean, val notes: String, val page: String,
    val archive: String, val size: Long, val sha256: String,
)

data class Fetching(val version: String, val part: Float)

/** What GitHub has, the newest first. asked: when it answered last. */
data class Shelf(
    val releases: List<Release> = emptyList(), val asked: Long = 0, val asking: Boolean = false,
    val fetching: Fetching? = null, val trouble: String? = null,
) {
    /** The newest release, if it is newer than this version. */
    fun news(version: String) = releases.firstOrNull()?.takeIf { newer(it.version, version) }

    fun preview(version: String) = releases.any { it.preview && same(it.version, version) }
}

/** "2026.12.25.161-f2580048": the date and the build count, the commit behind them does not. */
private fun numbers(version: String) = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

fun newer(one: String, other: String): Boolean {
    val pairs = numbers(one).zip(numbers(other))
    return pairs.firstOrNull { it.first != it.second }?.let { it.first > it.second } ?: (numbers(one).size > numbers(other).size)
}

/** The package's own name for a release may end in "+CLEAN". */
fun same(one: String, other: String?) = one.substringBefore('+') == other?.substringBefore('+')

/** The first build this app knows how to install. */
private const val OLDEST = "2026.12.24.150"
private const val SHOWN = 8

/** GitHub's answer. Releases without an archive for Python or without its checksum are of no use here. */
fun readReleases(answer: String): List<Release> {
    val all = JSONArray(answer)
    return List(all.length()) { all.getJSONObject(it) }.filterNot { it.getBoolean("draft") }.mapNotNull { release ->
        val assets = release.getJSONArray("assets")
        val archive = List(assets.length()) { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith("-python.zip") } ?: return@mapNotNull null
        val digest = archive.optString("digest")
        if (!digest.startsWith("sha256:")) return@mapNotNull null
        Release(
            version = release.getString("tag_name").removePrefix("v"), preview = release.getBoolean("prerelease"),
            notes = release.optString("body"), page = release.getString("html_url"),
            archive = archive.getString("browser_download_url"), size = archive.getLong("size"),
            sha256 = digest.removePrefix("sha256:"),
        )
    }.filterNot { newer(OLDEST, it.version) }
        .sortedWith { one, other -> if (newer(one.version, other.version)) -1 else if (newer(other.version, one.version)) 1 else 0 }
        .take(SHOWN)
}

/** Finds releases, downloads one, and remembers which one the user wants instead of the build inside the app. */
class Releases(private val context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val saved = context.getSharedPreferences("releases", Context.MODE_PRIVATE)
    private val folder = File(context.filesDir, "releases")
    private val answer = File(folder, "github.json")

    /** The build that came with the app. */
    val bundled = BuildConfig.VERSION_NAME.substringBefore('+')

    /** What GitHub said last time, for a garage without reception. */
    suspend fun remembered(): Shelf = withContext(Dispatchers.IO) {
        try {
            if (answer.exists()) Shelf(readReleases(answer.readText()), answer.lastModified()) else Shelf()
        } catch (_: JSONException) {
            Shelf()
        }
    }

    /** Something with internet, whatever the app itself is bound to: the car's networks have none. */
    @Suppress("DEPRECATION")
    private fun internet(): Network? = (listOfNotNull(connectivity.activeNetwork) + connectivity.allNetworks).firstOrNull {
        val able = connectivity.getNetworkCapabilities(it) ?: return@firstOrNull false
        able.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            able.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Says so each time the phone gets online. */
    fun online(): Flow<Unit> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }
        }
        val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        connectivity.registerNetworkCallback(request, callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }

    private suspend fun <T> request(url: String, read: suspend (HttpURLConnection) -> T): T = withContext(Dispatchers.IO) {
        val network = internet() ?: throw IOException(tr("нет интернета", "no internet"))
        val connection = network.openConnection(URL(url)) as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "android-nbt-update")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException(tr("GitHub ответил ${connection.responseCode}", "GitHub answered ${connection.responseCode}"))
            }
            read(connection)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun ask(): List<Release> = request(BuildConfig.RELEASES) { connection ->
        val text = connection.inputStream.use { it.readBytes().decodeToString() }
        val found = try {
            readReleases(text)
        } catch (e: JSONException) {
            throw IOException(tr("непонятный ответ GitHub", "GitHub's answer makes no sense"), e)
        }
        folder.mkdirs()
        answer.writeText(text)
        found
    }

    /** The release's archive, checked against the checksum GitHub has for it. */
    suspend fun fetch(release: Release, onPart: (Float) -> Unit): File {
        val target = File(folder, "${release.version}.zip")
        val part = File(folder, "part")
        request(release.archive) { connection ->
            val digest = MessageDigest.getInstance("SHA-256")
            folder.mkdirs()
            connection.inputStream.use { source ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = source.read(buffer)
                        if (count < 0) break
                        out.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        done += count
                        onPart((done / release.size.toFloat()).coerceAtMost(1f))
                    }
                }
            }
            if (digest.digest().joinToString("") { "%02x".format(it) } != release.sha256) {
                part.delete()
                throw IOException(tr("файл пришёл повреждённым, попробуй ещё раз", "the file arrived damaged, try again"))
            }
            if (!part.renameTo(target)) throw IOException(tr("нет места для файла", "no room for the file"))
        }
        return target
    }

    /** The archive inside the app, as a file. */
    suspend fun fromApp(): File = withContext(Dispatchers.IO) {
        File(context.cacheDir, "$bundled.zip").also { file ->
            context.assets.open("release.zip").use { source -> file.outputStream().use(source::copyTo) }
        }
    }

    /** The user's own choice, until a newer app brings a newer build. */
    fun chosen(): File? {
        val version = saved.getString("chosen", null) ?: return null
        if (saved.getString("instead_of", null) != bundled && newer(bundled, version)) return null
        return File(folder, "$version.zip").takeIf { it.exists() }
    }

    /** From now on this one, null for the build inside the app. Other downloads are not needed any more. */
    fun choose(version: String?) {
        val own = version?.takeIf { it != bundled }
        saved.edit().putString("chosen", own).putString("instead_of", bundled).apply()
        folder.listFiles { file -> file.name.endsWith(".zip") && file.name != "$own.zip" }?.forEach { it.delete() }
    }
}
