package com.example.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NetworkState(
  val hasNetwork: Boolean = true,
  val isInternetAvailable: Boolean = true,
  val isWifiConnected: Boolean = false,
  val isMetered: Boolean = false
) {
  fun canDownload(wifiOnly: Boolean): Boolean {
    return canDownload(wifiOnly = wifiOnly, mobileDataAllowed = true, pauseOnMetered = false)
  }

  fun canDownload(
    wifiOnly: Boolean,
    mobileDataAllowed: Boolean,
    pauseOnMetered: Boolean
  ): Boolean {
    if (!isInternetAvailable) return false
    if (wifiOnly && !isWifiConnected) return false
    if (!mobileDataAllowed && !isWifiConnected) return false
    if (pauseOnMetered && isMetered) return false
    return true
  }
}

class NetworkConnectivityMonitor(context: Context) {

  private val connectivityManager =
    context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

  private val _networkState = MutableStateFlow(readCurrentNetworkState())
  val networkState: StateFlow<NetworkState> = _networkState.asStateFlow()

  private var callback: ConnectivityManager.NetworkCallback? = null
  @Volatile
  private var useTestState: Boolean = false

  fun register() {
    val cm = connectivityManager ?: return
    if (callback != null) return

    val netCallback = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        updateState()
      }

      override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
        updateState(networkCapabilities)
      }

      override fun onLost(network: Network) {
        updateState()
      }

      override fun onUnavailable() {
        if (useTestState) return
        _networkState.value = NetworkState(
          hasNetwork = false,
          isInternetAvailable = false,
          isWifiConnected = false
        )
      }
    }

    try {
      cm.registerDefaultNetworkCallback(netCallback)
      callback = netCallback
      updateState()
    } catch (_: Exception) {
      // Fallback safely if OS/test restricts callback registration
    }
  }

  fun unregister() {
    val cm = connectivityManager ?: return
    val cb = callback ?: return
    try {
      cm.unregisterNetworkCallback(cb)
    } catch (_: Exception) {
    } finally {
      callback = null
    }
  }

  fun updateState(capabilitiesOverride: NetworkCapabilities? = null) {
    if (useTestState) return
    _networkState.value = readCurrentNetworkState(capabilitiesOverride)
  }

  // Useful for deterministic testing of network loss/recovery transitions
  internal fun setTestNetworkState(state: NetworkState) {
    useTestState = true
    _networkState.value = state
  }

  private fun readCurrentNetworkState(capabilitiesOverride: NetworkCapabilities? = null): NetworkState {
    val cm = connectivityManager ?: return NetworkState(hasNetwork = false, isInternetAvailable = false, isWifiConnected = false)
    val activeNet = cm.activeNetwork
    val caps = capabilitiesOverride ?: activeNet?.let { cm.getNetworkCapabilities(it) }
      ?: return NetworkState(hasNetwork = false, isInternetAvailable = false, isWifiConnected = false)

    val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    val isNotMetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || isNotMetered

    return NetworkState(
      hasNetwork = true,
      isInternetAvailable = hasInternet && isValidated,
      isWifiConnected = isWifi,
      isMetered = !isNotMetered
    )
  }
}
