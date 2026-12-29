package com.thinkingparts.ridesync.launcher

import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideProvider
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pure deep-link and Play Store URI builder for Uber, Ola, and Rapido.
 */
object ProviderDeepLinkBuilder {

    fun buildPrimaryUri(
        provider: RideProvider,
        pickup: LocationPoint,
        dropoff: LocationPoint
    ): String {
        return when (provider) {
            RideProvider.UBER -> buildUberUniversalLink(pickup, dropoff)
            RideProvider.OLA -> buildOlaDeepLink(pickup, dropoff)
            RideProvider.RAPIDO -> "rapido://"
            RideProvider.BHARAT_TAXI -> "https://bharattaxiapp.com/"
            RideProvider.NAMMA_YATRI -> "https://nammayatri.in/"
        }
    }

    fun buildFallbackUri(
        provider: RideProvider,
        pickup: LocationPoint,
        dropoff: LocationPoint
    ): String? {
        return when (provider) {
            RideProvider.UBER -> if (pickup.hasValidCoordinates() && dropoff.hasValidCoordinates()) {
                buildUberAppSchemeLink(pickup, dropoff)
            } else {
                null
            }
            RideProvider.OLA -> if (pickup.hasValidCoordinates() && dropoff.hasValidCoordinates()) {
                buildOlaWebFallback(pickup, dropoff)
            } else {
                null
            }
            RideProvider.RAPIDO -> null
            RideProvider.BHARAT_TAXI -> null
            RideProvider.NAMMA_YATRI -> null
        }
    }

    fun buildPlayStoreUri(provider: RideProvider): String =
        "market://details?id=${provider.packageName}"

    fun buildPlayStoreWebUri(provider: RideProvider): String =
        "https://play.google.com/store/apps/details?id=${provider.packageName}"

    internal fun buildUberUniversalLink(
        pickup: LocationPoint,
        dropoff: LocationPoint
    ): String {
        return buildString {
            append("https://m.uber.com/ul/?action=setPickup")
            if (pickup.hasValidCoordinates()) {
                append("&pickup[latitude]=${pickup.latitude}")
                append("&pickup[longitude]=${pickup.longitude}")
            }
            append("&pickup[nickname]=${encode(pickup.name)}")
            append("&pickup[formatted_address]=${encode(pickup.address)}")
            if (dropoff.hasValidCoordinates()) {
                append("&dropoff[latitude]=${dropoff.latitude}")
                append("&dropoff[longitude]=${dropoff.longitude}")
            }
            append("&dropoff[nickname]=${encode(dropoff.name)}")
            append("&dropoff[formatted_address]=${encode(dropoff.address)}")
        }
    }

    internal fun buildUberAppSchemeLink(
        pickup: LocationPoint,
        dropoff: LocationPoint
    ): String {
        return "uber://?action=setPickup" +
            "&pickup[latitude]=${pickup.latitude}" +
            "&pickup[longitude]=${pickup.longitude}" +
            "&pickup[nickname]=${encode(pickup.name)}" +
            "&dropoff[latitude]=${dropoff.latitude}" +
            "&dropoff[longitude]=${dropoff.longitude}" +
            "&dropoff[nickname]=${encode(dropoff.name)}"
    }

    internal fun buildOlaDeepLink(
        pickup: LocationPoint,
        dropoff: LocationPoint
    ): String {
        if (!pickup.hasValidCoordinates() || !dropoff.hasValidCoordinates()) {
            return "olacabs://app/launch"
        }
        return "olacabs://app/launch" +
            "?lat=${pickup.latitude}" +
            "&lng=${pickup.longitude}" +
            "&drop_lat=${dropoff.latitude}" +
            "&drop_lng=${dropoff.longitude}" +
            "&landing_page=bk"
    }

    internal fun buildOlaWebFallback(
        pickup: LocationPoint,
        dropoff: LocationPoint
    ): String {
        return "https://book.olacabs.com/" +
            "?lat=${pickup.latitude}" +
            "&lng=${pickup.longitude}" +
            "&drop_lat=${dropoff.latitude}" +
            "&drop_lng=${dropoff.longitude}"
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}
