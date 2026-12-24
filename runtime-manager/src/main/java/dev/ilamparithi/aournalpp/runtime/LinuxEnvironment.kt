package dev.ilamparithi.aournalpp.runtime

import android.content.Context
import android.os.Environment
import android.system.Os
import android.util.Log
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class LinuxEnvironment(private val context: Context) {
    companion object {
        private const val TAG = "LinuxEnvironment"
        const val PREF_KEY_NOTES_DIR = "pref_notes_dir"
        const val PREF_KEY_APP_THEME = AppPreferences.PREF_KEY_APP_THEME
        const val PREF_KEY_GTK_THEME = "pref_gtk_theme"
        const val PREF_KEY_WALLPAPER_MODE = AppPreferences.PREF_KEY_WALLPAPER_MODE
        const val PREF_KEY_PENDING_AUTOLOAD_NOTIFICATION = AppPreferences.PREF_KEY_PENDING_AUTOLOAD_NOTIFICATION
        const val PREF_KEY_AUDIO_DIR = "pref_special_audio_dir"
        const val PREF_KEY_IMPORTED_DIR = "pref_special_imported_dir"
        const val PREF_KEY_EMERGENCY_DIR = "pref_special_emergency_dir"
        const val PREF_KEY_ONBOARDING_COMPLETED = AppPreferences.PREF_KEY_ONBOARDING_COMPLETED
        const val PREF_KEY_REDUCE_ANIMATIONS = AppPreferences.PREF_KEY_REDUCE_ANIMATIONS

        /**
         * Executes [processBuilder], draining stdout/stderr streams concurrently before waiting
         * with [timeoutSeconds] so child processes never deadlock on full OS pipe buffers.
         */
        fun runProcessWithDrain(
            processBuilder: ProcessBuilder,
            timeoutSeconds: Long = 30L
        ): Pair<Int, String> {
            val process = processBuilder.start()
            val errOutput = StringBuilder()
            val errThread = Thread {
                try {
                    process.errorStream.bufferedReader().use { reader ->
                        errOutput.append(reader.readText())
                    }
                } catch (_: Exception) {
                }
            }.apply {
                isDaemon = true
                start()
            }

            val stdOutput = try {
                process.inputStream.bufferedReader().use { it.readText() }
            } catch (_: Exception) {
                ""
            }

            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                errThread.join(500L)
                return -1 to "Process timed out after ${timeoutSeconds}s"
            }
            errThread.join(1000L)

            val combined = buildString {
                if (stdOutput.isNotBlank()) append(stdOutput)
                if (errOutput.isNotBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(errOutput)
                }
            }
            return process.exitValue() to combined
        }

        /**
         * Sanitizes Xournal++ settings XML content by ensuring 'autoloadMostRecent' and legacy 'autoloadLastFile'
         * are overridden to "false", and injecting 'autoloadMostRecent' if absent.
         *
         * @return Pair of updated XML content and boolean indicating whether an active preference was overridden.
         */
        fun overrideAutoloadInXml(xmlContent: String): Pair<String, Boolean> {
            var content = xmlContent
            var overridden = false

            val propertyNames = listOf("autoloadMostRecent", "autoloadLastFile")
            for (prop in propertyNames) {
                val propRegex = Regex("""<property\b(?=[^>]*\bname\s*=\s*["']$prop["'])(?=[^>]*\bvalue\s*=\s*["']([^"']*)["'])[^>]*/>""")
                val match = propRegex.find(content)

                if (match != null) {
                    val currentValue = match.groupValues[1].trim()
                    val isEnabled = currentValue.equals("true", ignoreCase = true) ||
                            currentValue == "1" ||
                            currentValue.equals("yes", ignoreCase = true) ||
                            currentValue.equals("on", ignoreCase = true)

                    if (isEnabled) {
                        content = content.replace(match.value, "<property name=\"$prop\" value=\"false\"/>")
                        overridden = true
                    }
                }
            }

            if (!content.contains("autoloadMostRecent") && content.contains("</settings>")) {
                content = content.replace("</settings>", "  <property name=\"autoloadMostRecent\" value=\"false\"/>\n</settings>")
            }

            return Pair(content, overridden)
        }

        /**
         * Creates workspace special directories (`Emergency Saves`, `Imported`, `Audio`) and
         * seeds missing `.aoppfolder` metadata files.
         */
        fun ensureWorkspaceDirectories(emergencyDir: File, importedDir: File, audioDir: File) {
            if (!emergencyDir.exists()) {
                emergencyDir.mkdirs()
            }
            val emergencyMeta = File(emergencyDir, ".aoppfolder")
            if (!emergencyMeta.exists()) {
                try {
                    emergencyMeta.writeText(
                        """
                        {
                          "role": "emergency",
                          "color": "#F44336",
                          "icon": "emergency",
                          "pinned": true
                        }
                        """.trimIndent()
                    )
                } catch (_: Exception) {
                }
            }

            if (!importedDir.exists()) {
                importedDir.mkdirs()
            }
            val importedMeta = File(importedDir, ".aoppfolder")
            if (!importedMeta.exists()) {
                try {
                    importedMeta.writeText(
                        """
                        {
                          "role": "import",
                          "icon": "import",
                          "pinned": true
                        }
                        """.trimIndent()
                    )
                } catch (_: Exception) {
                }
            }

            if (!audioDir.exists()) {
                audioDir.mkdirs()
            }
            val audioMeta = File(audioDir, ".aoppfolder")
            if (!audioMeta.exists()) {
                try {
                    audioMeta.writeText(
                        """
                        {
                          "role": "audio",
                          "icon": "audio"
                        }
                        """.trimIndent()
                    )
                } catch (_: Exception) {
                }
            }
        }

        fun resolveGtkDarkTheme(pref: String?, systemInDark: Boolean): Boolean = when (pref) {
            "light" -> false
            "dark" -> true
            else -> systemInDark
        }
    }

    val appPreferences = AppPreferences(context)

    fun isReduceAnimations(): Boolean = appPreferences.isReduceAnimations()

    fun setReduceAnimations(reduce: Boolean) = appPreferences.setReduceAnimations(reduce)

    fun isOnboardingCompleted(): Boolean = appPreferences.isOnboardingCompleted()

    fun setOnboardingCompleted(completed: Boolean) = appPreferences.setOnboardingCompleted(completed)

    val rootDir: File = context.filesDir
    val usrDir: File = File(rootDir, "usr")
    val binDir: File = File(usrDir, "bin")
    val libDir: File = File(usrDir, "lib")
    val shareDir: File = File(usrDir, "share")
    val tmpDir: File = File(usrDir, "tmp")
    val homeDir: File = File(rootDir, "home")
    val configDir: File = File(homeDir, ".config")
    val xournalConfigDir: File = File(configDir, "xournalpp")
    val openboxConfigDir: File = File(configDir, "openbox")
    val cacheDir: File = File(usrDir, "var/cache")
    val dataHomeDir: File = File(usrDir, "var/data")
    val nativeLibDir: File
        get() = File(context.applicationInfo.nativeLibraryDir)

    fun resolveExecutable(name: String): File {
        val candidates = listOf(
            "lib" + name.replace('-', '_') + ".so",
            "lib$name.so",
            name
        )
        for (candidate in candidates) {
            val nativeFile = File(nativeLibDir, candidate)
            if (nativeFile.exists() && nativeFile.canExecute()) {
                return nativeFile
            }
        }
        return File(binDir, name)
    }

    val defaultNotesDir: File
        get() = File(Environment.getExternalStorageDirectory(), "Documents/Notes")

    /**
     * App-private internal notes folder (`files/home/Notes`).
     * Exempt from Scoped Storage / `MANAGE_EXTERNAL_STORAGE` and already exposed via
     * FileProvider (`internal_notes`), though deleted on app uninstall or data clear.
     */
    val appDataNotesDir: File
        get() = File(homeDir, "Notes")

    val sharedDocumentsNotesDir: File
        get() = getNotesDirectory()

    val sharedDownloadsDir: File
        get() = File(Environment.getExternalStorageDirectory(), "Download")

    fun isAppDataFolder(dir: File = getNotesDirectory()): Boolean =
        StorageLocationPolicy.isAppDataDirectory(
            dir = dir,
            appFilesDir = rootDir,
            appExternalFilesDir = try { context.getExternalFilesDir(null) } catch (_: Exception) { null }
        )

    fun isUsingAppDataFolder(): Boolean = isAppDataFolder(getNotesDirectory())

    fun requiresStoragePermission(dir: File = getNotesDirectory()): Boolean =
        StorageLocationPolicy.requiresStoragePermission(
            dir = dir,
            appFilesDir = rootDir,
            appExternalFilesDir = try { context.getExternalFilesDir(null) } catch (_: Exception) { null }
        )

    fun getNotesDirectory(): File {
        val prefs = AppPreferences.getGeneralPrefs(context)
        val savedPath = prefs.getString(PREF_KEY_NOTES_DIR, null)
        return if (!savedPath.isNullOrBlank()) {
            File(savedPath)
        } else {
            defaultNotesDir
        }
    }

    fun getEmergencySavesDirectory(): File {
        val prefs = AppPreferences.getGeneralPrefs(context)
        val savedPath = prefs.getString(PREF_KEY_EMERGENCY_DIR, null)
        return if (!savedPath.isNullOrBlank()) {
            val f = File(savedPath)
            if (f.exists()) f else File(getNotesDirectory(), "Emergency Saves")
        } else {
            File(getNotesDirectory(), "Emergency Saves")
        }
    }

    fun getImportedDirectory(): File {
        val prefs = AppPreferences.getGeneralPrefs(context)
        val savedPath = prefs.getString(PREF_KEY_IMPORTED_DIR, null)
        return if (!savedPath.isNullOrBlank()) {
            val f = File(savedPath)
            if (f.exists()) f else File(getNotesDirectory(), "Imported")
        } else {
            File(getNotesDirectory(), "Imported")
        }
    }

    fun getAudioDirectory(): File {
        val prefs = AppPreferences.getGeneralPrefs(context)
        val savedPath = prefs.getString(PREF_KEY_AUDIO_DIR, null)
        return if (!savedPath.isNullOrBlank()) {
            val f = File(savedPath)
            if (f.exists()) f else File(getNotesDirectory(), "Audio")
        } else {
            File(getNotesDirectory(), "Audio")
        }
    }

    fun ensureWorkspaceDirectories() {
        ensureWorkspaceDirectories(
            emergencyDir = getEmergencySavesDirectory(),
            importedDir = getImportedDirectory(),
            audioDir = getAudioDirectory()
        )
    }

    fun setSpecialDirectoryPath(role: String, newPath: String) {
        val prefs = AppPreferences.getGeneralPrefs(context)
        val prefKey = when (role.lowercase()) {
            "emergency" -> PREF_KEY_EMERGENCY_DIR
            "import", "imported" -> PREF_KEY_IMPORTED_DIR
            "audio" -> PREF_KEY_AUDIO_DIR
            else -> null
        }
        if (prefKey != null) {
            prefs.edit().putString(prefKey, newPath).apply()
        }
    }

    fun setNotesDirectory(newPath: String, syncConfigFromOld: Boolean = true) {
        val oldNotesDir = getNotesDirectory()
        val prefs = AppPreferences.getGeneralPrefs(context)
        prefs.edit().putString(PREF_KEY_NOTES_DIR, newPath).apply()
        val newNotesDir = File(newPath)
        if (syncConfigFromOld) {
            NotesHomeConfigManager.copyConfigToNewNotesHome(oldNotesDir, newNotesDir, context, this)
        }
        ensureDirectoryTree()
        ensureGtkBookmarks()
    }

    /**
     * Updates PREF_KEY_NOTES_DIR without creating folders or writing bookmarks eagerly.
     * Use this during onboarding or restore flows before external configs are finalized.
     */
    fun setNotesDirectoryPathOnly(newPath: String) {
        val prefs = AppPreferences.getGeneralPrefs(context)
        prefs.edit().putString(PREF_KEY_NOTES_DIR, newPath).apply()
    }

    fun isToolbarEnabled(): Boolean {
        val prefs = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
        return prefs.getBoolean("toolbarEnabled", true)
    }

    fun generateOpenboxConfig(
        snapLayoutActive: Boolean = false,
        toolbarEnabled: Boolean = isToolbarEnabled(),
        viewportWidth: Int = 0,
        viewportHeight: Int = 0
    ): String {
        val prefs = AppPreferences.getGeneralPrefs(context)
        val selectedScale = prefs.getString("pref_ui_scale", "1.0") ?: "1.0"
        val scaleFloat = (selectedScale.toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 4.0f)
        val localeDir = File(shareDir, "locale").takeIf { it.exists() }
        val activeLocale = LinuxLocaleManager.getSavedLocale(context)
        val effectiveWidth = if (viewportWidth > 0) viewportWidth else context.resources.displayMetrics.widthPixels
        val effectiveHeight = if (viewportHeight > 0) viewportHeight else context.resources.displayMetrics.heightPixels

        return DesktopConfigGenerator.generateOpenboxConfig(
            snapLayoutActive = snapLayoutActive,
            toolbarEnabled = toolbarEnabled,
            viewportWidth = effectiveWidth,
            viewportHeight = effectiveHeight,
            uiScale = scaleFloat,
            localeDir = localeDir,
            activeLocale = activeLocale
        )
    }

    fun updateOpenboxSnapMode(
        snapLayoutActive: Boolean,
        toolbarEnabled: Boolean = isToolbarEnabled(),
        viewportWidth: Int = 0,
        viewportHeight: Int = 0
    ) {
        val prefs = AppPreferences.getGeneralPrefs(context)
        val selectedScale = prefs.getString("pref_ui_scale", "1.0") ?: "1.0"
        val scaleFloat = (selectedScale.toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 4.0f)
        val localeDir = File(shareDir, "locale").takeIf { it.exists() }
        val activeLocale = LinuxLocaleManager.getSavedLocale(context)
        val effectiveWidth = if (viewportWidth > 0) viewportWidth else context.resources.displayMetrics.widthPixels
        val effectiveHeight = if (viewportHeight > 0) viewportHeight else context.resources.displayMetrics.heightPixels

        DesktopConfigGenerator.updateOpenboxSnapMode(
            openboxConfigDir = openboxConfigDir,
            snapLayoutActive = snapLayoutActive,
            toolbarEnabled = toolbarEnabled,
            viewportWidth = effectiveWidth,
            viewportHeight = effectiveHeight,
            uiScale = scaleFloat,
            localeDir = localeDir,
            activeLocale = activeLocale
        )
    }

    fun ensureDirectoryTree() {
        val dirs = listOf(
            rootDir, usrDir, binDir, libDir, shareDir, tmpDir, homeDir, configDir, xournalConfigDir, openboxConfigDir,
            cacheDir, dataHomeDir
        )
        dirs.forEach {
            if (!it.exists()) {
                it.mkdirs()
            }
        }
        try {
            android.system.Os.chmod(tmpDir.absolutePath, 448) // 0700
        } catch (_: Exception) {
        }

        // Provision Openbox kiosk auto-maximization rules (normal windows maximized, dialogs with borders and center placement)
        updateOpenboxSnapMode(false, isToolbarEnabled())
        // Symlink xournalpp share assets into homeDir for runtime lookup
        val xoppShareDir = File(shareDir, "xournalpp")
        if (xoppShareDir.exists()) {
            listOf("ui", "palettes", "plugins", "resources").forEach { subDirName ->
                val targetSub = File(xoppShareDir, subDirName)
                val homeLink = File(homeDir, subDirName)
                if (targetSub.exists() && !homeLink.exists()) {
                    try {
                        java.nio.file.Files.createSymbolicLink(homeLink.toPath(), targetSub.toPath())
                    } catch (e: Exception) {
                        // ignore
                    }
                }
            }
            val homeShareLink = File(homeDir, "share")
            if (!homeShareLink.exists()) {
                try {
                    java.nio.file.Files.createSymbolicLink(homeShareLink.toPath(), shareDir.toPath())
                } catch (e: Exception) {
                    // ignore
                }
            }
        }

        // Symlink share/locale into homeDir for runtime and gettext discovery
        val localeShareDir = File(shareDir, "locale")
        val homeLocaleLink = File(homeDir, "locale")
        if (localeShareDir.exists() && !homeLocaleLink.exists()) {
            try {
                java.nio.file.Files.createSymbolicLink(homeLocaleLink.toPath(), localeShareDir.toPath())
            } catch (e: Exception) {
                // ignore
            }
        }
        val homeShareLocale = File(homeDir, "share/locale")
        if (localeShareDir.exists() && !homeShareLocale.exists()) {
            try {
                homeShareLocale.parentFile?.mkdirs()
                java.nio.file.Files.createSymbolicLink(homeShareLocale.toPath(), localeShareDir.toPath())
            } catch (e: Exception) {
                // ignore
            }
        }

        // Self-heal: Compile GLib GSettings schemas if gschemas.compiled is missing
        compileGlibSchemas(onlyIfMissing = true)

        // Self-heal: Generate GDK Pixbuf loaders.cache if missing or empty
        generateGdkPixbufLoadersCache(onlyIfMissing = true)

        // Self-heal: Ensure fontconfig fonts.conf points strictly to private XDG and internal cache dirs,
        // avoiding relative var/cache/fontconfig polluting user directories.
        val fontsConf = File(usrDir, "etc/fonts/fonts.conf")
        val fontCacheDir = File(cacheDir, "fontconfig").apply { mkdirs() }
        val needsFontsConfUpdate = !fontsConf.exists() || try {
            val content = fontsConf.readText()
            content.contains("""prefix="default">var/cache/fontconfig""") || !content.contains(fontCacheDir.absolutePath)
        } catch (_: Exception) { true }

        if (needsFontsConfUpdate) {
            try {
                fontsConf.parentFile?.mkdirs()
                fontsConf.writeText(
                    """
                    <?xml version="1.0"?>
                    <!DOCTYPE fontconfig SYSTEM "urn:fontconfig:fonts.dtd">
                    <fontconfig>
                        <dir>/system/fonts</dir>
                        <dir prefix="xdg">fonts</dir>
                        <dir prefix="default">share/fonts</dir>
                        <cachedir prefix="xdg">fontconfig</cachedir>
                        <cachedir>${fontCacheDir.absolutePath}</cachedir>
                    </fontconfig>
                    """.trimIndent()
                )
                Log.i(TAG, "Self-healed & updated fontconfig configuration at ${fontsConf.absolutePath}")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to update fonts.conf during ensureDirectoryTree", e)
            }
        }

        if (isOnboardingCompleted()) {
            // Clean up rogue notesDir/var created by earlier fontconfig versions
            try {
                val rogueVar = File(getNotesDirectory(), "var")
                if (rogueVar.exists() && rogueVar.isDirectory) {
                    val subFiles = rogueVar.walkBottomUp().toList()
                    val isOnlyFontConfig = subFiles.all { it.isDirectory || it.name.endsWith(".cache-12") || it.name.endsWith(".cache-7") || it.name == "CACHEDIR.TAG" || it.parentFile?.name == "fontconfig" }
                    if (isOnlyFontConfig) {
                        rogueVar.deleteRecursively()
                        Log.i(TAG, "Cleaned up rogue fontconfig var directory in notes directory: ${rogueVar.absolutePath}")
                    }
                }
            } catch (e: Exception) {
                // ignore
            }
        }

        if (isOnboardingCompleted()) {
            setupStorageSymlinks()
            ensureWorkspaceDirectories()
            writeGtkSettings(overwriteIfExists = false)
            ensureXournalppSettings()
            ensureMenuBarShortcuts()
            checkAndQuarantineEmergencySave()
            NotesHomeConfigManager.sync(context, this)
        } else {
            Log.i(TAG, "Skipping workspace and external storage configuration: onboarding not completed yet")
        }
    }

    /**
     * Compiles GLib GSettings schemas using [runProcessWithDrain] so large tool output cannot
     * deadlock [Process.waitFor].
     */
    fun compileGlibSchemas(onlyIfMissing: Boolean = false) {
        val schemasDir = File(shareDir, "glib-2.0/schemas")
        val compiledSchema = File(schemasDir, "gschemas.compiled")
        if (onlyIfMissing && compiledSchema.exists()) return
        val compileSchemasBin = resolveExecutable("glib-compile-schemas")
        if (!compileSchemasBin.exists() || !schemasDir.exists()) return
        try {
            val pb = ProcessBuilder(compileSchemasBin.absolutePath, schemasDir.absolutePath)
                .directory(homeDir)
                .redirectErrorStream(true)
            pb.environment().putAll(getEnvMap())
            val (exitCode, output) = runProcessWithDrain(pb)
            if (exitCode == 0) {
                Log.i(TAG, "Compiled glib schemas successfully in ${schemasDir.absolutePath}")
            } else {
                Log.w(TAG, "glib-compile-schemas exited with code $exitCode: ${output.take(500)}")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to compile glib schemas", e)
        }
    }

    /**
     * Generates gdk-pixbuf `loaders.cache` using [runProcessWithDrain] to drain stderr while writing
     * stdout directly to the cache file.
     */
    fun generateGdkPixbufLoadersCache(onlyIfMissing: Boolean = false) {
        val gdkDir = File(libDir, "gdk-pixbuf-2.0/2.10.0")
        val loadersCache = File(gdkDir, "loaders.cache")
        if (onlyIfMissing && loadersCache.exists() && loadersCache.length() > 0L) return
        val loadersDir = File(gdkDir, "loaders")
        val queryLoadersBin = resolveExecutable("gdk-pixbuf-query-loaders")
        if (!queryLoadersBin.exists() || !loadersDir.exists()) return
        val tempCache = File(gdkDir, "loaders.cache.tmp")
        try {
            val loaderFiles = loadersDir.listFiles { _, name -> name.endsWith(".so") }
            if (loaderFiles.isNullOrEmpty()) return
            val cmd = mutableListOf(queryLoadersBin.absolutePath)
            loaderFiles.forEach { cmd.add(it.absolutePath) }
            val pb = ProcessBuilder(cmd)
                .directory(homeDir)
                .redirectOutput(tempCache)
            pb.environment().putAll(getEnvMap())
            val (exitCode, output) = runProcessWithDrain(pb)
            if (exitCode == 0 && tempCache.exists() && tempCache.length() > 0L) {
                if (loadersCache.exists()) loadersCache.delete()
                if (!tempCache.renameTo(loadersCache)) {
                    tempCache.copyTo(loadersCache, overwrite = true)
                    tempCache.delete()
                }
                Log.i(TAG, "Generated gdk-pixbuf loaders.cache successfully")
            } else {
                tempCache.delete()
                Log.w(TAG, "gdk-pixbuf-query-loaders exited with code $exitCode: ${output.take(500)}")
            }
        } catch (e: Exception) {
            tempCache.delete()
            Log.w(TAG, "Failed to generate gdk-pixbuf loaders.cache", e)
        }
    }

    val quarantineRecoveryDir: File by lazy {
        val baseCache = context.cacheDir ?: File(context.filesDir?.path?.takeIf { it.isNotEmpty() } ?: ".", "cache")
        File(baseCache, "recovery").apply { mkdirs() }
    }

    fun isEmergencyRecoveryEnabled(): Boolean {
        val prefs = AppPreferences.getGeneralPrefs(context)
        return prefs.getBoolean("pref_intelligent_emergency_recovery", true)
    }

    @Synchronized
    fun checkAndQuarantineEmergencySave(): File? {
        if (!isEmergencyRecoveryEnabled()) {
            // Subsystem disabled: do not quarantine or delete; leave for native X11 Xournal++ dialog
            return null
        }
        try {
            val emergencyFile = File(xournalConfigDir, "emergencysave.xopp")
            if (emergencyFile.exists() && emergencyFile.length() > 0) {
                if (isEmergencySaveBlank(emergencyFile)) {
                    Log.i(TAG, "emergencysave.xopp is a blank default template (zero user content); discarding.")
                    emergencyFile.delete()
                    clearQuarantinedEmergencySave()
                    return null
                }
                if (isEmergencySaveDuplicateOfSavedFile(emergencyFile)) {
                    Log.i(TAG, "emergencysave.xopp matches the cleanly saved active note; discarding duplicate.")
                    emergencyFile.delete()
                    clearQuarantinedEmergencySave()
                    return null
                }
                val quarantined = File(quarantineRecoveryDir, "quarantined_emergencysave.xopp")
                emergencyFile.copyTo(quarantined, overwrite = true)
                emergencyFile.delete()
                Log.i(TAG, "Quarantined genuine unsaved emergencysave.xopp to ${quarantined.absolutePath}")
                return quarantined
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to quarantine emergency save file", e)
        }
        return getQuarantinedEmergencySave()
    }

    private fun isEmergencySaveBlank(emergencyFile: File): Boolean {
        if (!emergencyFile.exists() || emergencyFile.length() == 0L) return true
        val bytes = getDecompressedBytes(emergencyFile)
        if (bytes.isEmpty()) return true
        val text = try {
            String(bytes, Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
        if (text.isBlank()) return true
        // If it contains no strokes, text items, or images, it is an empty blank document
        val hasContent = text.contains("<stroke") ||
                text.contains("<text") ||
                text.contains("<image") ||
                text.contains("<teximage")
        return !hasContent
    }

    private fun isEmergencySaveDuplicateOfSavedFile(emergencyFile: File): Boolean {
        if (!emergencyFile.exists() || emergencyFile.length() == 0L) return true

        val prefs = AppPreferences.getGeneralPrefs(context)
        val lastOpenedPath = prefs.getString("pref_last_opened_note_path", null)

        if (!lastOpenedPath.isNullOrBlank()) {
            val lastNote = File(lastOpenedPath)
            if (lastNote.exists() && lastNote.isFile && lastNote.length() > 0L) {
                val emergencyBytes = getDecompressedBytes(emergencyFile)
                val noteBytes = getDecompressedBytes(lastNote)
                if (emergencyBytes.isNotEmpty() && emergencyBytes.contentEquals(noteBytes)) {
                    return true
                }
            }
        }
        return false
    }

    private fun getDecompressedBytes(file: File): ByteArray {
        return try {
            java.util.zip.GZIPInputStream(file.inputStream()).use { it.readBytes() }
        } catch (e: Exception) {
            try {
                file.readBytes()
            } catch (e2: Exception) {
                ByteArray(0)
            }
        }
    }

    @Synchronized
    fun getQuarantinedEmergencySave(): File? {
        if (!isEmergencyRecoveryEnabled()) {
            val file = File(quarantineRecoveryDir, "quarantined_emergencysave.xopp")
            if (file.exists() && file.length() > 0) {
                // If user disabled Android recovery subsystem, restore the quarantined file back to Xournal++ config dir
                val emergencyFile = File(xournalConfigDir, "emergencysave.xopp")
                file.copyTo(emergencyFile, overwrite = true)
                file.delete()
            }
            return null
        }
        val file = File(quarantineRecoveryDir, "quarantined_emergencysave.xopp")
        if (file.exists() && file.length() > 0) {
            if (isEmergencySaveBlank(file) || isEmergencySaveDuplicateOfSavedFile(file)) {
                Log.i(TAG, "Quarantined emergency save is blank or duplicate of saved note; deleting.")
                file.delete()
                return null
            }
            return file
        }
        return null
    }

    @Synchronized
    fun clearQuarantinedEmergencySave() {
        try {
            val file = File(quarantineRecoveryDir, "quarantined_emergencysave.xopp")
            if (file.exists()) {
                file.delete()
            }
            val emergencyFile = File(xournalConfigDir, "emergencysave.xopp")
            if (emergencyFile.exists()) {
                emergencyFile.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear quarantined emergency save", e)
        }
    }

    fun hasPendingEmergencySave(): Boolean {
        return checkAndQuarantineEmergencySave() != null
    }

    fun setupStorageSymlinks() {
        try {
            val documentsNotes = sharedDocumentsNotesDir
            if (!documentsNotes.exists()) {
                documentsNotes.mkdirs()
            }

            val homeNotes = File(homeDir, "Notes")
            val isSymlink = try {
                Files.isSymbolicLink(homeNotes.toPath())
            } catch (e: Exception) {
                false
            }

            // When Notes Home itself is the internal app-data folder (`files/home/Notes`),
            // keep it as a real directory instead of creating a self-referential symlink.
            if (StorageLocationPolicy.isSameDirectory(documentsNotes, homeNotes)) {
                if (isSymlink) {
                    homeNotes.delete()
                }
                if (!homeNotes.exists()) {
                    homeNotes.mkdirs()
                }
                return
            }

            if (!homeNotes.exists() && !isSymlink) {
                try {
                    Os.symlink(documentsNotes.absolutePath, homeNotes.absolutePath)
                    Log.i(TAG, "Created Notes symlink: ${homeNotes.absolutePath} -> ${documentsNotes.absolutePath}")
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to create Notes symlink", e)
                }
            } else if (isSymlink) {
                // If symlink points to a different folder than current notes dir, update it
                try {
                    val currentTarget = Files.readSymbolicLink(homeNotes.toPath()).toString()
                    if (currentTarget != documentsNotes.absolutePath) {
                        homeNotes.delete()
                        Os.symlink(documentsNotes.absolutePath, homeNotes.absolutePath)
                        Log.i(TAG, "Updated Notes symlink target to ${documentsNotes.absolutePath}")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to check or update symlink target", e)
                }
            } else if (homeNotes.isDirectory) {
                // Migrate any existing files to shared storage, then replace folder with symlink
                try {
                    homeNotes.listFiles()?.forEach { file ->
                        val target = File(documentsNotes, file.name)
                        if (!target.exists()) {
                            file.copyTo(target, overwrite = true)
                        }
                        file.delete()
                    }
                    if (homeNotes.delete()) {
                        Os.symlink(documentsNotes.absolutePath, homeNotes.absolutePath)
                        Log.i(TAG, "Migrated legacy Notes folder to symlink -> ${documentsNotes.absolutePath}")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to migrate legacy Notes folder to symlink", e)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error setting up storage symlinks", e)
        }
    }

    fun isGtkDarkMode(): Boolean {
        val prefs = AppPreferences.getGeneralPrefs(context)
        val nightModeFlags = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        val systemInDark = nightModeFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES
        return resolveGtkDarkTheme(prefs.getString(PREF_KEY_GTK_THEME, "system"), systemInDark)
    }

    fun writeGtkSettings(overwriteIfExists: Boolean = true) =
        DesktopConfigGenerator.writeGtkSettings(configDir, isGtkDarkMode(), overwriteIfExists) { ensureGtkBookmarks() }

    fun ensureGtkBookmarks() =
        DesktopConfigGenerator.ensureGtkBookmarks(configDir, homeDir, getNotesDirectory(), sharedDownloadsDir)

    fun hasPendingAutoloadOverrideNotification(): Boolean {
        val prefs = AppPreferences.getGeneralPrefs(context)
        return prefs.getBoolean(PREF_KEY_PENDING_AUTOLOAD_NOTIFICATION, false)
    }

    fun clearPendingAutoloadOverrideNotification() {
        val prefs = AppPreferences.getGeneralPrefs(context)
        prefs.edit().remove(PREF_KEY_PENDING_AUTOLOAD_NOTIFICATION).apply()
    }

    fun setPendingAutoloadOverrideNotification(pending: Boolean) {
        val prefs = AppPreferences.getGeneralPrefs(context)
        prefs.edit().putBoolean(PREF_KEY_PENDING_AUTOLOAD_NOTIFICATION, pending).apply()
    }

    /**
     * Checks if Xournal++ 'autoloadMostRecent' (or legacy 'autoloadLastFile') preference in settings.xml is enabled.
     * If enabled (or != "false"), overrides it to "false" and sets the
     * pending notification flag so the user is informed about the conflict with "Continue where you left off".
     *
     * @return true if an active autoload preference was detected and overridden.
     */
    fun checkAndOverrideAutoloadPreference(): Boolean {
        try {
            val settingsFile = File(xournalConfigDir, "settings.xml")
            if (!settingsFile.exists()) {
                return false
            }

            val originalContent = settingsFile.readText()
            val (updatedContent, overridden) = overrideAutoloadInXml(originalContent)

            if (updatedContent != originalContent) {
                settingsFile.writeText(updatedContent)
                Log.i(TAG, "Updated Xournal++ settings.xml with autoload overrides.")
            }

            if (overridden) {
                setPendingAutoloadOverrideNotification(true)
                return true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to check and override autoload preference", e)
        }
        return false
    }

    /**
     * Synchronizes valid `disableAudio`, `audioSampleRate`, `audioGain`, and `defaultSeekTime`
     * values from Xournal++ `settings.xml` into Aournal++ preferences so edits made inside
     * Xournal++ stay in sync with Aournal++'s Input & Stylus audio settings.
     */
    fun syncAudioSettingsFromXml(): AudioBridgePolicy.XournalAudioSettings {
        val appPrefs = AppPreferences(context)
        val fallback = AudioBridgePolicy.XournalAudioSettings(
            audioEnabled = appPrefs.isAudioEnabled(),
            sampleRateHz = appPrefs.getAudioSampleRateHz(),
            gain = appPrefs.getAudioGain(),
            seekTimeSeconds = appPrefs.getAudioSeekTimeSeconds()
        )
        return try {
            val settingsFile = File(xournalConfigDir, "settings.xml")
            if (!settingsFile.exists()) return fallback
            val parsed = AudioBridgePolicy.parseAudioSettingsFromXml(settingsFile.readText())
            parsed.audioEnabled?.let { appPrefs.setAudioEnabled(it) }
            parsed.sampleRateHz?.let { appPrefs.setAudioSampleRateHz(it) }
            parsed.gain?.let { appPrefs.setAudioGain(it) }
            parsed.seekTimeSeconds?.let { appPrefs.setAudioSeekTimeSeconds(it) }
            AudioBridgePolicy.XournalAudioSettings(
                audioEnabled = parsed.audioEnabled ?: fallback.audioEnabled,
                sampleRateHz = parsed.sampleRateHz ?: fallback.sampleRateHz,
                gain = parsed.gain ?: fallback.gain,
                seekTimeSeconds = parsed.seekTimeSeconds ?: fallback.seekTimeSeconds
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sync audio settings from settings.xml", e)
            fallback
        }
    }

    /**
     * Persists validated Aournal++ audio settings into both Android preferences and
     * Xournal++ `settings.xml` so the two never desync.
     */
    fun applyAudioSettingsToXournalXml(
        audioEnabled: Boolean? = null,
        sampleRateHz: Int? = null,
        gain: Double? = null,
        seekTimeSeconds: Int? = null
    ): Boolean {
        val appPrefs = AppPreferences(context)
        val validRate = sampleRateHz?.let { AudioBridgePolicy.validateSampleRate(it) }
        val validGain = gain?.let { AudioBridgePolicy.validateGain(it) }
        val validSeek = seekTimeSeconds?.let { AudioBridgePolicy.validateSeekTimeSeconds(it) }

        if (audioEnabled != null) appPrefs.setAudioEnabled(audioEnabled)
        if (validRate != null) appPrefs.setAudioSampleRateHz(validRate)
        if (validGain != null) appPrefs.setAudioGain(validGain)
        if (validSeek != null) appPrefs.setAudioSeekTimeSeconds(validSeek)

        return try {
            val settingsFile = File(xournalConfigDir, "settings.xml")
            if (!settingsFile.exists()) {
                ensureXournalppSettings()
            }
            if (!settingsFile.exists()) return false
            val original = settingsFile.readText()
            var updated = AudioBridgePolicy.applyAudioSettingsToXml(
                xml = original,
                audioEnabled = audioEnabled,
                sampleRateHz = validRate,
                gain = validGain,
                seekTimeSeconds = validSeek
            )
            updated = AudioBridgePolicy.ensureAudioSettingsInXml(
                xml = updated,
                audioFolderPath = getAudioDirectory().absolutePath,
                defaultAudioEnabled = appPrefs.isAudioEnabled(),
                defaultSampleRate = AudioBridgePolicy.formatSampleRateXml(appPrefs.getAudioSampleRateHz()),
                defaultGain = appPrefs.getAudioGain(),
                defaultSeekTimeSeconds = appPrefs.getAudioSeekTimeSeconds()
            )
            if (updated != original) {
                val tmp = File(settingsFile.parentFile, "${settingsFile.name}.tmp")
                tmp.writeText(updated)
                if (!tmp.renameTo(settingsFile)) {
                    settingsFile.writeText(updated)
                    tmp.delete()
                }
                Log.i(TAG, "Applied audio settings to settings.xml (enabled=$audioEnabled, rate=$validRate, gain=$validGain, seek=$validSeek)")
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to apply audio settings to settings.xml", e)
            false
        }
    }

    fun ensureXournalppSettings() {
        try {
            val settingsFile = File(xournalConfigDir, "settings.xml")
            val defaultNotesPath = sharedDocumentsNotesDir.absolutePath
            val audioFolderDir = getAudioDirectory()
            if (!audioFolderDir.exists()) {
                audioFolderDir.mkdirs()
            }
            val audioFolderPath = audioFolderDir.absolutePath
            val appPrefs = AppPreferences(context)

            if (!settingsFile.exists()) {
                xournalConfigDir.mkdirs()
                val initialXml = AudioBridgePolicy.ensureAudioSettingsInXml(
                    xml = """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <settings>
                          <property name="defaultSaveDir" value="$defaultNotesPath"/>
                          <property name="defaultOpenDir" value="$defaultNotesPath"/>
                          <property name="lastImagePath" value="$defaultNotesPath"/>
                          <property name="autoloadMostRecent" value="false"/>
                        </settings>
                    """.trimIndent(),
                    audioFolderPath = audioFolderPath,
                    defaultAudioEnabled = appPrefs.isAudioEnabled(),
                    defaultSampleRate = AudioBridgePolicy.formatSampleRateXml(appPrefs.getAudioSampleRateHz()),
                    defaultGain = appPrefs.getAudioGain(),
                    defaultSeekTimeSeconds = appPrefs.getAudioSeekTimeSeconds()
                )
                settingsFile.writeText(initialXml)
                Log.i(TAG, "Provisioned initial settings.xml with defaultSaveDir=$defaultNotesPath, audioFolder=$audioFolderPath, disableAudio=${!appPrefs.isAudioEnabled()}, audioSampleRate=${appPrefs.getAudioSampleRateHz()}, and autoloadMostRecent=false")
            } else {
                val originalContent = settingsFile.readText()
                var content = originalContent
                content = if (content.contains("defaultSaveDir")) {
                    content.replace(
                        Regex("<property\\s+name=\"defaultSaveDir\"\\s+value=\"[^\"]*\"/>"),
                        "<property name=\"defaultSaveDir\" value=\"$defaultNotesPath\"/>"
                    )
                } else {
                    content.replace("</settings>", "  <property name=\"defaultSaveDir\" value=\"$defaultNotesPath\"/>\n</settings>")
                }

                content = if (content.contains("defaultOpenDir")) {
                    content.replace(
                        Regex("<property\\s+name=\"defaultOpenDir\"\\s+value=\"[^\"]*\"/>"),
                        "<property name=\"defaultOpenDir\" value=\"$defaultNotesPath\"/>"
                    )
                } else {
                    content.replace("</settings>", "  <property name=\"defaultOpenDir\" value=\"$defaultNotesPath\"/>\n</settings>")
                }

                val savePathRegex = Regex("""<property\b(?=[^>]*\bname\s*=\s*["']lastSavePath["'])(?=[^>]*\bvalue\s*=\s*["']([^"']*)["'])[^>]*/>""")
                val savePathMatch = savePathRegex.find(content)
                if (savePathMatch != null) {
                    val currentSavePath = savePathMatch.groupValues[1].trim()
                    val saveDir = File(currentSavePath)
                    if (!saveDir.exists() || !currentSavePath.startsWith(defaultNotesPath)) {
                        content = content.replace(savePathMatch.value, "<property name=\"lastSavePath\" value=\"$defaultNotesPath\"/>")
                    }
                } else if (content.contains("</settings>")) {
                    content = content.replace("</settings>", "  <property name=\"lastSavePath\" value=\"$defaultNotesPath\"/>\n</settings>")
                }

                val openPathRegex = Regex("""<property\b(?=[^>]*\bname\s*=\s*["']lastOpenPath["'])(?=[^>]*\bvalue\s*=\s*["']([^"']*)["'])[^>]*/>""")
                val openPathMatch = openPathRegex.find(content)
                if (openPathMatch != null) {
                    val currentOpenPath = openPathMatch.groupValues[1].trim()
                    val openDir = File(currentOpenPath)
                    if (!openDir.exists() || !currentOpenPath.startsWith(defaultNotesPath)) {
                        content = content.replace(openPathMatch.value, "<property name=\"lastOpenPath\" value=\"$defaultNotesPath\"/>")
                    }
                } else if (content.contains("</settings>")) {
                    content = content.replace("</settings>", "  <property name=\"lastOpenPath\" value=\"$defaultNotesPath\"/>\n</settings>")
                }

                val imagePathRegex = Regex("""<property\b(?=[^>]*\bname\s*=\s*["']lastImagePath["'])(?=[^>]*\bvalue\s*=\s*["']([^"']*)["'])[^>]*/>""")
                val imagePathMatch = imagePathRegex.find(content)
                if (imagePathMatch != null) {
                    val currentImagePath = imagePathMatch.groupValues[1].trim()
                    val imageDir = File(currentImagePath)
                    if (!imageDir.exists() || currentImagePath.contains("/data/data/") || currentImagePath.contains("/data/user/")) {
                        content = content.replace(imagePathMatch.value, "<property name=\"lastImagePath\" value=\"$defaultNotesPath\"/>")
                    }
                } else if (content.contains("</settings>")) {
                    content = content.replace("</settings>", "  <property name=\"lastImagePath\" value=\"$defaultNotesPath\"/>\n</settings>")
                }

                content = if (content.contains("autosaveTimeout")) {
                    content.replace(
                        Regex("<property\\s+name=\"autosaveTimeout\"\\s+value=\"[^\"]*\"/>"),
                        "<property name=\"autosaveTimeout\" value=\"1\"/>"
                    )
                } else {
                    content.replace("</settings>", "  <property name=\"autosaveTimeout\" value=\"1\"/>\n</settings>")
                }

                content = if (content.contains("autosaveEnabled")) {
                    content.replace(
                        Regex("<property\\s+name=\"autosaveEnabled\"\\s+value=\"[^\"]*\"/>"),
                        "<property name=\"autosaveEnabled\" value=\"true\"/>"
                    )
                } else {
                    content.replace("</settings>", "  <property name=\"autosaveEnabled\" value=\"true\"/>\n</settings>")
                }

                val (autoloadUpdated, overridden) = overrideAutoloadInXml(content)
                content = autoloadUpdated

                // Sync existing valid audio preferences from Xournal++ into Aournal++ before enforcing invariants
                val parsedAudio = AudioBridgePolicy.parseAudioSettingsFromXml(content)
                parsedAudio.audioEnabled?.let { appPrefs.setAudioEnabled(it) }
                parsedAudio.sampleRateHz?.let { appPrefs.setAudioSampleRateHz(it) }
                parsedAudio.gain?.let { appPrefs.setAudioGain(it) }
                parsedAudio.seekTimeSeconds?.let { appPrefs.setAudioSeekTimeSeconds(it) }

                content = AudioBridgePolicy.ensureAudioSettingsInXml(
                    xml = content,
                    audioFolderPath = audioFolderPath,
                    defaultAudioEnabled = appPrefs.isAudioEnabled(),
                    defaultSampleRate = AudioBridgePolicy.formatSampleRateXml(appPrefs.getAudioSampleRateHz()),
                    defaultGain = appPrefs.getAudioGain(),
                    defaultSeekTimeSeconds = appPrefs.getAudioSeekTimeSeconds()
                )

                // Sync preferredLocale bidirectionally between Xournal++ and Android preferences
                val syncedLocale = LinuxLocaleManager.syncPreferredLocaleFromXml(context, content)
                val prefLocaleValue = if (syncedLocale != null) {
                    syncedLocale.second
                } else {
                    val savedLocale = LinuxLocaleManager.getSavedLocale(context)
                    if (savedLocale == LinuxLocaleManager.SYSTEM_DEFAULT_TAG) "default" else savedLocale.removeSuffix(".UTF-8")
                }

                if (!content.contains("preferredLocale") && content.contains("</settings>")) {
                    content = content.replace("</settings>", "  <property name=\"preferredLocale\" value=\"$prefLocaleValue\"/>\n</settings>")
                }

                if (overridden) {
                    setPendingAutoloadOverrideNotification(true)
                }

                if (content != originalContent) {
                    settingsFile.writeText(content)
                    Log.i(TAG, "Updated existing settings.xml with defaultSaveDir=$defaultNotesPath, autosaveTimeout=1, autoloadMostRecent=false, preferredLocale=$prefLocaleValue")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to configure Xournal++ settings.xml", e)
        }
    }

    fun ensureMenuBarShortcuts() {
        try {
            val menuFile = File(shareDir, "xournalpp/ui/mainmenubar.xml")
            if (menuFile.exists() && menuFile.canWrite()) {
                var content = menuFile.readText()
                if (!content.contains("<attribute name=\"accel\">&lt;Ctrl&gt;comma</attribute>")) {
                    val regex = Regex("<attribute\\s+name=\"label\"\\s+translatable=\"yes\">Preferences</attribute>\\s*<attribute\\s+name=\"action\">app\\.preferences</attribute>")
                    if (regex.containsMatchIn(content)) {
                        content = content.replace(
                            regex,
                            "<attribute name=\"label\" translatable=\"yes\">_Preferences</attribute>\n     <attribute name=\"action\">app.preferences</attribute>\n     <attribute name=\"accel\">&lt;Ctrl&gt;comma</attribute>"
                        )
                        menuFile.writeText(content)
                        Log.i(TAG, "Patched mainmenubar.xml with <Ctrl>comma shortcut and _Preferences mnemonic")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to patch mainmenubar.xml with preferences shortcut", e)
        }
    }

    fun getEnvMap(): Map<String, String> {
        val prefs = AppPreferences.getGeneralPrefs(context)
        val selectedScale = prefs.getString("pref_ui_scale", "1.0") ?: "1.0"
        val scaleFloat = (selectedScale.toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 4.0f)
        val gdkScaleInt = if (scaleFloat >= 2.0f) scaleFloat.toInt().coerceAtLeast(1) else 1
        val gdkDpiScale = String.format(java.util.Locale.US, "%.2f", scaleFloat / gdkScaleInt)
        val gdkScale = gdkScaleInt.toString()

        val isDark = isGtkDarkMode()
        val gtkThemeEnv = if (isDark) "Adwaita:dark" else "Adwaita"

        val systemLibDir = when {
            android.os.Process.is64Bit() && File("/system/lib64").exists() -> "/system/lib64"
            else -> "/system/lib"
        }

        val shimModule = File(nativeLibDir, "libxopp_shim.so").takeIf { it.exists() } ?: File(libDir, "libxopp-shim.so")
        val imeModule = File(nativeLibDir, "libgtk-android-ime.so").takeIf { it.exists() } ?: File(libDir, "libgtk-android-ime.so")

        val envMap = mutableMapOf(
            "PREFIX" to usrDir.absolutePath,
            "HOME" to homeDir.absolutePath,
            "PATH" to "${nativeLibDir.absolutePath}:${binDir.absolutePath}:/system/bin:/system/xbin",
            "LD_LIBRARY_PATH" to "${libDir.absolutePath}:${nativeLibDir.absolutePath}:$systemLibDir",
            "XOPP_FAKE_EXE" to "${binDir.absolutePath}/xournalpp",
            "XDG_CONFIG_HOME" to configDir.absolutePath,
            "XDG_DATA_DIRS" to "${shareDir.absolutePath}:/usr/share:${homeDir.absolutePath}/share",
            "TEXTDOMAINDIR" to "${shareDir.absolutePath}/locale",
            "GSETTINGS_SCHEMA_DIR" to "${shareDir.absolutePath}/glib-2.0/schemas",
            "GDK_PIXBUF_MODULE_FILE" to "${libDir.absolutePath}/gdk-pixbuf-2.0/2.10.0/loaders.cache",
            "GDK_PIXBUF_MODULEDIR" to "${libDir.absolutePath}/gdk-pixbuf-2.0/2.10.0/loaders",
            "FONTCONFIG_PATH" to "${usrDir.absolutePath}/etc/fonts",
            "FONTCONFIG_FILE" to "${usrDir.absolutePath}/etc/fonts/fonts.conf",
            "FONTCONFIG_CACHE" to "${cacheDir.absolutePath}/fontconfig",
            "XDG_CACHE_HOME" to cacheDir.absolutePath,
            "XDG_DATA_HOME" to dataHomeDir.absolutePath,
            "TMPDIR" to tmpDir.absolutePath,
            "XDG_RUNTIME_DIR" to tmpDir.absolutePath,
            "MESA_SHADER_CACHE_DIR" to tmpDir.absolutePath,
            "GDK_SCALE" to gdkScale,
            "GDK_DPI_SCALE" to gdkDpiScale,
            "DISPLAY" to ":0",
            "GTK_THEME" to gtkThemeEnv,
            // CRITICAL: Disable desktop portal lookup to prevent D-Bus freeze
            "GTK_USE_PORTAL" to "0",
            "GIO_USE_VFS" to "local",
            "GTK_PATH" to "${nativeLibDir.absolutePath}:${libDir.absolutePath}/gtk-3.0",
            "ANDROID_APP_LIB_DIR" to nativeLibDir.absolutePath
        )

        val (effectiveLang, effectiveLanguage, effectiveLcAll) = LinuxLocaleManager.getEffectiveLocaleEnv(context)
        envMap["LANG"] = effectiveLang
        envMap["LANGUAGE"] = effectiveLanguage
        envMap["LC_ALL"] = effectiveLcAll
        envMap["LC_MESSAGES"] = effectiveLang

        val manufacturer = android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = android.os.Build.MODEL
        val devicePrefs = context.getSharedPreferences("aournal_device_identity", android.content.Context.MODE_PRIVATE)
        val customName = devicePrefs.getString("custom_device_name", null)?.takeIf { it.isNotBlank() }
        val devName = customName ?: if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"
        envMap["AOURNALPP_DEVICE_NAME"] = devName

        if (shimModule.exists()) {
            envMap["LD_PRELOAD"] = shimModule.absolutePath
        }
        if (imeModule.exists()) {
            envMap["GTK_MODULES"] = imeModule.absolutePath
            envMap["GTK3_MODULES"] = imeModule.absolutePath
        }

        try {
            val audioSocketFile = AudioBridgeServer.resolveSocketFile(context)
            val appPrefs = AppPreferences(context)
            val resolvedInput = AudioDeviceCapabilityHelper.resolveInputDevice(context)
            val bitrateKbps = appPrefs.getAudioBitrateKbps()
            AudioBridgeServer.writeAudioQuality(context, bitrateKbps)
            envMap["AOURNAL_AUDIO_SOCKET"] = audioSocketFile.absolutePath
            envMap["AOURNAL_AUDIO_INPUT_CHANNELS"] = resolvedInput.effectiveChannels.toString()
            envMap["AOURNALPP_AUDIO_QUALITY"] = AudioBridgePolicy.formatVorbisQualityEnv(bitrateKbps)
            envMap["AOURNALPP_AUDIO_QUALITY_FILE"] =
                AudioBridgeServer.resolveAudioQualityFile(context).absolutePath
            envMap["AOURNALPP_ACTIVE_NOTE_FILE"] =
                AudioBridgeServer.resolveActiveNoteTagFile(context).absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "Failed to configure audio bridge environment variables", e)
        }

        return envMap
    }
}
