package com.yujing.yuvc.stream

import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

/** 获取本机局域网 IPv4，供推流地址展示 */
object LanIpHelper {

    @JvmStatic
    fun getLanIpv4(): String? {
        try {
            val prefer = mutableListOf<String>()
            val other = mutableListOf<String>()
            val ifaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (intf in ifaces) {
                if (!intf.isUp || intf.isLoopback) continue
                val name = intf.name.lowercase()
                val addrs = Collections.list(intf.inetAddresses)
                for (addr in addrs) {
                    if (addr.isLoopbackAddress || addr !is Inet4Address) continue
                    val host = addr.hostAddress ?: continue
                    if (name.startsWith("wlan") || name.startsWith("eth")) {
                        prefer.add(host)
                    } else {
                        other.add(host)
                    }
                }
            }
            return prefer.firstOrNull() ?: other.firstOrNull()
        } catch (_: Exception) {
            return null
        }
    }
}