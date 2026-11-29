package com.example.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object SecurityGuard {

    data class SnifferEntry(
        val packageName: String,
        val displayName: String
    )

    private val blockedSniffers = listOf(
        SnifferEntry("com.guoshi.httpcanary", "HttpCanary"),
        SnifferEntry("com.guoshi.httpcanary.premium", "HttpCanary Premium"),
        SnifferEntry("com.emanuelef.remote_capture", "PCAPdroid"),
        SnifferEntry("app.greyshirts.sslcapture", "Packet Capture"),
        SnifferEntry("com.minhui.networkcapture", "Packet Capture (Minhui)"),
        SnifferEntry("com.minhui.networkcapture.pro", "Packet Capture Pro"),
        SnifferEntry("com.reqable.android", "Reqable")
    )

    fun detectInstalledSniffers(context: Context): List<SnifferEntry> {
        val pm = context.packageManager
        return blockedSniffers.filter { entry ->
            isPackageInstalled(pm, entry.packageName)
        }
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }
}
