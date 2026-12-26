package dev.ilamparithi.aournalpp.logging

import android.content.Context
import android.net.Uri
import android.os.StatFs
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.runtime.BootstrapInstaller
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure input model representing all artifacts to include in a diagnostic ZIP bundle.
 * Allows complete Host JVM unit testing without Android Context or platform APIs.
 */
data class DiagnosticBundleInput(
    val generatedAtMs: Long,
    val deviceMetadata: DeviceMetadata,
    val freeStorageMb: Long = -1L,
    val totalStorageMb: Long = -1L,
    val crashReports: List<CrashReport> = emptyList(),
    val exitReasons: List<ExitReasonRecord> = emptyList(),
    val breadcrumbs: List<Breadcrumb> = emptyList(),
    val logcatLines: List<String> = emptyList(),
    val nativeTailLines: List<String> = emptyList(),
    val settingsSnapshot: Map<String, Map<String, *>> = emptyMap(),
    val xournalSettingsXml: String? = null,
    val bootstrapManifestJson: String? = null
)

/**
 * Packages redacted diagnostics (crashes, API 30+ exit reasons, breadcrumbs, logcat,
 * native runtime tails, scrubbed settings, and bootstrap manifest) into a single ZIP archive.
 *
 * Strictly excludes `CredentialsVault`, OAuth tokens, cloud backup secrets, and note contents.
 */
object DiagnosticBundleExporter {

    const val MAX_LOGCAT_LINES = 1500
    const val SHARED_LOGS_DIR = "shared_logs"

    fun generateBundleFileName(timestampMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(timestampMs))
        return "aournalpp_diagnostics_$stamp.zip"
    }

    /**
     * Writes the complete redacted diagnostic bundle to [outputStream].
     */
    fun writeBundleZip(outputStream: OutputStream, input: DiagnosticBundleInput) {
        ZipOutputStream(outputStream).use { zip ->
            writeEntry(zip, "summary.md", buildSummaryMarkdown(input))
            writeEntry(zip, "device_info.json", buildDeviceInfoJson(input).toString(2))

            // Crash reports (redacted)
            for (report in input.crashReports) {
                val safeId = report.id.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "crash" }
                val redactedJson = DiagnosticRedactor.redactText(report.toJson().toString(2))
                writeEntry(zip, "crashes/$safeId.json", redactedJson)
            }

            // Historical OS exit reasons (API 30+)
            val exitArr = JSONArray()
            for (record in input.exitReasons) {
                exitArr.put(record.toJson())
            }
            writeEntry(zip, "exit_reasons.json", DiagnosticRedactor.redactText(exitArr.toString(2)))

            // Breadcrumbs
            val bcArr = JSONArray()
            for (bc in input.breadcrumbs) {
                bcArr.put(bc.toJson())
            }
            writeEntry(zip, "breadcrumbs.json", DiagnosticRedactor.redactText(bcArr.toString(2)))

            // Logcat tail
            val logcatText = DiagnosticRedactor.redactLines(input.logcatLines).joinToString("\n")
            writeEntry(zip, "logcat.txt", logcatText)

            // Native runtime tail (X11/Openbox/Xournal++/TitleWatcher)
            if (input.nativeTailLines.isNotEmpty()) {
                val nativeText = DiagnosticRedactor.redactLines(input.nativeTailLines).joinToString("\n")
                writeEntry(zip, "native_tail.log", nativeText)
            }

            // Scrubbed non-secret preferences snapshot
            if (input.settingsSnapshot.isNotEmpty()) {
                val settingsObj = JSONObject()
                for ((groupName, map) in input.settingsSnapshot.toSortedMap()) {
                    val sanitized = DiagnosticRedactor.sanitizePreferences(map)
                    val groupObj = JSONObject()
                    for ((k, v) in sanitized) {
                        when (v) {
                            is List<*> -> groupObj.put(k, JSONArray(v))
                            null -> groupObj.put(k, JSONObject.NULL)
                            else -> groupObj.put(k, v)
                        }
                    }
                    settingsObj.put(groupName, groupObj)
                }
                writeEntry(zip, "settings_snapshot.json", settingsObj.toString(2))
            }

            // Scrubbed Xournal++ settings.xml
            if (!input.xournalSettingsXml.isNullOrBlank()) {
                writeEntry(zip, "xournalpp_settings.xml", DiagnosticRedactor.redactXml(input.xournalSettingsXml))
            }

            // Bootstrap manifest (versions/hashes only)
            if (!input.bootstrapManifestJson.isNullOrBlank()) {
                writeEntry(zip, "bootstrap_manifest.json", DiagnosticRedactor.redactText(input.bootstrapManifestJson))
            }
        }
    }

    /**
     * Collects live diagnostic data from the device and writes a ZIP into `cacheDir/shared_logs/`
     * (covered by SEC-05 `file_paths.xml`) for sharing via `FileProvider`.
     */
    fun exportToCache(
        context: Context,
        storage: CrashLogStorage = CrashLogStorage(context),
        logReader: (Int) -> List<LogEntry> = { LogcatReader.readLogcat(it) }
    ): File {
        val input = collectInput(context, storage, logReader)
        val dir = File(context.cacheDir, SHARED_LOGS_DIR).apply { mkdirs() }
        val fileName = generateBundleFileName(input.generatedAtMs)
        val outFile = BackupEngine.resolveSafeChild(dir, fileName)
        FileOutputStream(outFile).use { fos ->
            writeBundleZip(fos, input)
        }
        return outFile
    }

    /**
     * Collects live diagnostic data from the device and writes a ZIP to the given SAF [uri].
     */
    fun exportToUri(
        context: Context,
        uri: Uri,
        storage: CrashLogStorage = CrashLogStorage(context),
        logReader: (Int) -> List<LogEntry> = { LogcatReader.readLogcat(it) }
    ): Result<Unit> {
        return runCatching {
            val input = collectInput(context, storage, logReader)
            val stream = context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Unable to open output stream for selected destination")
            stream.use { out ->
                writeBundleZip(out, input)
            }
        }
    }

    private fun collectInput(
        context: Context,
        storage: CrashLogStorage,
        logReader: (Int) -> List<LogEntry>
    ): DiagnosticBundleInput {
        val now = System.currentTimeMillis()
        val deviceMeta = CrashHandler.extractDeviceMetadata(context)
        val (freeMb, totalMb) = readStorageStats(context.filesDir)
        val crashes = storage.getAllCrashReports()
        val exitReasons = ProcessExitReasonCollector.readStoredHistory(context)
        val breadcrumbs = BreadcrumbRecorder.readAll(context)
        val logcat = try {
            logReader(MAX_LOGCAT_LINES).map { it.raw }
        } catch (_: Exception) {
            emptyList()
        }
        val nativeTail = NativeLogTailStore.readLines(context)

        // Intentionally exclude PREFS_BACKUP / CredentialsVault to guarantee zero cloud secrets
        val settingsSnapshot = linkedMapOf<String, Map<String, *>>(
            "general" to AppPreferences.getGeneral(context).all,
            "x11" to context.getSharedPreferences(AppPreferences.PREFS_X11, Context.MODE_PRIVATE).all
        )

        val xournalXml = try {
            val env = LinuxEnvironment(context)
            val settingsFile = File(env.homeDir, ".config/xournalpp/settings.xml")
            if (settingsFile.isFile) settingsFile.readText(Charsets.UTF_8) else null
        } catch (_: Exception) {
            null
        }

        val bootstrapManifest = try {
            context.assets.open(BootstrapInstaller.MANIFEST_NAME).bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
        } catch (_: Exception) {
            null
        }

        return DiagnosticBundleInput(
            generatedAtMs = now,
            deviceMetadata = deviceMeta,
            freeStorageMb = freeMb,
            totalStorageMb = totalMb,
            crashReports = crashes,
            exitReasons = exitReasons,
            breadcrumbs = breadcrumbs,
            logcatLines = logcat,
            nativeTailLines = nativeTail,
            settingsSnapshot = settingsSnapshot,
            xournalSettingsXml = xournalXml,
            bootstrapManifestJson = bootstrapManifest
        )
    }

    private fun readStorageStats(dir: File): Pair<Long, Long> {
        return try {
            val stat = StatFs(dir.absolutePath)
            val freeMb = stat.availableBytes / (1024L * 1024L)
            val totalMb = stat.totalBytes / (1024L * 1024L)
            Pair(freeMb, totalMb)
        } catch (_: Exception) {
            Pair(-1L, -1L)
        }
    }

    fun buildSummaryMarkdown(input: DiagnosticBundleInput): String {
        val m = input.deviceMetadata
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date(input.generatedAtMs))
        return buildString {
            appendLine("# Aournal++ Diagnostic Bundle")
            appendLine()
            appendLine("- **Generated:** $dateStr")
            appendLine("- **App Version:** ${m.appVersionName} (${m.appVersionCode})")
            appendLine("- **Device:** ${m.manufacturer} ${m.model} (`${m.device}`)")
            appendLine("- **Android OS:** ${m.androidVersion} (API ${m.sdkInt})")
            appendLine("- **ABIs:** ${m.supportedAbis.joinToString(", ")}")
            if (m.totalRamMb > 0) {
                appendLine("- **RAM:** ${m.availableRamMb} MB free / ${m.totalRamMb} MB total")
            }
            if (input.totalStorageMb > 0) {
                appendLine("- **Storage:** ${input.freeStorageMb} MB free / ${input.totalStorageMb} MB total")
            }
            appendLine()
            appendLine("## Contents")
            appendLine("- Crash Reports: ${input.crashReports.size}")
            appendLine("- OS Exit Reason Records: ${input.exitReasons.size}")
            appendLine("- Breadcrumbs: ${input.breadcrumbs.size}")
            appendLine("- Logcat Lines: ${input.logcatLines.size}")
            appendLine("- Native Tail Lines: ${input.nativeTailLines.size}")
            appendLine("- Xournal++ settings.xml included: ${!input.xournalSettingsXml.isNullOrBlank()}")
            appendLine("- Bootstrap manifest included: ${!input.bootstrapManifestJson.isNullOrBlank()}")
            if (input.crashReports.isNotEmpty()) {
                appendLine()
                appendLine("## Recent Crashes")
                for (crash in input.crashReports.take(10)) {
                    val safeMsg = DiagnosticRedactor.redactText(crash.errorMessage).replace("\n", " ").take(140)
                    appendLine("- `${crash.id}` [${crash.type.name}] `${crash.errorClass}` — $safeMsg")
                }
            }
            appendLine()
            appendLine("> Credentials, tokens, DSNs, cloud backup settings, and note contents are excluded/redacted.")
        }
    }

    private fun buildDeviceInfoJson(input: DiagnosticBundleInput): JSONObject = JSONObject().apply {
        put("generatedAtMs", input.generatedAtMs)
        put("device", input.deviceMetadata.toJson())
        put("freeStorageMb", input.freeStorageMb)
        put("totalStorageMb", input.totalStorageMb)
        put("crashCount", input.crashReports.size)
        put("exitReasonCount", input.exitReasons.size)
        put("breadcrumbCount", input.breadcrumbs.size)
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, content: String) {
        val entry = ZipEntry(name)
        zip.putNextEntry(entry)
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }
}
