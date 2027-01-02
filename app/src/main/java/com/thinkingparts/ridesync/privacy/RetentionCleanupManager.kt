package com.thinkingparts.ridesync.privacy

import android.content.Context
import com.thinkingparts.ridesync.accessibility.AutomationStateRepository
import com.thinkingparts.ridesync.location.LocationStorage
import java.io.File

data class CleanupSummary(
    val clearedTransientLocations: Int,
    val purgedExpiredConsentRecords: Int,
    val deletedTempCacheFiles: Int
)

/**
 * Enforces automated local retention schedules and user-initiated cleanup across
 * transient location data, expired superseded consent history, session logs, and temp caches.
 */
object RetentionCleanupManager {

    private const val TEMP_CACHE_TTL_MILLIS = 24L * 60L * 60L * 1000L

    // Avoid deleting Google Maps / Chromium internal cache directories mid-session
    private val PROTECTED_CACHE_DIRS = setOf("WebView", "org.chromium.android_webview", "com.google.android.gms", "maps_cache")

    fun runScheduledStartupCleanup(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): CleanupSummary {
        val clearedLocations = LocationStorage(context).purgeExpiredTransientLocations(
            nowMillis = nowMillis,
            ttlMillis = ConsentPurposeRegistry.TRANSIENT_SEARCH_TTL_MILLIS
        )
        val purgedConsent = ConsentRecordStorage(context).purgeExpiredSupersededRecords(nowMillis)
        val deletedFiles = pruneDirectory(context.cacheDir, cutoffMillis = nowMillis - TEMP_CACHE_TTL_MILLIS)
        return CleanupSummary(
            clearedTransientLocations = clearedLocations,
            purgedExpiredConsentRecords = purgedConsent,
            deletedTempCacheFiles = deletedFiles
        )
    }

    fun clearAllTransientAndCacheData(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): CleanupSummary {
        val clearedLocations = LocationStorage(context).clearTransientLocationsNow()
        val purgedConsent = ConsentRecordStorage(context).purgeExpiredSupersededRecords(nowMillis)
        AutomationStateRepository.clearTransientSessionState()
        val deletedFiles = pruneDirectory(context.cacheDir, cutoffMillis = Long.MAX_VALUE)
        return CleanupSummary(
            clearedTransientLocations = clearedLocations,
            purgedExpiredConsentRecords = purgedConsent,
            deletedTempCacheFiles = deletedFiles
        )
    }

    private fun pruneDirectory(dir: File?, cutoffMillis: Long): Int {
        if (dir == null || !dir.exists() || !dir.isDirectory) return 0
        var count = 0
        val children = dir.listFiles().orEmpty()
        for (child in children) {
            if (child.isDirectory) {
                if (child.name in PROTECTED_CACHE_DIRS) continue
                count += pruneDirectory(child, cutoffMillis)
                if (child.listFiles().isNullOrEmpty() && child.delete()) {
                    count++
                }
            } else if (child.lastModified() <= cutoffMillis && child.delete()) {
                count++
            }
        }
        return count
    }
}
