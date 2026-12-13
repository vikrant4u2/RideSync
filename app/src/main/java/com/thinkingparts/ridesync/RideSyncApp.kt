package com.thinkingparts.ridesync

import android.app.Application
import com.google.android.gms.ads.MobileAds
import com.google.android.libraries.places.api.Places
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class RideSyncApp : Application() {

    override fun onCreate() {
        super.onCreate()
        if (hasConfiguredMapsKey() && !Places.isInitialized()) {
            Places.initializeWithNewPlacesApiEnabled(applicationContext, BuildConfig.MAPS_API_KEY)
        }
        CoroutineScope(Dispatchers.IO).launch {
            MobileAds.initialize(this@RideSyncApp) {}
        }
    }

    companion object {
        private const val PLACEHOLDER_KEY = "YOUR_GOOGLE_MAPS_AND_PLACES_API_KEY"

        fun hasConfiguredMapsKey(): Boolean {
            val key = BuildConfig.MAPS_API_KEY.trim()
            return key.isNotEmpty() && key != PLACEHOLDER_KEY
        }
    }
}
