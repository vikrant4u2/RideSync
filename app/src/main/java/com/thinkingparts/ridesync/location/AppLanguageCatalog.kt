package com.thinkingparts.ridesync.location

/**
 * Metadata for an app UI language displayed by its native name in the Language selector.
 */
data class SupportedLanguage(
    val tag: String,
    val nativeName: String
)

/**
 * Declarative registry of supported app languages.
 * Adding another Indian or regional language (e.g. "mr", "gu", "ta", "te", "kn", "bn")
 * only requires adding its [SupportedLanguage] entry here and supplying its `res/values-<tag>/strings.xml`.
 */
object AppLanguageCatalog {

    const val DEFAULT_TAG = "en"

    val supported: List<SupportedLanguage> = listOf(
        SupportedLanguage(tag = "en", nativeName = "English"),
        SupportedLanguage(tag = "hi", nativeName = "हिन्दी")
    )

    fun resolveTag(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return DEFAULT_TAG
        val primary = clean.substringBefore('-').lowercase()
        return supported.firstOrNull {
            it.tag.equals(clean, ignoreCase = true) || it.tag.equals(primary, ignoreCase = true)
        }?.tag ?: DEFAULT_TAG
    }

    fun findByTag(tag: String?): SupportedLanguage {
        val resolved = resolveTag(tag)
        return supported.first { it.tag == resolved }
    }
}
