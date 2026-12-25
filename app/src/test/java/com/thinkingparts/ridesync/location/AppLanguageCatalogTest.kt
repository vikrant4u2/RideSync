package com.thinkingparts.ridesync.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguageCatalogTest {

    @Test
    fun `supported includes English and Hindi with native display names`() {
        assertEquals(
            listOf("en" to "English", "hi" to "हिन्दी"),
            AppLanguageCatalog.supported.map { it.tag to it.nativeName }
        )
    }

    @Test
    fun `resolveTag defaults to English for null blank or unsupported locales`() {
        assertEquals("en", AppLanguageCatalog.resolveTag(null))
        assertEquals("en", AppLanguageCatalog.resolveTag("   "))
        assertEquals("en", AppLanguageCatalog.resolveTag("fr"))
        assertEquals("en", AppLanguageCatalog.resolveTag("es-ES"))
    }

    @Test
    fun `resolveTag resolves exact and regional Hindi tags`() {
        assertEquals("hi", AppLanguageCatalog.resolveTag("hi"))
        assertEquals("hi", AppLanguageCatalog.resolveTag("HI-in"))
        assertEquals("hi", AppLanguageCatalog.findByTag("hi-IN").tag)
        assertEquals("हिन्दी", AppLanguageCatalog.findByTag("hi").nativeName)
        assertTrue(AppLanguageCatalog.supported.first().tag == AppLanguageCatalog.DEFAULT_TAG)
    }
}
