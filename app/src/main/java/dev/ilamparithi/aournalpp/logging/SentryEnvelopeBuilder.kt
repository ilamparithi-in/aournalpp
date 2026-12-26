package dev.ilamparithi.aournalpp.logging

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Serializes [CrashReport] instances into Sentry HTTP Envelope payloads compatible with
 * self-hosted GlitchTip and Sentry instances.
 *
 * Applies [DiagnosticRedactor] to all free-form text before serialization.
 */
object SentryEnvelopeBuilder {

    private const val MAX_BREADCRUMBS = 40
    private const val MAX_LOGCAT_LINES = 80
    private const val MAX_STACK_FRAMES = 60

    private val JAVA_FRAME_REGEX = Regex(
        """^\s*at\s+([A-Za-z0-9_.$<>]+)\.([A-Za-z0-9_$<>]+)\(([^:()]+)(?::(\d+))?\)\s*$"""
    )

    /**
     * Builds a deterministic 32-char lowercase hex event ID from [reportId] so retries
     * deduplicate cleanly on GlitchTip / Sentry.
     */
    fun deterministicEventId(reportId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(reportId.toByteArray(StandardCharsets.UTF_8))
        return buildString(32) {
            for (i in 0 until 16) {
                append(String.format(Locale.US, "%02x", digest[i]))
            }
        }
    }

    /**
     * Builds a complete `application/x-sentry-envelope` body for [report].
     */
    fun buildEnvelope(
        report: CrashReport,
        dsn: SentryDsn,
        environment: String = "production",
        sentAtMs: Long = System.currentTimeMillis()
    ): ByteArray {
        val eventId = deterministicEventId(report.id)
        val eventJson = buildEventJson(report, eventId, environment).toString()
        val eventBytes = eventJson.toByteArray(StandardCharsets.UTF_8)

        val envelopeHeader = JSONObject().apply {
            put("event_id", eventId)
            put("sent_at", formatIso8601(sentAtMs))
            put("dsn", dsn.rawDsn)
            put("sdk", JSONObject().apply {
                put("name", "aournalpp-android")
                put("version", report.deviceMetadata.appVersionName)
            })
        }.toString()

        val itemHeader = JSONObject().apply {
            put("type", "event")
            put("content_type", "application/json")
            put("length", eventBytes.size)
        }.toString()

        val payload = buildString {
            append(envelopeHeader)
            append('\n')
            append(itemHeader)
            append('\n')
            append(eventJson)
            append('\n')
        }
        return payload.toByteArray(StandardCharsets.UTF_8)
    }

    /**
     * Builds the inner Sentry event JSON object for [report].
     */
    fun buildEventJson(
        report: CrashReport,
        eventId: String = deterministicEventId(report.id),
        environment: String = "production"
    ): JSONObject {
        val meta = report.deviceMetadata
        val safeMessage = DiagnosticRedactor.redactText(report.errorMessage)
        val safeStack = DiagnosticRedactor.redactText(report.stackTrace)
        val frames = parseJavaStackFrames(safeStack)

        val exceptionValue = JSONObject().apply {
            put("type", DiagnosticRedactor.redactText(report.errorClass))
            put("value", safeMessage)
            if (!report.threadName.isNullOrBlank()) {
                put("thread_id", report.threadName)
            }
            if (frames.isNotEmpty()) {
                put("stacktrace", JSONObject().apply {
                    // Sentry expects frames oldest -> newest
                    put("frames", JSONArray(frames.reversed()))
                })
            }
        }

        val tags = JSONObject().apply {
            put("process", report.processName.substringAfterLast(':', "main"))
            put("crash_type", report.type.name.lowercase(Locale.US))
            put("device_model", "${meta.manufacturer} ${meta.model}".trim())
            put("android_version", meta.androidVersion)
            put("sdk_int", meta.sdkInt.toString())
            if (meta.supportedAbis.isNotEmpty()) {
                put("abi", meta.supportedAbis.first())
            }
            if (report.exitCode != null) {
                put("exit_code", report.exitCode.toString())
            }
        }

        val contexts = JSONObject().apply {
            put("device", JSONObject().apply {
                put("manufacturer", meta.manufacturer)
                put("model", meta.model)
                put("family", meta.device)
                put("arch", meta.supportedAbis.firstOrNull() ?: "unknown")
                if (meta.totalRamMb > 0) {
                    put("memory_size", meta.totalRamMb * 1024L * 1024L)
                    put("free_memory", meta.availableRamMb.coerceAtLeast(0L) * 1024L * 1024L)
                }
            })
            put("os", JSONObject().apply {
                put("name", "Android")
                put("version", meta.androidVersion)
            })
            put("app", JSONObject().apply {
                put("app_name", "Aournal++")
                put("app_version", meta.appVersionName)
                put("app_build", meta.appVersionCode.toString())
            })
        }

        val breadcrumbsArray = JSONArray()
        for (line in report.breadcrumbs.takeLast(MAX_BREADCRUMBS)) {
            breadcrumbsArray.put(JSONObject().apply {
                put("type", "default")
                put("level", "info")
                put("message", DiagnosticRedactor.redactText(line))
            })
        }

        val extra = JSONObject().apply {
            put("report_id", report.id)
            put("process_name", report.processName)
            put("supported_abis", JSONArray(meta.supportedAbis))
            put("raw_stack_trace", safeStack.take(8192))
            if (report.recentLogs.isNotEmpty()) {
                put(
                    "logcat_tail",
                    JSONArray(DiagnosticRedactor.redactLines(report.recentLogs.takeLast(MAX_LOGCAT_LINES)))
                )
            }
        }

        return JSONObject().apply {
            put("event_id", eventId)
            put("timestamp", formatIso8601(report.timestamp))
            put("platform", "java")
            put("level", if (report.type == CrashType.ANR) "error" else "fatal")
            put("release", "aournalpp@${meta.appVersionName}+${meta.appVersionCode}")
            put("environment", environment)
            put("logger", report.type.name.lowercase(Locale.US))
            put("message", "${DiagnosticRedactor.redactText(report.errorClass)}: $safeMessage".take(500))
            put("exception", JSONObject().apply {
                put("values", JSONArray().put(exceptionValue))
            })
            put("tags", tags)
            put("contexts", contexts)
            if (breadcrumbsArray.length() > 0) {
                put("breadcrumbs", JSONObject().apply {
                    put("values", breadcrumbsArray)
                })
            }
            put("extra", extra)
        }
    }

    /**
     * Parses standard JVM stack trace lines into Sentry frame objects (newest first).
     */
    fun parseJavaStackFrames(stackTrace: String): List<JSONObject> {
        val frames = mutableListOf<JSONObject>()
        for (line in stackTrace.lineSequence()) {
            if (frames.size >= MAX_STACK_FRAMES) break
            val match = JAVA_FRAME_REGEX.matchEntire(line) ?: continue
            val (className, methodName, fileName, lineStr) = match.destructured
            frames.add(JSONObject().apply {
                put("module", className)
                put("function", methodName)
                put("filename", fileName)
                val lineNo = lineStr.toIntOrNull()
                if (lineNo != null) {
                    put("lineno", lineNo)
                }
                put("in_app", className.startsWith("dev.ilamparithi.aournalpp"))
            })
        }
        return frames
    }

    private fun formatIso8601(timestampMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(timestampMs))
    }
}
