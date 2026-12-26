package dev.nbtupdate

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

private const val ANDROID_AUTO = "com.google.android.projection.gearhead"

/** The service a car offers over Bluetooth when it can run Android Auto over Wi-Fi. */
private const val WIRELESS_SERVICE = "4de17a00-52cb-11e6-bdf4-0800200c9a66"

private fun bluetooth(context: Context) = context.getSystemService(BluetoothManager::class.java)?.adapter

fun bluetoothOn(context: Context) = bluetooth(context)?.isEnabled == true

/** The paired BMWs; null when the user has not let the app see paired devices. */
@SuppressLint("MissingPermission")
private fun pairedCars(context: Context): List<BluetoothDevice>? = try {
    val paired = bluetooth(context)?.bondedDevices.orEmpty()
    paired.filter { it.name.orEmpty().startsWith("BMW", ignoreCase = true) }
} catch (_: SecurityException) {
    null
}

/** The phone's side for wireless.py, as JSON. Names of other devices and all Bluetooth addresses stay out of it. */
@SuppressLint("MissingPermission")
fun phoneFacts(context: Context): String = JSONObject().apply {
    put("phone", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
    put("android_auto", androidAuto(context) ?: JSONObject.NULL)
    bluetooth(context)?.let { put("bluetooth", it.isEnabled) }
    // With Bluetooth off the list of paired devices is empty and would say nothing
    val cars = pairedCars(context)?.takeIf { bluetooth(context)?.isEnabled == true } ?: return@apply
    put("cars", JSONArray(cars.map { car ->
        val wireless = car.uuids.orEmpty().any { it.toString() == WIRELESS_SERVICE }
        JSONObject().put("name", car.name).put("wireless", wireless)
    }))
}.toString()

/** Android keeps the list of services from the day of pairing; this asks the car for today's. */
@SuppressLint("MissingPermission")
fun refreshCarServices(context: Context) = pairedCars(context).orEmpty().forEach { car ->
    try {
        car.fetchUuidsWithSdp()
    } catch (_: SecurityException) {
    }
}

private fun androidAuto(context: Context): String? = try {
    val found = context.packageManager.getPackageInfo(ANDROID_AUTO, 0)
    found.versionName.takeIf { found.applicationInfo?.enabled == true }
} catch (_: PackageManager.NameNotFoundException) {
    null
}
