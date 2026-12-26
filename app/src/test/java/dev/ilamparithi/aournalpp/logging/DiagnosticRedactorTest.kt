package dev.ilamparithi.aournalpp.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticRedactorTest {

    @Test
    fun redactsAuthHeadersAndBearerTokens() {
        val line = "Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.abc.def"
        val redacted = DiagnosticRedactor.redactText(line)
        assertFalse(redacted.contains("eyJhbGciOi"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun redactsUrlUserinfoAndSentryDsn() {
        val webdav = "Connecting to https://alice:hunter2@cloud.example.com/dav/notes"
        val redactedWebdav = DiagnosticRedactor.redactText(webdav)
        assertFalse(redactedWebdav.contains("alice"))
        assertFalse(redactedWebdav.contains("hunter2"))
        assertTrue(redactedWebdav.contains("cloud.example.com/dav/notes"))

        val dsn = "DSN=https://0123456789abcdef0123456789abcdef@glitchtip.example.com/42"
        val redactedDsn = DiagnosticRedactor.redactText(dsn)
        assertFalse(redactedDsn.contains("0123456789abcdef0123456789abcdef"))
        assertTrue(redactedDsn.contains("glitchtip.example.com"))
    }

    @Test
    fun redactsKeyValueAndJsonSecretsWhilePreservingStackTrace() {
        val text = """
            java.lang.IllegalStateException: sync failed
                at dev.ilamparithi.aournalpp.backup.WebDav.upload(WebDav.kt:42)
            password="super_secret_password"
            {"access_token":"tok_live_123456","model":"Pixel Tablet"}
        """.trimIndent()

        val redacted = DiagnosticRedactor.redactText(text)
        assertTrue(redacted.contains("IllegalStateException: sync failed"))
        assertTrue(redacted.contains("WebDav.kt:42"))
        assertTrue(redacted.contains("Pixel Tablet"))
        assertFalse(redacted.contains("super_secret_password"))
        assertFalse(redacted.contains("tok_live_123456"))
    }

    @Test
    fun sanitizesPreferencesMap() {
        val prefs = mapOf<String, Any?>(
            "pref_app_theme" to "dynamic",
            "pref_audio_sample_rate" to 48000,
            "pref_custom_glitchtip_dsn" to "https://abcdef0123456789abcdef0123456789@sentry.local/1",
            "nextcloud_password" to "myPass!",
            "oauth_refresh_token" to "refresh123"
        )
        val clean = DiagnosticRedactor.sanitizePreferences(prefs)
        assertEquals("dynamic", clean["pref_app_theme"])
        assertEquals(48000, clean["pref_audio_sample_rate"])
        assertEquals("[REDACTED]", clean["pref_custom_glitchtip_dsn"])
        assertEquals("[REDACTED]", clean["nextcloud_password"])
        assertEquals("[REDACTED]", clean["oauth_refresh_token"])
    }

    @Test
    fun redactsSensitiveXmlProperties() {
        val xml = """
            <settings>
              <property name="audioSampleRate" value="48000"/>
              <property name="proxyPassword" value="secret123"/>
            </settings>
        """.trimIndent()
        val clean = DiagnosticRedactor.redactXml(xml)
        assertTrue(clean.contains("audioSampleRate\" value=\"48000\""))
        assertFalse(clean.contains("secret123"))
        assertTrue(clean.contains("proxyPassword\" value=\"[REDACTED]\""))
    }
}
