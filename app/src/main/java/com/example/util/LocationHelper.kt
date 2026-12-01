package com.example.util

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.os.Build
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

data class ResolvedLocation(
    val latitude: Double,
    val longitude: Double,
    val label: String
)

object LocationHelper {

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(context: Context): ResolvedLocation? = withContext(Dispatchers.IO) {
        try {
            val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
            val cts = CancellationTokenSource()
            val location = client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token).await()
                ?: client.lastLocation.await()
                ?: return@withContext null

            val label = reverseGeocodeLabel(context, location.latitude, location.longitude)
            ResolvedLocation(location.latitude, location.longitude, label)
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocodeLabel(context: Context, lat: Double, lon: Double): String {
        return try {
            val geocoder = Geocoder(context, Locale.getDefault())
            val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                null // Fallback cleanly to synchronous or formatted coords if async isn't needed
            } else {
                geocoder.getFromLocation(lat, lon, 1)
            }
            val addr = addresses?.firstOrNull()
            val street = listOfNotNull(addr?.thoroughfare, addr?.subLocality ?: addr?.locality)
                .filter { it.isNotBlank() }
                .joinToString(", ")
            street.ifBlank {
                String.format(Locale.US, "%.4f, %.4f", lat, lon)
            }
        } catch (_: Exception) {
            String.format(Locale.US, "%.4f, %.4f", lat, lon)
        }
    }
}
