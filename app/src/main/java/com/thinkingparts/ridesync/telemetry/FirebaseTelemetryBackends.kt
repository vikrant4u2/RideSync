package com.thinkingparts.ridesync.telemetry

import android.content.Context
import android.os.Bundle
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.thinkingparts.ridesync.BuildConfig

/**
 * Safely binds Firebase Analytics and Crashlytics only when Firebase configuration is present
 * and build-variant rules allow collection. Never crashes when google-services.json is absent.
 */
object FirebaseTelemetryInitializer {

    fun initialize(context: Context, privacyState: TelemetryPrivacyState): TelemetryCoordinator {
        val appContext = context.applicationContext
        val firebaseReady = BuildConfig.FIREBASE_CONFIGURED && ensureFirebaseAppInitialized(appContext)
        val analyticsBackend: AnalyticsBackend = if (firebaseReady) {
            FirebaseAnalyticsBackend(appContext)
        } else {
            NoOpAnalyticsBackend
        }
        val crashBackend: CrashDiagnosticsBackend = if (firebaseReady) {
            FirebaseCrashlyticsBackend()
        } else {
            NoOpCrashDiagnosticsBackend
        }

        val coordinator = TelemetryCoordinator(
            firebaseConfigured = firebaseReady,
            isDebugBuild = BuildConfig.DEBUG,
            debugBuildOptIn = BuildConfig.FIREBASE_DEBUG_OPT_IN
        )
        coordinator.configure(
            privacy = privacyState,
            analytics = analyticsBackend,
            crashDiagnostics = crashBackend,
            versionName = BuildConfig.VERSION_NAME
        )
        AppTelemetry.coordinator = coordinator
        return coordinator
    }

    private fun ensureFirebaseAppInitialized(context: Context): Boolean =
        runCatching {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        }.getOrDefault(false)
}

private class FirebaseAnalyticsBackend(context: Context) : AnalyticsBackend {
    private val firebaseAnalytics: FirebaseAnalytics? = runCatching {
        FirebaseAnalytics.getInstance(context.applicationContext)
    }.getOrNull()

    override fun setCollectionEnabled(enabled: Boolean) {
        runCatching { firebaseAnalytics?.setAnalyticsCollectionEnabled(enabled) }
    }

    override fun logEvent(name: String, params: Map<String, Any>) {
        val analytics = firebaseAnalytics ?: return
        val bundle = Bundle().apply {
            params.forEach { (k, v) ->
                when (v) {
                    is Long -> putLong(k, v)
                    is Double -> putDouble(k, v)
                    else -> putString(k, v.toString())
                }
            }
        }
        runCatching { analytics.logEvent(name, bundle) }
    }

    override fun setDefaultEventParameters(params: Map<String, Any>?) {
        val analytics = firebaseAnalytics ?: return
        val bundle = params?.let { map ->
            Bundle().apply {
                map.forEach { (k, v) ->
                    when (v) {
                        is Long -> putLong(k, v)
                        is Double -> putDouble(k, v)
                        else -> putString(k, v.toString())
                    }
                }
            }
        }
        runCatching { analytics.setDefaultEventParameters(bundle) }
    }
}

private class FirebaseCrashlyticsBackend : CrashDiagnosticsBackend {
    private val crashlytics: FirebaseCrashlytics? = runCatching {
        FirebaseCrashlytics.getInstance()
    }.getOrNull()

    override fun setCollectionEnabled(enabled: Boolean) {
        runCatching { crashlytics?.isCrashlyticsCollectionEnabled = enabled }
    }

    override fun setCustomKey(key: String, value: String) {
        runCatching { crashlytics?.setCustomKey(key, value) }
    }

    override fun setCustomKey(key: String, value: Boolean) {
        runCatching { crashlytics?.setCustomKey(key, value) }
    }

    override fun log(message: String) {
        runCatching { crashlytics?.log(message) }
    }

    override fun recordException(throwable: Throwable) {
        runCatching { crashlytics?.recordException(throwable) }
    }
}
