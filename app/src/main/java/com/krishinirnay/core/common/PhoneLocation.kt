package com.krishinirnay.core.common

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.krishinirnay.core.data.local.FarmStores
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Where the phone is now. Null without the farmer's consent, without the permission, or when the phone can't tell. */
@Singleton
class PhoneLocation @Inject constructor(@ApplicationContext private val context: Context, private val farm: FarmStores) {

    fun permitted() = PERMISSIONS.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    @SuppressLint("MissingPermission") // checked by permitted()
    suspend fun now(): Location? {
        if (!farm.privacy.read().useLocation || !permitted()) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        // GPS first: a photo needs the exact spot. The network one answers indoors too.
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
            .firstNotNullOfOrNull { provider ->
                withTimeoutOrNull(WAIT_MS) {
                    suspendCancellableCoroutine { waiting ->
                        val stop = CancellationSignal()
                        waiting.invokeOnCancellation { stop.cancel() }
                        // GPS refuses with a SecurityException when only the rough location is allowed.
                        runCatching {
                            LocationManagerCompat.getCurrentLocation(manager, provider, stop, ContextCompat.getMainExecutor(context)) { if (waiting.isActive) waiting.resume(it) }
                        }.onFailure { waiting.resume(null) }
                    }
                }
            }
    }

    companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        private const val WAIT_MS = 20_000L
    }
}
