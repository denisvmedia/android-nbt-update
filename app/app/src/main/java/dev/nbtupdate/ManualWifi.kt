package dev.nbtupdate

/** The two passwords belong to different services. A one-time connection needs only the head unit login. */
internal data class ManualWifi(
    val user: String = "admin",
    val password: String = "",
    val port: String = "8000",
    val rememberNetwork: Boolean = false,
    val ssid: String = "",
    val key: String = "",
) {
    val portNumber get() = port.toIntOrNull()?.takeIf { it in 1..65535 }
    val validName get() = ssid.isNotBlank() && ssid.toByteArray().size <= 32 && '\u0000' !in ssid
    val validKey get() = key.length in 8..63 && key.all { it in ' '..'~' }

    fun login(): WifiAccess? {
        val number = portNumber ?: return null
        if (user.isBlank() || password.isBlank()) return null
        if (rememberNetwork && (!validName || !validKey)) return null
        return WifiAccess(if (rememberNetwork) ssid else "", if (rememberNetwork) key else "",
            CAR_WIFI + "1", number, user.trim(), password, manual = true)
    }
}
