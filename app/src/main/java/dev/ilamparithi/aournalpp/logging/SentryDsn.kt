package dev.ilamparithi.aournalpp.logging

import java.net.URI

/**
 * Parsed GlitchTip / Sentry DSN used to build envelope ingestion requests.
 */
data class SentryDsn(
    val rawDsn: String,
    val scheme: String,
    val publicKey: String,
    val host: String,
    val port: Int?,
    val basePath: String,
    val projectId: String
) {
    /**
     * Full ingestion URL (`{scheme}://{host}[:{port}]{basePath}/api/{projectId}/envelope/`).
     */
    val envelopeUrl: String
        get() {
            val portPart = if (port != null && port > 0) ":$port" else ""
            val normalizedPath = basePath.trimEnd('/')
            return "$scheme://$host$portPart$normalizedPath/api/$projectId/envelope/"
        }

    /**
     * Value for the `X-Sentry-Auth` HTTP header.
     */
    val authHeader: String
        get() = "Sentry sentry_version=7, sentry_client=$SENTRY_CLIENT_NAME, sentry_key=$publicKey"

    companion object {
        const val SENTRY_CLIENT_NAME = "aournalpp-android/1.0"

        /**
         * Parses a Sentry / GlitchTip DSN string, returning null when blank or malformed.
         */
        fun parse(raw: String?): SentryDsn? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val uri = try {
                URI(trimmed)
            } catch (_: Exception) {
                return null
            }

            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "https" && scheme != "http") return null

            val userInfo = uri.rawUserInfo ?: return null
            val publicKey = userInfo.substringBefore(':').trim()
            if (publicKey.isEmpty()) return null

            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val port = if (uri.port != -1) uri.port else null

            val rawPath = uri.path?.trim().orEmpty()
            val segments = rawPath.split('/').filter { it.isNotEmpty() }
            if (segments.isEmpty()) return null

            val projectId = segments.last()
            if (!projectId.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return null

            val basePath = if (segments.size > 1) {
                "/" + segments.dropLast(1).joinToString("/")
            } else {
                ""
            }

            return SentryDsn(
                rawDsn = trimmed,
                scheme = scheme,
                publicKey = publicKey,
                host = host,
                port = port,
                basePath = basePath,
                projectId = projectId
            )
        }
    }
}
