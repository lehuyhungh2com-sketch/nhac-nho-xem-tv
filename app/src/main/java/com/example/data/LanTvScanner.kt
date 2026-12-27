package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL

enum class TvBrand {
    SONY,
    LG
}

data class DiscoveredTv(
    val ip: String,
    val brand: TvBrand,
    val port: Int,
    val label: String
)

object LanTvScanner {
    private const val CONNECT_TIMEOUT_MS = 280
    private const val BATCH_SIZE = 32

    suspend fun scanForTvs(targetBrand: TvBrand? = null): List<DiscoveredTv> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, DiscoveredTv>()

        // 1) Fast SSDP UDP probe for LG webOS TVs
        if (targetBrand == null || targetBrand == TvBrand.LG) {
            probeLgViaSsdp().forEach { tv ->
                found["${tv.brand}:${tv.ip}"] = tv
            }
        }

        // 2) Parallel TCP/HTTP subnet scan across active private IPv4 LANs
        val subnets = getLocalPrivateSubnets()
        for ((prefix, selfLastOctet) in subnets) {
            val candidates = (1..254).filter { it != selfLastOctet }
            candidates.chunked(BATCH_SIZE).forEach { batch ->
                val batchResults = coroutineScope {
                    batch.map { octet ->
                        async {
                            val ip = "$prefix.$octet"
                            val list = mutableListOf<DiscoveredTv>()
                            if (targetBrand == null || targetBrand == TvBrand.SONY) {
                                probeSonyNhacCon(ip)?.let { list.add(it) }
                            }
                            if (targetBrand == null || targetBrand == TvBrand.LG) {
                                if (!found.containsKey("${TvBrand.LG}:$ip")) {
                                    probeLgWebOs(ip)?.let { list.add(it) }
                                }
                            }
                            list
                        }
                    }.awaitAll().flatten()
                }
                batchResults.forEach { tv ->
                    found["${tv.brand}:${tv.ip}"] = tv
                }
            }
        }

        found.values.sortedWith(compareBy<DiscoveredTv> { it.brand.ordinal }.thenBy { it.ip })
    }

    private fun probeSonyNhacCon(ip: String): DiscoveredTv? {
        if (!isPortOpen(ip, PhonePrefs.DEFAULT_PORT, CONNECT_TIMEOUT_MS)) return null
        return try {
            val conn = (URL("http://$ip:${PhonePrefs.DEFAULT_PORT}/ping").openConnection() as HttpURLConnection).apply {
                connectTimeout = 500
                readTimeout = 500
                requestMethod = "GET"
            }
            val code = conn.responseCode
            val body = if (code in 200..299) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            } else {
                ""
            }
            conn.disconnect()
            if (code == 200 && body.contains("NhacConTV", ignoreCase = true)) {
                DiscoveredTv(
                    ip = ip,
                    brand = TvBrand.SONY,
                    port = PhonePrefs.DEFAULT_PORT,
                    label = "TV Sony (Nhắc Con TV)"
                )
            } else {
                // Also support older NhacConTV v1.x without /ping (returns 404 JSON from NanoHTTPD)
                if (code == 404) {
                    DiscoveredTv(
                        ip = ip,
                        brand = TvBrand.SONY,
                        port = PhonePrefs.DEFAULT_PORT,
                        label = "TV Sony (Cổng 8686)"
                    )
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            DiscoveredTv(
                ip = ip,
                brand = TvBrand.SONY,
                port = PhonePrefs.DEFAULT_PORT,
                label = "TV Sony (Cổng 8686)"
            )
        }
    }

    private fun probeLgWebOs(ip: String): DiscoveredTv? {
        if (isPortOpen(ip, LgWebOsClient.PORT_WSS, CONNECT_TIMEOUT_MS)) {
            return DiscoveredTv(
                ip = ip,
                brand = TvBrand.LG,
                port = LgWebOsClient.PORT_WSS,
                label = "TV LG webOS (:3001)"
            )
        }
        if (isPortOpen(ip, LgWebOsClient.PORT_WS, CONNECT_TIMEOUT_MS)) {
            return DiscoveredTv(
                ip = ip,
                brand = TvBrand.LG,
                port = LgWebOsClient.PORT_WS,
                label = "TV LG webOS (:3000)"
            )
        }
        return null
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun probeLgViaSsdp(): List<DiscoveredTv> {
        val results = LinkedHashMap<String, DiscoveredTv>()
        val msg = (
            "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: 239.255.255.250:1900\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 1\r\n" +
                "ST: urn:lge-com:service:webos-second-screen:1\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)

        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply { soTimeout = 900 }
            val packet = DatagramPacket(
                msg,
                msg.size,
                InetAddress.getByName("239.255.255.250"),
                1900
            )
            socket.send(packet)
            val deadline = System.currentTimeMillis() + 1_100L
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < deadline) {
                val resp = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(resp)
                    val ip = resp.address?.hostAddress ?: continue
                    val payload = String(resp.data, 0, resp.length, Charsets.UTF_8)
                    if (payload.contains("lge", ignoreCase = true) ||
                        payload.contains("webos", ignoreCase = true)
                    ) {
                        val port = if (isPortOpen(ip, LgWebOsClient.PORT_WSS, 250)) {
                            LgWebOsClient.PORT_WSS
                        } else {
                            LgWebOsClient.PORT_WS
                        }
                        results[ip] = DiscoveredTv(
                            ip = ip,
                            brand = TvBrand.LG,
                            port = port,
                            label = "TV LG webOS (:$port)"
                        )
                    }
                } catch (_: Exception) {
                    break
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
        return results.values.toList()
    }

    private fun getLocalPrivateSubnets(): List<Pair<String, Int>> {
        val subnets = LinkedHashSet<Pair<String, Int>>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val parts = ip.split(".")
                        if (parts.size == 4) {
                            val a = parts[0].toIntOrNull() ?: continue
                            val b = parts[1].toIntOrNull() ?: continue
                            val d = parts[3].toIntOrNull() ?: continue
                            val isLan = (a == 192 && b == 168) || a == 10 || (a == 172 && b in 16..31)
                            if (isLan) {
                                subnets.add("${parts[0]}.${parts[1]}.${parts[2]}" to d)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return subnets.toList()
    }
}
