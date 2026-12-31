package com.thinkingparts.ridesync.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.RideSyncApp
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideProvider
import com.thinkingparts.ridesync.telemetry.AppTelemetry

sealed interface LaunchResult {
    data class LaunchedApp(val provider: RideProvider, val viaDeepLink: Boolean) : LaunchResult
    data class OpenedPlayStore(val provider: RideProvider) : LaunchResult
    data class Failed(val provider: RideProvider, val reason: String) : LaunchResult
}

/**
 * Resolves installed ride apps and launches them with pre-filled deep links when available.
 */
class ProviderAppLauncher(private val context: Context) {

    fun isInstalled(provider: RideProvider): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    provider.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(provider.packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun launchProvider(
        provider: RideProvider,
        pickup: LocationPoint,
        dropoff: LocationPoint
    ): LaunchResult {
        val installed = isInstalled(provider)
        val providerKey = provider.name.lowercase()
        AppTelemetry.trackProviderLaunchAttempted(providerKey, installed)
        if (!installed) {
            AppTelemetry.trackProviderUnavailable(providerKey)
            return openPlayStore(provider)
        }

        // For Rapido, Bharat Taxi, and Namma Yatri, launch directly via package launcher because custom URI schemes can be inconsistent.
        if (provider != RideProvider.RAPIDO &&
            provider != RideProvider.BHARAT_TAXI &&
            provider != RideProvider.NAMMA_YATRI
        ) {
            val primaryUri = ProviderDeepLinkBuilder.buildPrimaryUri(provider, pickup, dropoff)
            if (tryStartTargetedUri(primaryUri, provider.packageName)) {
                AppTelemetry.trackProviderLaunchSuccess(providerKey, "deep_link")
                return LaunchResult.LaunchedApp(provider, viaDeepLink = true)
            }

            val fallbackUri = ProviderDeepLinkBuilder.buildFallbackUri(provider, pickup, dropoff)
            if (fallbackUri != null && tryStartTargetedUri(fallbackUri, provider.packageName)) {
                AppTelemetry.trackProviderLaunchSuccess(providerKey, "deep_link_fallback")
                return LaunchResult.LaunchedApp(provider, viaDeepLink = true)
            }
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(provider.packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return try {
                context.startActivity(launchIntent)
                AppTelemetry.trackProviderLaunchSuccess(providerKey, "package_launcher")
                LaunchResult.LaunchedApp(provider, viaDeepLink = false)
            } catch (e: Exception) {
                AppTelemetry.trackProviderLaunchFailed(providerKey, "intent_launch", e)
                LaunchResult.Failed(
                    provider,
                    e.message ?: RideSyncApp.localizedContext(context)
                        .getString(R.string.banner_unable_to_launch, provider.displayName)
                )
            }
        }

        AppTelemetry.trackProviderUnavailable(providerKey)
        return openPlayStore(provider)
    }

    fun openPlayStore(provider: RideProvider): LaunchResult {
        val providerKey = provider.name.lowercase()
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(ProviderDeepLinkBuilder.buildPlayStoreUri(provider))
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return try {
            context.startActivity(marketIntent)
            AppTelemetry.trackProviderLaunchSuccess(providerKey, "play_store")
            LaunchResult.OpenedPlayStore(provider)
        } catch (_: ActivityNotFoundException) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse(ProviderDeepLinkBuilder.buildPlayStoreWebUri(provider))
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(webIntent)
                AppTelemetry.trackProviderLaunchSuccess(providerKey, "play_store_web")
                LaunchResult.OpenedPlayStore(provider)
            } catch (e: Exception) {
                AppTelemetry.trackProviderLaunchFailed(providerKey, "play_store_unavailable", e)
                LaunchResult.Failed(
                    provider,
                    e.message ?: RideSyncApp.localizedContext(context)
                        .getString(R.string.play_store_unavailable)
                )
            }
        }
    }

    private fun tryStartTargetedUri(uriString: String, packageName: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
