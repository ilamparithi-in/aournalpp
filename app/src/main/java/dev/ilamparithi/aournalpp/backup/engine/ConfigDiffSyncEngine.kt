package dev.ilamparithi.aournalpp.backup.engine

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.security.MessageDigest

/**
 * Dedicated sub-engine for configuration file detection, structural JSON equality comparison,
 * content hash calculation, and differential change analysis.
 */
object ConfigDiffSyncEngine {

    /** Set of known configuration file basenames. */
    private val KNOWN_CONFIG_FILENAMES = setOf(
        "x11_prefs.json",
        "app_settings.json",
        "backup_prefs.json",
        "document_hub_prefs.json",
        "exclusion_filter.json",
        "settings.xml",
        "settings.ini",
        "sync_mappings.json",
        ".aoppfolder"
    )

    /** Set of common text-based file extensions. */
    private val TEXT_EXTENSIONS = setOf(
        "txt",
        "text",
        "md",
        "markdown",
        "mdown",
        "mkdn",
        "mkd",
        "json",
        "xml",
        "ini",
        "conf",
        "cfg",
        "properties",
        "yaml",
        "yml",
        "toml",
        "csv",
        "tsv",
        "log",
        "gpl",
        "html",
        "htm",
        "svg",
        "css",
        "js",
        "ts",
        "py",
        "sh",
        "bash",
        "lua",
        "tex",
        "bib",
        "rst",
        "org"
    )

    /** Known root-level files allowed directly inside `.config/`. */
    private val ALLOWED_CONFIG_ROOT_FILES = setOf(
        "app_settings.json",
        "x11_prefs.json",
        "backup_prefs.json",
        "document_hub_prefs.json",
        "exclusion_filter.json",
        "sync_mappings.json",
        "palette.gpl"
    )

    private val ALLOWED_XOURNALPP_EXTENSIONS = setOf("xml", "ini", "gpl", "lua")

    /**
     * Validates that a `.config/...` relative path conforms to the structured `.config` layout.
     * Prevents arbitrary or misplaced files inside `.config/` from being synced or treated as config.
     */
    fun isAllowedConfigRelativePath(pathOrName: String): Boolean {
        val clean = pathOrName.replace('\\', '/').trim('/')
        if (!clean.startsWith(".config/")) return false
        val configRel = clean.removePrefix(".config/")
        if (configRel.isEmpty()) return false

        val parts = configRel.split('/')
        if (parts.any { it.isEmpty() || it == ".." }) return false

        if (parts.size == 1) {
            return parts[0].lowercase() in ALLOWED_CONFIG_ROOT_FILES
        }

        return when (parts[0]) {
            "xournalpp" -> when (parts.size) {
                2 -> File(parts[1]).extension.lowercase() in ALLOWED_XOURNALPP_EXTENSIONS
                3 -> parts[1] == "palettes" && File(parts[2]).extension.lowercase() == "gpl" ||
                        parts[1] == "plugins" && File(parts[2]).extension.lowercase() == "lua"
                4 -> parts[1] == "plugins" && File(parts[3]).extension.lowercase() == "lua"
                else -> false
            }
            "openbox" -> parts.size == 2 && File(parts[1]).extension.lowercase() == "xml"
            "gtk-3.0" -> parts.size == 2 && parts[1] in setOf("settings.ini", "bookmarks")
            else -> false
        }
    }

    /**
     * Identifies whether the given file path or file name corresponds to an application configuration file.
     */
    fun isConfigFile(pathOrName: String): Boolean {
        val clean = pathOrName.replace('\\', '/')
        val fileName = File(clean).name.lowercase()
        return fileName in KNOWN_CONFIG_FILENAMES || isAllowedConfigRelativePath(clean)
    }

    /**
     * Identifies whether the given file path or file name corresponds to a text-based format
     * (including Markdown notes, plain text, and configuration files).
     */
    fun isTextBasedFile(pathOrName: String): Boolean {
        if (isConfigFile(pathOrName)) return true
        val clean = pathOrName.replace('\\', '/')
        val ext = File(clean).extension.lowercase()
        return ext in TEXT_EXTENSIONS || clean.endsWith(".md", ignoreCase = true) || clean.endsWith(".markdown", ignoreCase = true)
    }

    /**
     * Determines whether two files differ in actual content.
     * Uses SHA-256 hashing, semantic JSON comparison for .json files,
     * and whitespace-trimmed line comparison for configuration/text formats.
     */
    fun hasContentChanges(f1: File, f2: File): Boolean {
        if (!f1.exists() || !f2.exists()) return true
        if (f1.length() == 0L && f2.length() == 0L) return false
        val hash1 = calculateFileHash(f1)
        val hash2 = calculateFileHash(f2)
        if (hash1.isNotEmpty() && hash1 == hash2) {
            return false
        }
        val ext = f1.extension.lowercase()
        if (ext == "json" || f1.name.equals(".aoppfolder", ignoreCase = true)) {
            return try {
                !areJsonFilesEqual(f1, f2)
            } catch (_: Exception) {
                val lines1 = f1.readLines().map { it.trim() }.filter { it.isNotEmpty() }
                val lines2 = f2.readLines().map { it.trim() }.filter { it.isNotEmpty() }
                lines1 != lines2
            }
        }
        if (isTextBasedFile(f1.name) || isTextBasedFile(f2.name)) {
            return try {
                val lines1 = f1.readLines().map { it.trim() }.filter { it.isNotEmpty() }
                val lines2 = f2.readLines().map { it.trim() }.filter { it.isNotEmpty() }
                lines1 != lines2
            } catch (_: Exception) {
                true
            }
        }
        return true
    }

    /**
     * Compares two JSON files for structural and value equality.
     */
    fun areJsonFilesEqual(f1: File, f2: File): Boolean {
        return areJsonStringsEqual(f1.readText(Charsets.UTF_8), f2.readText(Charsets.UTF_8))
    }

    /**
     * Parses and compares two raw JSON strings (objects, arrays, or top-level primitives)
     * for structural and strict-type value equality. Throws [org.json.JSONException] on invalid JSON.
     */
    fun areJsonStringsEqual(left: String, right: String): Boolean {
        val v1 = parseStrictJsonValue(left)
        val v2 = parseStrictJsonValue(right)
        return areJsonValuesEqual(v1, v2)
    }

    private fun parseStrictJsonValue(raw: String): Any? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw org.json.JSONException("Empty JSON input")
        val tokener = JSONTokener(trimmed)
        val value = tokener.nextValue()
        val trailing = tokener.nextClean()
        if (trailing.code != 0) {
            throw org.json.JSONException("Unexpected trailing character '$trailing' in JSON input")
        }
        return value
    }

    /**
     * Recursively verifies that two JSON objects contain equivalent keys and values.
     */
    fun areJsonObjectsEqual(j1: JSONObject, j2: JSONObject): Boolean {
        if (j1.length() != j2.length()) return false
        val keys = j1.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!j2.has(key)) return false
            val v1 = j1.get(key)
            val v2 = j2.get(key)
            if (!areJsonValuesEqual(v1, v2)) return false
        }
        return true
    }

    /**
     * Recursively verifies that two JSON array elements match in order and value.
     */
    fun areJsonArraysEqual(a1: JSONArray, a2: JSONArray): Boolean {
        if (a1.length() != a2.length()) return false
        for (i in 0 until a1.length()) {
            if (!areJsonValuesEqual(a1.get(i), a2.get(i))) return false
        }
        return true
    }

    /**
     * Evaluates strict-type equality between two JSON node values.
     */
    fun areJsonValuesEqual(v1: Any?, v2: Any?): Boolean {
        val n1 = if (v1 == null || v1 === JSONObject.NULL) null else v1
        val n2 = if (v2 == null || v2 === JSONObject.NULL) null else v2
        if (n1 == null && n2 == null) return true
        if (n1 == null || n2 == null) return false
        if (n1 is JSONObject && n2 is JSONObject) return areJsonObjectsEqual(n1, n2)
        if (n1 is JSONArray && n2 is JSONArray) return areJsonArraysEqual(n1, n2)
        if (n1 is Number && n2 is Number) return n1.toDouble() == n2.toDouble()
        if (n1 is Boolean && n2 is Boolean) return n1 == n2
        if (n1 is String && n2 is String) return n1 == n2
        return false
    }

    /**
     * Computes the SHA-256 hexadecimal hash for a local file.
     */
    fun calculateFileHash(file: File): String {
        if (!file.exists() || !file.isFile || file.length() == 0L) return ""
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }
}
