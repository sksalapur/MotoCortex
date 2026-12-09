package com.motocortex.domain.trip

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Resolves GPS latitude/longitude pairs into concise neighborhood/town labels
 * using Android [Geocoder] when connectivity & geocoding backend are present,
 * cleanly degrading to coordinate tags when completely offline.
 */
@Singleton
class LocationResolver @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun isInternetAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Emits validated internet reachability immediately and whenever the active
     * network connects, validates, or drops (so post-ride map tiles can activate
     * automatically once Wi-Fi or mobile data reconnects after a ride).
     */
    fun observeInternetAvailability(): Flow<Boolean> = callbackFlow {
        trySend(isInternetAvailable())
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            close()
            return@callbackFlow
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(isInternetAvailable())
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                trySend(online || isInternetAvailable())
            }

            override fun onLost(network: Network) {
                trySend(isInternetAvailable())
            }

            override fun onUnavailable() {
                trySend(false)
            }
        }

        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            trySend(isInternetAvailable())
            close()
            return@callbackFlow
        }

        awaitClose {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
    }.distinctUntilChanged()

    suspend fun resolvePlaceName(lat: Double?, lon: Double?): String? {
        if (lat == null || lon == null) return null
        val coordFallback = formatCoords(lat, lon)
        if (!Geocoder.isPresent() || !isInternetAvailable()) return coordFallback

        return withTimeoutOrNull(1500L) {
            withContext(Dispatchers.IO) {
                try {
                    val geocoder = Geocoder(context, Locale.getDefault())
                    val addresses: List<Address>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        suspendCancellableCoroutine { cont ->
                            geocoder.getFromLocation(lat, lon, 1) { list ->
                                if (cont.isActive) cont.resume(list)
                            }
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocation(lat, lon, 1)
                    }
                    val first = addresses?.firstOrNull()
                    formatAddress(first) ?: coordFallback
                } catch (_: Exception) {
                    coordFallback
                }
            }
        } ?: coordFallback
    }

    private fun formatAddress(addr: Address?): String? {
        if (addr == null) return null
        val sub = addr.subLocality?.takeIf { it.isNotBlank() }
        val locality = addr.locality?.takeIf { it.isNotBlank() }
        val feature = addr.featureName?.takeIf { it.isNotBlank() && it.length > 2 && !it.all { c -> c.isDigit() } }
        return when {
            sub != null && locality != null && sub != locality -> "$sub, $locality"
            locality != null -> locality
            sub != null -> sub
            feature != null -> feature
            else -> null
        }
    }

    private fun formatCoords(lat: Double, lon: Double): String {
        val ns = if (lat >= 0) "N" else "S"
        val ew = if (lon >= 0) "E" else "W"
        return "%.3f°%s, %.3f°%s".format(kotlin.math.abs(lat), ns, kotlin.math.abs(lon), ew)
    }
}
