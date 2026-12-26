package dev.ilamparithi.aournalpp.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SentryDsnTest {

    @Test
    fun parsesStandardGlitchTipHttpsDsn() {
        val dsn = SentryDsn.parse("https://abcdef123456@glitchtip.example.com/7")
        assertNotNull(dsn)
        assertEquals("https", dsn!!.scheme)
        assertEquals("abcdef123456", dsn.publicKey)
        assertEquals("glitchtip.example.com", dsn.host)
        assertNull(dsn.port)
        assertEquals("", dsn.basePath)
        assertEquals("7", dsn.projectId)
        assertEquals("https://glitchtip.example.com/api/7/envelope/", dsn.envelopeUrl)
        assertTrue(dsn.authHeader.contains("sentry_key=abcdef123456"))
    }

    @Test
    fun parsesSelfHostedDsnWithPortAndSubpath() {
        val dsn = SentryDsn.parse("http://key123:legacysecret@192.168.1.50:8000/errors/my-proj_1")
        assertNotNull(dsn)
        assertEquals("key123", dsn!!.publicKey)
        assertEquals(8000, dsn.port)
        assertEquals("/errors", dsn.basePath)
        assertEquals("my-proj_1", dsn.projectId)
        assertEquals("http://192.168.1.50:8000/errors/api/my-proj_1/envelope/", dsn.envelopeUrl)
    }

    @Test
    fun rejectsMalformedOrEmptyDsns() {
        assertNull(SentryDsn.parse(null))
        assertNull(SentryDsn.parse(""))
        assertNull(SentryDsn.parse("   "))
        assertNull(SentryDsn.parse("ftp://key@host/1"))
        assertNull(SentryDsn.parse("https://host/1"))
        assertNull(SentryDsn.parse("https://key@host/"))
        assertNull(SentryDsn.parse("not a url"))
    }
}
