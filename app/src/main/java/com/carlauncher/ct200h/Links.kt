package com.carlauncher.ct200h

import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Bluetooth, Wi-Fi and mobile data indicators. */
class Links(context: Context) {
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val bt = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private val main = Handler(Looper.getMainLooper())
    private val caps = HashMap<Network, NetworkCapabilities>()
    var bluetooth by mutableStateOf(false); private set
    var wifi by mutableStateOf(false); private set
    var cellular by mutableStateOf(false); private set
    val online get() = wifi || cellular

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { main.post { caps[n] = c; update() } }
        override fun onLost(n: Network) { main.post { caps.remove(n); update() } }
    }

    private fun update() {
        wifi = caps.values.any { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) }
        cellular = caps.values.any { it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) }
    }

    fun start() { caps.clear(); update(); cm.registerNetworkCallback(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), callback) }
    fun stop() = cm.unregisterNetworkCallback(callback)
    fun tick() { bluetooth = runCatching { bt?.isEnabled == true }.getOrDefault(false) }
}
