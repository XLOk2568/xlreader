package com.xialiangok.xlreader.data.lan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 局域网文件管理的前置检查结果.
 *
 * @param wifi    当前活动网络是不是 Wi-Fi.
 * @param ip      本机在局域网里的 IPv4 地址; null 表示取不到 (Wi-Fi 刚连上、还没拿到地址).
 * @param problem 不能开服务的原因; null 表示可以开.
 */
data class LanFileManagerWifiState(
    val wifi: Boolean,
    val ip: String?,
    val problem: String?,
)

/**
 * 检查能不能开局域网文件管理服务.
 *
 * 先是两个安装期权限 (INTERNET 监听 socket 也要, ACCESS_NETWORK_STATE 查 Wi-Fi),
 * 再确认活动网络是 Wi-Fi: 走蓝牙代理的手表拿不到局域网地址, 手机就访问不到.
 * 最后从网卡里取一个站点内 IPv4 地址, 优先 wlan 开头的网卡.
 */
fun checkLanFileManagerWifi(context: Context): LanFileManagerWifiState {
    val internet = context.checkSelfPermission(Manifest.permission.INTERNET)
    val networkState = context.checkSelfPermission(Manifest.permission.ACCESS_NETWORK_STATE)
    if (internet != PackageManager.PERMISSION_GRANTED ||
        networkState != PackageManager.PERMISSION_GRANTED
    ) {
        return LanFileManagerWifiState(
            wifi = false,
            ip = null,
            problem = "缺少网络权限, 请重新安装本应用",
        )
    }

    val manager = context.getSystemService(ConnectivityManager::class.java)
    val capabilities = manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
    val wifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    if (!wifi) {
        return LanFileManagerWifiState(
            wifi = false,
            ip = null,
            problem = "手表没有连接 Wi-Fi, 请先在系统设置里连上和手机同一个 Wi-Fi",
        )
    }

    val ip = wifiIpv4Address()
    return LanFileManagerWifiState(
        wifi = true,
        ip = ip,
        problem = if (ip == null) "已经连上 Wi-Fi, 但还没拿到局域网地址, 稍等几秒再试" else null,
    )
}

/** 取本机的局域网 IPv4 地址; 优先 wlan 网卡, 跳过回环和 IPv6. */
private fun wifiIpv4Address(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces()
        .toList()
        .filter { it.isUp && !it.isLoopback }
        .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { it.isSiteLocalAddress }
        ?.hostAddress
}.getOrNull()
