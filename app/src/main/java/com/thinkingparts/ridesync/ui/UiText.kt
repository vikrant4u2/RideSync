package com.thinkingparts.ridesync.ui

import android.content.Context
import androidx.annotation.StringRes
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.model.AppAppearanceMode
import com.thinkingparts.ridesync.model.RideCategory

/** Deferred UI message formatted lazily in the Activity's active locale. */
data class UiText(
    @StringRes val resId: Int,
    val args: List<Any> = emptyList()
) {
    constructor(@StringRes resId: Int, vararg args: Any) : this(resId, args.toList())

    fun resolve(context: Context): String {
        if (args.isEmpty()) return context.getString(resId)
        val resolvedArgs = args.map { arg ->
            when (arg) {
                is UiText -> arg.resolve(context)
                else -> arg
            }
        }.toTypedArray()
        return context.getString(resId, *resolvedArgs)
    }
}

fun RideCategory.shortLabel(context: Context): String = context.getString(
    when (this) {
        RideCategory.BIKE -> R.string.category_bike
        RideCategory.AUTO -> R.string.category_auto
        RideCategory.MINI -> R.string.category_mini
        RideCategory.SEDAN -> R.string.category_sedan
        RideCategory.SUV -> R.string.category_suv
    }
)

fun RideCategory.fullLabel(context: Context): String = context.getString(
    when (this) {
        RideCategory.BIKE -> R.string.category_bike
        RideCategory.AUTO -> R.string.category_auto
        RideCategory.MINI -> R.string.category_mini
        RideCategory.SEDAN -> R.string.category_sedan_full
        RideCategory.SUV -> R.string.category_suv
    }
)

fun AppAppearanceMode.localizedLabel(context: Context): String = context.getString(
    when (this) {
        AppAppearanceMode.LIGHT -> R.string.appearance_light
        AppAppearanceMode.DARK -> R.string.appearance_dark
        AppAppearanceMode.SYSTEM -> R.string.appearance_system
    }
)

fun AppAppearanceMode.localizedDescription(context: Context): String = context.getString(
    when (this) {
        AppAppearanceMode.LIGHT -> R.string.appearance_light_desc
        AppAppearanceMode.DARK -> R.string.appearance_dark_desc
        AppAppearanceMode.SYSTEM -> R.string.appearance_system_desc
    }
)
