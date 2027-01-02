package com.thinkingparts.ridesync

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.google.android.gms.ads.MobileAds
import com.google.android.libraries.places.api.Places
import com.thinkingparts.ridesync.location.AppLanguageCatalog
import com.thinkingparts.ridesync.location.LabeledPlaceShortcutManager
import com.thinkingparts.ridesync.location.LocationStorage
import com.thinkingparts.ridesync.model.AppAppearanceMode
import com.thinkingparts.ridesync.privacy.ConsentRecordStorage
import com.thinkingparts.ridesync.privacy.RetentionCleanupManager
import com.thinkingparts.ridesync.telemetry.AppTelemetry
import com.thinkingparts.ridesync.telemetry.FirebaseTelemetryInitializer
import com.thinkingparts.ridesync.telemetry.PrivacySettingsStorage
import java.util.Locale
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
        val storage = LocationStorage(this)
        val privacyStorage = PrivacySettingsStorage(this)
        val privacyState = privacyStorage.loadState()
        val resolvedLanguage = storage.loadLanguageTag()
        FirebaseTelemetryInitializer.initialize(this, privacyState)
        AppTelemetry.updateContext(languageCode = resolvedLanguage)
        applyAppearanceMode(storage.loadAppearanceMode())
        applyLanguageTag(resolvedLanguage)
        // Defer non-blockingPlaces, launcher shortcuts sync, and AdMob init off the main thread
        // so cold startup does not block on SDK asset parsing or Binder shortcut IPC.
        appScope.launch {
            ConsentRecordStorage(this@RideSyncApp).syncFromPrivacyStateIfMissing(privacyState)
            RetentionCleanupManager.runScheduledStartupCleanup(this@RideSyncApp)
            ensurePlacesInitialized(this@RideSyncApp)
            runCatching { LabeledPlaceShortcutManager.sync(this@RideSyncApp, storage.loadRecentLocations()) }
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

        @Synchronized
        fun ensurePlacesInitialized(context: Context) {
            if (hasConfiguredMapsKey() && !Places.isInitialized()) {
                Places.initializeWithNewPlacesApiEnabled(context.applicationContext, BuildConfig.MAPS_API_KEY)
            }
        }

        fun isAdsInitialized(): Boolean = adsInitialized.value

        suspend fun awaitAdsInitialized() {
            adsInitialized.first { it }
        }

        fun hasConfiguredMapsKey(): Boolean {
            val key = BuildConfig.MAPS_API_KEY.trim()
            return key.isNotEmpty() && key != PLACEHOLDER_KEY
        }

        fun applyAppearanceMode(mode: AppAppearanceMode) {
            val nightMode = when (mode) {
                AppAppearanceMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                AppAppearanceMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                AppAppearanceMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            AppCompatDelegate.setDefaultNightMode(nightMode)
        }

        fun applyLanguageTag(tag: String) {
            val resolved = AppLanguageCatalog.resolveTag(tag)
            val desired = LocaleListCompat.forLanguageTags(resolved)
            if (AppCompatDelegate.getApplicationLocales() != desired) {
                AppCompatDelegate.setApplicationLocales(desired)
            }
        }

        /** Returns a configuration-wrapped context pinned to the persisted app language for API 26–32 formatting. */
        fun localizedContext(context: Context): Context {
            val resolved = LocationStorage(context).loadLanguageTag()
            val locale = Locale.forLanguageTag(resolved)
            val config = Configuration(context.resources.configuration)
            config.setLocale(locale)
            return context.createConfigurationContext(config)
        }
    }
}
