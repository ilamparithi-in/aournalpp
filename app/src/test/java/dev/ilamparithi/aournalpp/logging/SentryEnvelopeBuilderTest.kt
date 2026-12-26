package dev.ilamparithi.aournalpp.logging

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SentryEnvelopeBuilderTest {

    private val dsn = SentryDsn.parse("https://pub123@glitchtip.example.com/42")!!
    private val meta = DeviceMetadata(
        manufacturer = "Google",
        model = "Pixel Tablet",
        device = "tangorpro",
        androidVersion = "15",
        sdkInt = 35,
        supportedAbis = listOf("arm64-v8a"),
        appVersionName = "1.0.0",
        appVersionCode = 123L,
        availableRamMb = 3000L,
        totalRamMb = 8000L
    )

    @Test
    fun buildsValidSentryEnvelopeWithRedactionAndFrames() {
        val report = CrashReport(
            id = "crash_20261226_120000_main",
            timestamp = 1766750400000L,
            type = CrashType.JVM_EXCEPTION,
            processName = "dev.ilamparithi.aournalpp",
            threadName = "main",
            errorClass = "java.lang.IllegalStateException",
            errorMessage = "Request failed Authorization: Bearer secret_abc_123",
            stackTrace = """
                java.lang.IllegalStateException: boom
                    at dev.ilamparithi.aournalpp.MainActivity.onCreate(MainActivity.kt:88)
                    at android.app.Activity.performCreate(Activity.java:9001)
            """.trimIndent(),
            deviceMetadata = meta,
            recentLogs = listOf("I/App: token=supersecret999"),
            breadcrumbs = listOf("[12:00:00.000][main][info][lifecycle] Process started")
        )

        val envelopeBytes = SentryEnvelopeBuilder.buildEnvelope(
            report = report,
            dsn = dsn,
            environment = "debug",
            sentAtMs = 1766750401000L
        )
        val raw = String(envelopeBytes, Charsets.UTF_8)
        assertFalse(raw.contains("secret_abc_123"))
        assertFalse(raw.contains("supersecret999"))

        val lines = raw.trimEnd().split('\n')
        assertEquals(3, lines.size)

        val envelopeHeader = JSONObject(lines[0])
        val itemHeader = JSONObject(lines[1])
        val eventJson = JSONObject(lines[2])

        assertEquals(32, envelopeHeader.getString("event_id").length)
        assertEquals(envelopeHeader.getString("event_id"), SentryEnvelopeBuilder.deterministicEventId(report.id))
        assertEquals("event", itemHeader.getString("type"))
        assertEquals(lines[2].toByteArray(Charsets.UTF_8).size, itemHeader.getInt("length"))

        assertEquals("debug", eventJson.getString("environment"))
        assertEquals("aournalpp@1.0.0+123", eventJson.getString("release"))
        assertEquals("arm64-v8a", eventJson.getJSONObject("tags").getString("abi"))

        val frames = eventJson.getJSONObject("exception")
            .getJSONArray("values").getJSONObject(0)
            .getJSONObject("stacktrace").getJSONArray("frames")
        assertEquals(2, frames.length())
        // Reversed order: oldest first -> Android framework first, app code last (top of stack)
        assertEquals("performCreate", frames.getJSONObject(0).getString("function"))
        assertFalse(frames.getJSONObject(0).getBoolean("in_app"))
        assertEquals("onCreate", frames.getJSONObject(1).getString("function"))
        assertTrue(frames.getJSONObject(1).getBoolean("in_app"))
        assertEquals(88, frames.getJSONObject(1).getInt("lineno"))
    }
}
