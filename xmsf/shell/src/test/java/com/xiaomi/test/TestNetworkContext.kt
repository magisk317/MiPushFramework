package com.xiaomi.test

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.content.pm.PackageManager
import java.io.File
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.mockk.every
import io.mockk.mockk

internal class TestNetworkContext(
    networkAvailable: Boolean,
    wifi: Boolean = false,
) : ContextWrapper(mockk(relaxed = true)) {
    private val connectivityManager = mockk<ConnectivityManager>()

    init {
        if (networkAvailable) {
            val activeNetwork = mockk<android.net.Network>()
            val capabilities = mockk<NetworkCapabilities>(relaxed = true)
            every { connectivityManager.activeNetwork } returns activeNetwork
            every { connectivityManager.getNetworkCapabilities(activeNetwork) } returns capabilities
            every { capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) } returns wifi
            every { capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) } returns !wifi
        } else {
            every { connectivityManager.activeNetwork } returns null
        }
    }

    override fun getSystemService(name: String): Any? =
        if (name == Context.CONNECTIVITY_SERVICE) connectivityManager else null

    override fun getApplicationContext(): Context = this

    override fun getPackageName(): String = "com.xiaomi.test"

    override fun getFilesDir(): File = File(System.getProperty("java.io.tmpdir") ?: "/tmp")
}
