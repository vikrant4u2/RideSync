package com.thinkingparts.ridesync

import android.app.Application
import com.google.android.gms.ads.MobileAds
import com.google.android.libraries.places.api.Places
import com.thinkingparts.ridesync.location.LabeledPlaceShortcutManager
import com.thinkingparts.ridesync.location.LocationStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class RideSyncApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (hasConfiguredMapsKey() && !Places.isInitialized()) {
            Places.initializeWithNewPlacesApiEnabled(applicationContext, BuildConfig.MAPS_API_KEY)
        }
        LabeledPlaceShortcutManager.sync(this, LocationStorage(this).loadRecentLocations())
        // AdMob initialization touches WebView statics which post back to the main Looper;
        // defer all ad requests until onInitializationComplete fires so cold start cannot deadlock.
        appScope.launch {
            try {
                MobileAds.initialize(this@RideSyncApp) {
                    adsInitialized.value = true
                }
            } catch (_: Throwable) {
                adsInitialized.value = false
            }
        }
    }

    companion object {
        private const val PLACEHOLDER_KEY = "YOUR_GOOGLE_MAPS_AND_PLACES_API_KEY"
        private val adsInitialized = MutableStateFlow(false)

        fun isAdsInitialized(): Boolean = adsInitialized.value

        suspend fun awaitAdsInitialized() {
            adsInitialized.first { it }
        }

        fun hasConfiguredMapsKey(): Boolean {
            val key = BuildConfig.MAPS_API_KEY.trim()
            return key.isNotEmpty() && key != PLACEHOLDER_KEY
        }
    }
}
