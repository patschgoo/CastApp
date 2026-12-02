package io.github.patschgoo.castapp.support

import android.content.Context
import android.net.wifi.WifiManager

/**
 * The phone's Wi-Fi as Android reports it. [channel] shows which access point / band it is on (one
 * network name can be two bands or two boxes); [apTail] is the last byte of the access point's address
 * when Android tells it (needs location access, else null).
 */
data class WifiNow(val rssi: Int, val linkMbps: Int, val band: String, val channel: Int, val apTail: String?) {
    /** 2.4 GHz with a weak signal: the band where a busy picture stalls a Chromecast first. */
    val weak: Boolean get() = band == "2.4 GHz" && rssi > UNKNOWN_RSSI && rssi < WEAK_24_DBM

    fun describe(): String = "$rssi dBm, link $linkMbps Mbit/s, $band" +
        (if (channel > 0) ", channel $channel" else "") + (apTail?.let { ", access point ..:$it" } ?: "")

    companion object {
        const val WEAK_24_DBM = -65

        /** What Android 13+ may report without location access: not a reading. */
        const val UNKNOWN_RSSI = -127

        fun channelOf(mhz: Int): Int = when {
            mhz == 2484 -> 14
            mhz in 2412..2472 -> (mhz - 2407) / 5
            mhz in 5160..5885 -> (mhz - 5000) / 5
            mhz in 5955..7115 -> (mhz - 5950) / 5
            else -> 0
        }

        fun bandOf(mhz: Int): String = if (mhz >= 5900) "6 GHz" else if (mhz >= 4900) "5 GHz" else if (mhz > 0) "2.4 GHz" else "?"

        /** Last byte of a BSSID, or null for Android's placeholder / none. */
        fun tailOf(bssid: String?): String? {
            if (bssid == null || bssid.length < 17 || bssid == "02:00:00:00:00:00" || bssid == "00:00:00:00:00:00") return null
            return bssid.substring(bssid.length - 2).lowercase()
        }

        @Suppress("DEPRECATION")
        fun read(context: Context): WifiNow? = try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val info = wm?.connectionInfo
            if (info == null || info.networkId == -1 && info.linkSpeed <= 0) {
                null
            } else {
                val f = info.frequency
                WifiNow(info.rssi, info.linkSpeed, bandOf(f), channelOf(f), tailOf(info.bssid))
            }
        } catch (_: Exception) {
            null
        }
    }
}
