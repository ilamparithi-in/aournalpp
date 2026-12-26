package dev.ilamparithi.aournalpp.logging

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder

/**
 * Builds pre-filled GitHub bug report URLs for `ilamparithi-in/aournalpp` with
 * standard redaction and safe URL-length truncation.
 */
object GitHubIssueHelper {

    const val REPO_ISSUES_NEW_URL = "https://github.com/ilamparithi-in/aournalpp/issues/new"
    const val DEFAULT_LABELS = "bug"
    private const val MAX_STACK_SNIPPET_CHARS = 1800
    private const val MAX_BODY_CHARS = 5200

    /**
     * Pure URL builder testable on Host JVM without Android Uri APIs.
     */
    fun buildIssueUrl(
        metadata: DeviceMetadata,
        crashReport: CrashReport? = null,
        extraSummary: String? = null
    ): String {
        val title = if (crashReport != null) {
            val shortError = DiagnosticRedactor.redactText(
                crashReport.errorClass.substringAfterLast('.')
            ).take(60)
            "[Bug] Crash: $shortError (${crashReport.type.name})"
        } else {
            "[Bug] "
        }

        val body = buildIssueBody(metadata, crashReport, extraSummary)
        val encodedLabels = encode(DEFAULT_LABELS)
        val encodedTitle = encode(title)
        val encodedBody = encode(body)

        return "$REPO_ISSUES_NEW_URL?labels=$encodedLabels&title=$encodedTitle&body=$encodedBody"
    }

    fun buildIssueBody(
        metadata: DeviceMetadata,
        crashReport: CrashReport? = null,
        extraSummary: String? = null
    ): String {
        val sb = StringBuilder()
        sb.appendLine("## Description")
        sb.appendLine("<!-- Briefly describe what happened and how to reproduce it -->")
        sb.appendLine()
        sb.appendLine("## Steps to Reproduce")
        sb.appendLine("1. ")
        sb.appendLine("2. ")
        sb.appendLine("3. ")
        sb.appendLine()
        sb.appendLine("## Environment")
        sb.appendLine("- **App Version:** `${metadata.appVersionName}` (`${metadata.appVersionCode}`)")
        sb.appendLine("- **Device:** ${metadata.manufacturer} ${metadata.model} (`${metadata.device}`)")
        sb.appendLine("- **Android:** ${metadata.androidVersion} (API ${metadata.sdkInt})")
        sb.appendLine("- **ABIs:** ${metadata.supportedAbis.joinToString(", ")}")
        if (metadata.totalRamMb > 0) {
            sb.appendLine("- **Memory:** ${metadata.availableRamMb} MB free / ${metadata.totalRamMb} MB total")
        }

        if (!extraSummary.isNullOrBlank()) {
            sb.appendLine()
            sb.appendLine("## Diagnostics Summary")
            sb.appendLine(DiagnosticRedactor.redactText(extraSummary).take(600))
        }

        if (crashReport != null) {
            val safeError = DiagnosticRedactor.redactText("${crashReport.errorClass}: ${crashReport.errorMessage}")
                .take(400)
            val safeStack = DiagnosticRedactor.redactText(crashReport.stackTrace)
                .take(MAX_STACK_SNIPPET_CHARS)
            sb.appendLine()
            sb.appendLine("## Crash Summary")
            sb.appendLine("- **Report ID:** `${crashReport.id}`")
            sb.appendLine("- **Type:** `${crashReport.type.name}`")
            sb.appendLine("- **Process:** `${crashReport.processName}`")
            if (crashReport.exitCode != null) {
                sb.appendLine("- **Exit Code:** `${crashReport.exitCode}`")
            }
            sb.appendLine()
            sb.appendLine("```text")
            sb.appendLine(safeError)
            if (safeStack.isNotBlank()) {
                sb.appendLine(safeStack)
                if (crashReport.stackTrace.length > MAX_STACK_SNIPPET_CHARS) {
                    sb.appendLine("... (truncated; attach full diagnostic ZIP below)")
                }
            }
            sb.appendLine("```")
        }

        sb.appendLine()
        sb.appendLine("## Diagnostic Bundle")
        sb.appendLine("<!-- Optional: export the ZIP from Settings -> Logs & Crash Reports and drag/attach it here -->")

        val full = sb.toString()
        return if (full.length > MAX_BODY_CHARS) {
            full.take(MAX_BODY_CHARS) + "\n... (truncated)"
        } else {
            full
        }
    }

    fun openIssueInBrowser(
        context: Context,
        crashReport: CrashReport? = null,
        extraSummary: String? = null
    ) {
        try {
            val metadata = crashReport?.deviceMetadata ?: CrashHandler.extractDeviceMetadata(context)
            val url = buildIssueUrl(metadata, crashReport, extraSummary)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            dev.ilamparithi.aournalpp.ui.common.AppToastController.show(
                "Unable to open browser: ${e.localizedMessage ?: "Unknown error"}"
            )
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
