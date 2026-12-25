package com.thinkingparts.ridesync.location

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.ui.MainActivity

data class LabeledPlaceShortcutSpec(
    val id: String,
    val shortLabel: String,
    val longLabel: String,
    val payload: String,
    val point: LocationPoint
)

/**
 * Pure-Kotlin builder turning saved labeled places into bounded launcher shortcut specs.
 */
object LabeledPlaceShortcutPlanner {

    fun buildSpecs(
        savedLocations: List<LocationPoint>,
        maxCount: Int
    ): List<LabeledPlaceShortcutSpec> {
        if (maxCount <= 0) return emptyList()

        val seenLabels = HashSet<String>()
        val specs = mutableListOf<LabeledPlaceShortcutSpec>()
        LocationPointCodec.labeledPlaces(savedLocations).forEach { point ->
            val label = point.label?.trim().orEmpty()
            if (label.isEmpty()) return@forEach
            val key = label.lowercase()
            if (!seenLabels.add(key)) return@forEach

            val slug = label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "place" }
            val spec = LabeledPlaceShortcutSpec(
                id = "dropoff_${specs.size}_$slug",
                shortLabel = label,
                longLabel = "$label · ${point.name}",
                payload = LocationPointCodec.encode(point),
                point = point
            )
            specs.add(spec)
            if (specs.size >= maxCount) return specs
        }
        return specs
    }
}

/**
 * Publishes dynamic launcher shortcuts for user-labeled saved places.
 * Selecting a shortcut launches [MainActivity] with that place pre-filled as Dropoff.
 */
object LabeledPlaceShortcutManager {

    const val ACTION_SET_DROPOFF = "com.thinkingparts.ridesync.action.SET_DROPOFF_FROM_SHORTCUT"
    const val EXTRA_DROPOFF_PAYLOAD = "extra_dropoff_payload"

    fun sync(context: Context, savedLocations: List<LocationPoint>) {
        val maxShortcuts = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)
            .coerceAtLeast(1)
        val specs = LabeledPlaceShortcutPlanner.buildSpecs(savedLocations, maxShortcuts)
        if (specs.isEmpty()) {
            ShortcutManagerCompat.removeAllDynamicShortcuts(context)
            return
        }

        val icon = IconCompat.createWithResource(context, R.drawable.ic_shortcut_place)
        val shortcuts = specs.map { spec ->
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_SET_DROPOFF
                putExtra(EXTRA_DROPOFF_PAYLOAD, spec.payload)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            ShortcutInfoCompat.Builder(context, spec.id)
                .setShortLabel(spec.shortLabel)
                .setLongLabel(spec.longLabel)
                .setIcon(icon)
                .setIntent(launchIntent)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }

    fun extractDropoff(intent: Intent?): LocationPoint? {
        if (intent?.action != ACTION_SET_DROPOFF) return null
        val raw = intent.getStringExtra(EXTRA_DROPOFF_PAYLOAD) ?: return null
        return LocationPointCodec.decode(raw)
    }
}
