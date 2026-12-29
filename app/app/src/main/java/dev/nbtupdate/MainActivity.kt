package dev.nbtupdate

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val model: UpdateModel by viewModels()

    /** Refused or not, the check goes on: without it only the phone's own side stays unknown. */
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) refreshCarServices(this)
    }

    private val saveOnStick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.writeStick(it.data?.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadLanguage(this)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        // A phone that falls asleep in the middle cuts the transfer off
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val actions = Actions(
            look = model::look, install = model::install, reboot = model::reboot, saveLogs = model::saveLogs,
            findLogs = model::findLogs, fillIn = model::fillIn, speak = model::speak, examine = model::examine,
            askForBluetooth = ::askForBluetooth,
            connectTo = model::connectTo, travel = model::travel, joinAgain = model::joinAgain,
            connectWifi = model::connectWifi, wifiSettings = { open(Intent(Settings.ACTION_WIFI_SETTINGS)) },
            openWifi = model::openWifi, closeWifi = model::closeWifi, restart = model::restart,
            bluetoothSettings = { open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }, networkSettings = ::openNetworkSettings,
            sharingSettings = { open(Intent("android.settings.TETHER_SETTINGS"), Intent(Settings.ACTION_WIRELESS_SETTINGS)) },
            vpnSettings = { open(Intent(Settings.ACTION_VPN_SETTINGS)) },
            askGitHub = model::askGitHub, choose = model::choose, browse = { open(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
            watchDrives = model::watchDrives, writeStick = ::writeStick, setUncoded = model::setUncoded,
            readCoding = model::readCoding, goBack = model::goBack, remove = model::remove,
            readSettings = model::readSettings, setGain = model::setGain, setLogging = model::setLogging,
            copy = ::copy, share = ::share, noticeShown = model::noticeShown,
        )
        setContent {
            val ui by model.ui.collectAsStateWithLifecycle()
            BackHandler(enabled = ui.stage is Stage.Installing) {}
            AppTheme { UpdateScreen(ui, actions) }
        }
    }

    override fun onStart() {
        super.onStart()
        // The app may have been in the background for days
        model.askGitHub()
    }

    private fun writeStick() {
        val stick = model.ui.value.stick
        if (stick.file != null) return model.writeStick(stick.file)
        try {
            saveOnStick.launch(saveOn(stick.drive, UPDATE_FILE))
        } catch (_: ActivityNotFoundException) {
            // A phone without Android's file picker has no other way to a USB stick either
        }
    }

    private fun askForBluetooth() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val name = Manifest.permission.BLUETOOTH_CONNECT
        if (checkSelfPermission(name) != PackageManager.PERMISSION_GRANTED) permission.launch(name)
    }

    /** The page with the Ethernet item: Samsung lets only system apps open the Ethernet page itself. */
    private fun openNetworkSettings() = open(
        Intent().setClassName("com.android.settings", "com.android.settings.Settings\$WirelessSettingsActivity"),
        Intent(Settings.ACTION_WIRELESS_SETTINGS),
    )

    /** The first page that this phone has and lets an ordinary app open. */
    private fun open(vararg pages: Intent) {
        for (page in pages.toList() + Intent(Settings.ACTION_SETTINGS)) {
            try {
                return startActivity(page)
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
    }

    private fun copy(text: String) =
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("NBT Update", text))

    private fun share(file: Uri) {
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, file)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, null))
    }
}
