package dev.ilamparithi.aournalpp.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class DiagnosticBundleExporterTest {

    @Test
    fun writesCompleteRedactedZipBundle() {
        val meta = DeviceMetadata(
            manufacturer = "Google",
            model = "Pixel Tablet",
            device = "tangorpro",
            androidVersion = "14",
            sdkInt = 34,
            supportedAbis = listOf("arm64-v8a"),
            appVersionName = "1.0.0",
            appVersionCode = 99L,
            availableRamMb = 4000L,
            totalRamMb = 8000L
        )
        val input = DiagnosticBundleInput(
            generatedAtMs = 1766750400000L,
            deviceMetadata = meta,
            freeStorageMb = 12000L,
            totalStorageMb = 64000L,
            crashReports = listOf(
                CrashReport(
                    id = "crash_1",
                    timestamp = 1766750300000L,
                    type = CrashType.JVM_EXCEPTION,
                    processName = "dev.ilamparithi.aournalpp",
                    errorClass = "IllegalStateException",
                    errorMessage = "Bearer secret_crash_tok",
                    stackTrace = "at Foo.kt:1",
                    deviceMetadata = meta
                )
            ),
            exitReasons = listOf(
                ExitReasonRecord(123, "pkg:canvas", 6, "ANR", 0, 1766750200000L, 100, 1024, 2048, "timed out")
            ),
            breadcrumbs = listOf(
                Breadcrumb(1766750100000L, "lifecycle", "Process started")
            ),
            logcatLines = listOf("I/Test: password=my_log_secret", "I/Test: ok"),
            nativeTailLines = listOf("[NativeProcess:Xournalpp] started"),
            settingsSnapshot = mapOf(
                "general" to mapOf(
                    "pref_app_theme" to "dynamic",
                    "pref_custom_glitchtip_dsn" to "https://0123456789abcdef0123456789abcdef@gt.local/1"
                )
            ),
            xournalSettingsXml = "<settings><property name=\"audioGain\" value=\"1.0\"/></settings>",
            bootstrapManifestJson = "{\"version\":\"1.0\"}"
        )

        val baos = ByteArrayOutputStream()
        DiagnosticBundleExporter.writeBundleZip(baos, input)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = String(zis.readBytes(), Charsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        assertTrue(entries.containsKey("summary.md"))
        assertTrue(entries.containsKey("device_info.json"))
        assertTrue(entries.containsKey("crashes/crash_1.json"))
        assertTrue(entries.containsKey("exit_reasons.json"))
        assertTrue(entries.containsKey("breadcrumbs.json"))
        assertTrue(entries.containsKey("logcat.txt"))
        assertTrue(entries.containsKey("native_tail.log"))
        assertTrue(entries.containsKey("settings_snapshot.json"))
        assertTrue(entries.containsKey("xournalpp_settings.xml"))
        assertTrue(entries.containsKey("bootstrap_manifest.json"))

        assertFalse(entries["crashes/crash_1.json"]!!.contains("secret_crash_tok"))
        assertFalse(entries["logcat.txt"]!!.contains("my_log_secret"))
        assertFalse(entries["settings_snapshot.json"]!!.contains("0123456789abcdef"))
        assertTrue(entries["settings_snapshot.json"]!!.contains("dynamic"))
        assertEquals(10, entries.size)
    }
}
