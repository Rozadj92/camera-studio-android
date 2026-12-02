package hu.camerastudio.phone

object AppConfig {
    const val DEFAULT_SERVER_HOST = "192.168.1.66"
    const val DEFAULT_SERVER_PORT = 3443
    const val AUTO_CONNECT = true
    const val AUTO_DISCOVER_LAN = true
    const val AUTO_START_CAMERA = true
    const val FULLSCREEN_IMMERSIVE = true
    const val KEEP_SCREEN_ON = true
    const val TRUST_SELF_SIGNED_LAN = true
    const val WHITE_BUTTON_TEXT = true
    const val DEFAULT_FACING = "environment"
    const val RECONNECT_INTERVAL_MS = 2500L

    fun buildPhoneUrl(host: String, port: Int): String {
        val cleanHost = host.trim().removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")
        return "https://$cleanHost:$port/phone"
    }

    fun isPrivateLanHost(host: String): Boolean {
        val clean = host.trim().lowercase()
        if (clean == "localhost" || clean == "127.0.0.1" || clean.endsWith(".local")) return true
        val parts = clean.split(".")
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it < 0 || it > 255 }) return false
        return when {
            octets[0] == 10 -> true
            octets[0] == 192 && octets[1] == 168 -> true
            octets[0] == 172 && octets[1] in 16..31 -> true
            else -> false
        }
    }
}
