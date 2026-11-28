package com.example.data.location

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import android.provider.CalendarContract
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
    suspend fun fetchCurrentLocation(context: Context): Result<ResolvedLocation> =
        withContext(Dispatchers.IO) {
            try {
                val client = LocationServices.getFusedLocationProviderClient(context)
                val cts = CancellationTokenSource()
                val fresh = try {
                    client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token).await()
                } catch (_: Exception) {
                    null
                }
                val location = fresh ?: try {
                    client.lastLocation.await()
                } catch (_: Exception) {
                    null
                }

                if (location == null) {
                    return@withContext Result.failure(
                        IllegalStateException("Could not acquire GPS fix yet. Make sure location is enabled on your device.")
                    )
                }

                val label = resolveAddressLabel(context, location.latitude, location.longitude)
                Result.success(
                    ResolvedLocation(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        label = label
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    @Suppress("DEPRECATION")
    private fun resolveAddressLabel(context: Context, lat: Double, lng: Double): String {
        return try {
            if (!Geocoder.isPresent()) {
                formatCoords(lat, lng)
            } else {
                val geocoder = Geocoder(context, Locale.getDefault())
                val addresses = geocoder.getFromLocation(lat, lng, 1)
                val addr = addresses?.firstOrNull()
                if (addr != null) {
                    val parts = listOfNotNull(
                        addr.featureName?.takeIf { it != addr.subThoroughfare },
                        addr.thoroughfare,
                        addr.locality,
                        addr.adminArea
                    ).distinct()
                    parts.joinToString(", ").take(140).ifBlank { formatCoords(lat, lng) }
                } else {
                    formatCoords(lat, lng)
                }
            }
        } catch (_: Exception) {
            formatCoords(lat, lng)
        }
    }

    fun formatCoords(lat: Double, lng: Double): String =
        String.format(Locale.US, "%.5f, %.5f", lat, lng)

    fun openLocationInMaps(context: Context, lat: Double, lng: Double, label: String?) {
        val encodedLabel = Uri.encode(label?.takeIf { it.isNotBlank() } ?: "Shared Location")
        val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng($encodedLabel)")
        val mapIntent = Intent(Intent.ACTION_VIEW, geoUri)
        if (mapIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(mapIntent)
        } else {
            val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$lat,$lng")
            val webIntent = Intent(Intent.ACTION_VIEW, webUri)
            context.startActivity(webIntent)
        }
    }

    fun openAddToCalendar(
        context: Context,
        title: String,
        venue: String,
        notes: String,
        startTimeMillis: Long
    ) {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            if (venue.isNotBlank()) {
                putExtra(CalendarContract.Events.EVENT_LOCATION, venue)
            }
            if (notes.isNotBlank()) {
                putExtra(CalendarContract.Events.DESCRIPTION, notes)
            }
            if (startTimeMillis > 0L) {
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startTimeMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startTimeMillis + 2 * 60 * 60 * 1000L)
            }
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // Device has no calendar handler installed
        }
    }
}
