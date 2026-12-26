package dev.ilamparithi.aournalpp.logging

/**
 * Standard-level diagnostic redaction engine.
 *
 * Preserves device/OS/ABI specifications, stack traces, error messages, exit codes,
 * and runtime diagnostics while scrubbing credentials, tokens, passwords, auth headers,
 * URL userinfo, Sentry DSNs, and sensitive preference keys.
 */
object DiagnosticRedactor {

    private const val REDACTED = "[REDACTED]"

    private val AUTH_HEADER_REGEX = Regex(
        """(?i)\b(Authorization|Proxy-Authorization|X-Sentry-Auth|Cookie|Set-Cookie)\s*[:=]\s*([^\r\n;]+)"""
    )

    private val BEARER_OR_BASIC_REGEX = Regex(
        """(?i)\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=-]{6,}"""
    )

    private val URL_USERINFO_REGEX = Regex(
        """(https?|ftp|ftps|sftp|smb|webdav|webdavs)://([^:@/\s]+):([^@/\s]+)@"""
    )

    // Matches Sentry/GlitchTip DSNs containing public/secret key before '@'
    private val SENTRY_DSN_REGEX = Regex(
        """(https?)://([A-Fa-f0-9]{16,}(?::[A-Fa-f0-9]{16,})?)@([^/\s]+)/(\S+)"""
    )

    private val KEY_VALUE_SECRET_REGEX = Regex(
        """(?i)\b(password|passwd|pwd|client_secret|access_token|refresh_token|id_token|oauth_token|api_key|apikey|private_key|secret_key|session_id|token|secret)\b(\s*[:=]\s*)("[^"]*"|'[^']*'|[^\s,;&}"']+)"""
    )

    private val JSON_SECRET_REGEX = Regex(
        """(?i)("(?:password|passwd|pwd|client_secret|access_token|refresh_token|id_token|oauth_token|api_key|apikey|private_key|secret_key|secret|token|authorization|dsn|pref_custom_glitchtip_dsn)"\s*:\s*)"([^"]*)""""
    )

    private val SENSITIVE_PREF_KEY_MARKERS = listOf(
        "password",
        "passwd",
        "secret",
        "token",
        "oauth",
        "credential",
        "api_key",
        "apikey",
        "auth",
        "dsn",
        "cookie",
        "private_key",
        "keystore",
        "passphrase"
    )

    /**
     * Scrubs sensitive tokens, credentials, and URL userinfo from a single line or block of text.
     */
    fun redactText(input: String): String {
        if (input.isEmpty()) return input
        var result = input
        result = SENTRY_DSN_REGEX.replace(result) { m ->
            "${m.groupValues[1]}://$REDACTED@${m.groupValues[3]}/$REDACTED"
        }
        result = URL_USERINFO_REGEX.replace(result) { m ->
            "${m.groupValues[1]}://$REDACTED:$REDACTED@"
        }
        result = AUTH_HEADER_REGEX.replace(result) { m ->
            "${m.groupValues[1]}: $REDACTED"
        }
        result = BEARER_OR_BASIC_REGEX.replace(result) { m ->
            "${m.groupValues[1]} $REDACTED"
        }
        result = JSON_SECRET_REGEX.replace(result) { m ->
            "${m.groupValues[1]}\"$REDACTED\""
        }
        result = KEY_VALUE_SECRET_REGEX.replace(result) { m ->
            val key = m.groupValues[1]
            val sep = m.groupValues[2]
            val rawVal = m.groupValues[3]
            val wrapped = when {
                rawVal.startsWith("\"") && rawVal.endsWith("\"") -> "\"$REDACTED\""
                rawVal.startsWith("'") && rawVal.endsWith("'") -> "'$REDACTED'"
                else -> REDACTED
            }
            "$key$sep$wrapped"
        }
        return result
    }

    /**
     * Scrubs a list of log lines.
     */
    fun redactLines(lines: List<String>): List<String> = lines.map { redactText(it) }

    /**
     * Returns true when a preference key likely stores a credential, token, or DSN.
     */
    fun isSensitivePrefKey(key: String): Boolean {
        val lower = key.lowercase()
        return SENSITIVE_PREF_KEY_MARKERS.any { lower.contains(it) }
    }

    /**
     * Filters out sensitive preference keys and scrubs string values from remaining entries.
     */
    fun sanitizePreferences(entries: Map<String, *>): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        for ((key, value) in entries.toSortedMap()) {
            if (isSensitivePrefKey(key)) {
                out[key] = REDACTED
                continue
            }
            out[key] = when (value) {
                is String -> redactText(value)
                is Set<*> -> value.map { item -> if (item is String) redactText(item) else item.toString() }.sorted()
                is Boolean, is Int, is Long, is Float, is Double -> value
                null -> null
                else -> redactText(value.toString())
            }
        }
        return out
    }

    /**
     * Scrubs XML configuration files (such as Xournal++ `settings.xml`) by stripping sensitive
     * attribute values while preserving layout, stylus, audio, and runtime settings.
     */
    fun redactXml(xml: String): String {
        if (xml.isEmpty()) return xml
        var result = redactText(xml)
        // Redact any property element whose name looks sensitive
        val sensitivePropertyRegex = Regex(
            """(?i)(<property\s+[^>]*name="(?:[^"]*(?:password|token|secret|auth|api_key|credential)[^"]*)"[^>]*value=")([^"]*)(")"""
        )
        result = sensitivePropertyRegex.replace(result) { m ->
            "${m.groupValues[1]}$REDACTED${m.groupValues[3]}"
        }
        return result
    }
}
