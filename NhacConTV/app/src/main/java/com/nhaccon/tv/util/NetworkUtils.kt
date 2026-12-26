package com.nhaccon.tv.util

import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

data class LocalNetworkInfo(
    val ipAddress: String,
    val interfaceLabel: String
)

object NetworkUtils {
    fun getLocalIpv4(): LocalNetworkInfo {
        try {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            val candidates = mutableListOf<Pair<Int, LocalNetworkInfo>>()

            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback || intf.isVirtual) continue
                val name = intf.name.lowercase()
                val addresses = Collections.list(intf.inetAddresses)
                for (addr in addresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val priority = when {
                            name.startsWith("eth") -> 1
                            name.startsWith("wlan") -> 2
                            addr.isSiteLocalAddress -> 3
                            else -> 4
                        }
                        val label = when {
                            name.startsWith("eth") -> "Cáp mạng LAN (Ethernet)"
                            name.startsWith("wlan") -> "Wi-Fi"
                            else -> "Mạng nội bộ ($name)"
                        }
                        candidates.add(priority to LocalNetworkInfo(ip, label))
                    }
                }
            }

            val best = candidates.minByOrNull { it.first }
            if (best != null) return best.second
        } catch (_: Exception) {
            // Fall through to default label
        }
        return LocalNetworkInfo("127.0.0.1", "Chưa có kết nối Wi-Fi / LAN")
    }
}
