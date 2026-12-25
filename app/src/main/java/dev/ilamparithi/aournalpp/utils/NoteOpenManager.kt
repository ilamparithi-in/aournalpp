package dev.ilamparithi.aournalpp.utils

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.View
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import dev.ilamparithi.aournalpp.CanvasActivity
import dev.ilamparithi.aournalpp.MainActivity
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.model.AutosaveInfo
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.runtime.ActiveNotesTracker
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

/**
 * Supported actions for opening a note or file in Aournal.
 */
enum class NoteOpenAction(val value: String, val displayName: String) {
    ASK("ask", "Ask every time"),
    EDIT("edit", "Edit in Xournal++"),
    VIEW("view", "View as PDF");

    companion object {
        fun fromValue(value: String?): NoteOpenAction {
            return entries.firstOrNull { it.value == value } ?: ASK
        }
    }
}

/**
 * Outcomes of evaluating the ADR 0006 4-tier on-open precedence hierarchy.
 */
enum class NoteOpenPrecedenceResult {
    EMERGENCY_SAVE_DEFERRED,
    ACTIVE_SESSION_MATCH,
    AUTOSAVE_FOUND,
    ACTION_EDIT,
    ACTION_VIEW,
    ACTION_ASK
}

/**
 * Centralized manager for handling file/note opening workflows,
 * default open actions, and PDF/Canvas dispatching.
 */
object NoteOpenManager {
    private const val TAG = "NoteOpenManager"

    const val PREF_KEY_DEFAULT_OPEN_ACTION_XOPP = "pref_default_open_action_xopp"
    const val PREF_KEY_DEFAULT_OPEN_ACTION_PDF = "pref_default_open_action_pdf"
    const val PREF_KEY_DEFAULT_OPEN_ACTION = "pref_default_open_action"

    fun isPdf(file: File): Boolean = file.extension.equals("pdf", ignoreCase = true)
    fun isPdf(fileName: String): Boolean = fileName.endsWith(".pdf", ignoreCase = true)

    /**
     * Pure evaluator for ADR 0006 4-tier on-open dialog precedence hierarchy:
     * Tier 1: Emergency Save Quarantine -> Defer
     * Tier 2: Active Session Window Match -> Prompt
     * Tier 3: Paired Autosave Detected -> Resolution Prompt
     * Tier 4: User Default Action (Edit / View / Ask)
     */
    fun resolveNoteOpenPrecedence(
        hasEmergencySave: Boolean,
        hasActiveMatch: Boolean,
        hasAutosave: Boolean,
        defaultAction: NoteOpenAction
    ): NoteOpenPrecedenceResult {
        return when {
            hasEmergencySave -> NoteOpenPrecedenceResult.EMERGENCY_SAVE_DEFERRED
            hasActiveMatch -> NoteOpenPrecedenceResult.ACTIVE_SESSION_MATCH
            hasAutosave -> NoteOpenPrecedenceResult.AUTOSAVE_FOUND
            defaultAction == NoteOpenAction.EDIT -> NoteOpenPrecedenceResult.ACTION_EDIT
            defaultAction == NoteOpenAction.VIEW -> NoteOpenPrecedenceResult.ACTION_VIEW
            else -> NoteOpenPrecedenceResult.ACTION_ASK
        }
    }

    fun getDefaultAction(context: Context, isPdf: Boolean): NoteOpenAction {
        val prefs = dev.ilamparithi.aournalpp.data.AppPreferences.getGeneral(context)
        return if (isPdf) {
            val raw = prefs.getString(PREF_KEY_DEFAULT_OPEN_ACTION_PDF, null)
            if (raw != null) {
                NoteOpenAction.fromValue(raw)
            } else {
                NoteOpenAction.ASK
            }
        } else {
            val raw = prefs.getString(PREF_KEY_DEFAULT_OPEN_ACTION_XOPP, null)
                ?: prefs.getString(PREF_KEY_DEFAULT_OPEN_ACTION, NoteOpenAction.ASK.value)
            NoteOpenAction.fromValue(raw)
        }
    }

    fun getDefaultAction(context: Context, file: File): NoteOpenAction {
        return getDefaultAction(context, isPdf(file))
    }

    fun getDefaultAction(context: Context): NoteOpenAction {
        return getDefaultAction(context, isPdf = false)
    }

    fun setDefaultAction(context: Context, isPdf: Boolean, action: NoteOpenAction) {
        val prefs = dev.ilamparithi.aournalpp.data.AppPreferences.getGeneral(context)
        val key = if (isPdf) PREF_KEY_DEFAULT_OPEN_ACTION_PDF else PREF_KEY_DEFAULT_OPEN_ACTION_XOPP
        prefs.edit().putString(key, action.value).apply()
    }

    fun setDefaultAction(context: Context, file: File, action: NoteOpenAction) {
        setDefaultAction(context, isPdf(file), action)
    }

    fun setDefaultAction(context: Context, action: NoteOpenAction) {
        setDefaultAction(context, isPdf = false, action)
    }

    fun findMainActivity(context: Context): MainActivity? {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is MainActivity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    /**
     * Checks if the note is already open in an active canvas session window or has an autosave.
     * If an active session is found, invokes [onActiveSessionFound].
     * If an autosave is found and [onAutosaveFound] is supplied, invokes [onAutosaveFound].
     * Otherwise, directly opens the note in the canvas editor.
     */
    fun openInCanvasWithActiveCheck(
        context: Context,
        file: File,
        repository: DocumentRepository? = null,
        localView: View? = null,
        onActiveSessionFound: (targetFile: File, match: ActiveNotesTracker.ActiveNoteMatch) -> Unit,
        onAutosaveFound: ((NoteDocument, AutosaveInfo) -> Unit)? = null
    ) {
        val activeMatch = ActiveNotesTracker.findActiveNote(context, file)
        if (activeMatch != null) {
            onActiveSessionFound(file, activeMatch)
            return
        }

        if (onAutosaveFound != null) {
            val repo = repository ?: DocumentRepository.getInstance(context)
            val parentDir = file.parentFile ?: repo.getRootNotesDirectory()
            val autosaveFile = repo.findMatchingAutosave(parentDir, file)
            if (autosaveFile != null && autosaveFile.exists() && autosaveFile.length() > 0L) {
                val autoInfo = AutosaveInfo(
                    autosaveFile = autosaveFile,
                    mainFile = file,
                    mainLastModifiedMs = file.lastModified(),
                    autosaveLastModifiedMs = autosaveFile.lastModified(),
                    mainSizeBytes = file.length(),
                    autosaveSizeBytes = autosaveFile.length()
                )
                    val noteDoc = NoteDocument(
                        file = file,
                        title = file.nameWithoutExtension,
                        path = file.absolutePath,
                        lastModifiedMs = file.lastModified(),
                        sizeBytes = file.length(),
                        autosaveInfo = autoInfo
                    )
                onAutosaveFound(noteDoc, autoInfo)
                return
            }
        }

        openInCanvas(
            context = context,
            file = file,
            repository = repository,
            localView = localView
        )
    }

    /**
     * Directly launches the native Xournal++ canvas editor for the given note file.
     * Ensures the canvas executes self-contained within the caller's task window.
     */
    fun openInCanvas(
        context: Context,
        file: File,
        repository: DocumentRepository? = null,
        localView: View? = null
    ) {
        val mainActivity = findMainActivity(context)
        if (mainActivity != null) {
            mainActivity.checkEmergencySave()
            if (mainActivity.hasPendingEmergencySave()) {
                mainActivity.deferNoteOpenForEmergencySave(file)
                return
            }
        }
        val targetFile = if (file.absolutePath.contains("/cache/staged_imports/")) {
            val env = repository?.getLinuxEnvironment() ?: LinuxEnvironment(context)
            try {
                val importedDir = env.getImportedDirectory()
                if (!importedDir.exists()) importedDir.mkdirs()
                val dest = File(importedDir, file.name)
                val originalMtime = file.lastModified()
                file.copyTo(dest, overwrite = true)
                if (originalMtime > 0L) {
                    dest.setLastModified(originalMtime)
                }
                dest
            } catch (e: Exception) {
                file
            }
        } else {
            file
        }

        try {
            repository?.recordNoteOpened(targetFile.absolutePath) ?: run {
                DocumentRepository.getInstance(context).recordNoteOpened(targetFile.absolutePath)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to record note opened for ${targetFile.absolutePath}", e)
        }

        val intent = Intent(context, CanvasActivity::class.java).apply {
            putExtra(CanvasActivity.EXTRA_NOTE_PATH, targetFile.absolutePath)
            val thumbFile = ThumbnailManager.getCachedThumbnailFile(targetFile, targetFile.lastModified())
            if (thumbFile != null && thumbFile.exists()) {
                putExtra(CanvasActivity.EXTRA_ENTRY_SNAPSHOT_PATH, thumbFile.absolutePath)
            }
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val options = ActivityOptionsCompat.makeCustomAnimation(context, 0, 0).toBundle()
        context.startActivity(intent, options)
        val activity = context as? android.app.Activity
        if (activity != null) {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                activity.overrideActivityTransition(android.app.Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(0, 0)
            }
        }
    }

    /**
     * Converts the file to PDF (if .xopp/.xoj) and launches the system/external PDF viewer.
     */
    fun openAsPdf(
        context: Context,
        file: File,
        pdfExportManager: PdfExportManager,
        scope: CoroutineScope,
        repository: DocumentRepository? = null,
        onConvertingState: ((Boolean) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        try {
            if (!file.absolutePath.contains("staged_imports") && !file.absolutePath.contains("/cache/")) {
                repository?.recordNoteOpened(file.absolutePath) ?: run {
                    DocumentRepository.getInstance(context).recordNoteOpened(file.absolutePath)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to record note opened for ${file.absolutePath}", e)
        }

        scope.launch {
            try {
                val isPdf = file.extension.equals("pdf", ignoreCase = true)
                val pdfFile = if (isPdf) {
                    file
                } else {
                    onConvertingState?.invoke(true)
                    val result = pdfExportManager.renderPdfForSharing(context, file)
                    onConvertingState?.invoke(false)
                    result.getOrThrow()
                }

                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    pdfFile
                )

                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/pdf")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                val chooser = Intent.createChooser(viewIntent, "View Note as PDF").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        putExtra(
                            Intent.EXTRA_EXCLUDE_COMPONENTS,
                            arrayOf(ComponentName(context, MainActivity::class.java))
                        )
                    }
                }
                context.startActivity(chooser)
            } catch (e: ActivityNotFoundException) {
                onConvertingState?.invoke(false)
                dev.ilamparithi.aournalpp.ui.common.AppToastController.show("No PDF viewer app found on device", dev.ilamparithi.aournalpp.ui.common.ToastDuration.LONG)
                onError?.invoke("No PDF viewer app found on device")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                onConvertingState?.invoke(false)
                val errorMsg = e.message ?: "Failed to convert or open PDF"
                dev.ilamparithi.aournalpp.ui.common.AppToastController.show("PDF Error: $errorMsg")
                onError?.invoke(errorMsg)
            }
        }
    }

    /**
     * Brings an existing canvas session window to focus.
     */
    fun viewExistingWindow(context: Context, windowId: String?) {
        val env = LinuxEnvironment(context)
        val intent = Intent(context, CanvasActivity::class.java).apply {
            if (!windowId.isNullOrBlank()) {
                putExtra(CanvasActivity.EXTRA_TARGET_WINDOW_ID, windowId)
                val previewFile = WindowPreviewManager.getPreviewFile(env.tmpDir, windowId)
                if (previewFile.exists()) {
                    putExtra(CanvasActivity.EXTRA_ENTRY_SNAPSHOT_PATH, previewFile.absolutePath)
                } else {
                    val compositeFile = WindowPreviewManager.getStageCompositeFile(env.tmpDir)
                    if (compositeFile.exists()) {
                        putExtra(CanvasActivity.EXTRA_ENTRY_SNAPSHOT_PATH, compositeFile.absolutePath)
                    }
                }
            } else {
                val compositeFile = WindowPreviewManager.getStageCompositeFile(env.tmpDir)
                if (compositeFile.exists()) {
                    putExtra(CanvasActivity.EXTRA_ENTRY_SNAPSHOT_PATH, compositeFile.absolutePath)
                }
            }
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val options = ActivityOptionsCompat.makeCustomAnimation(context, 0, 0).toBundle()
        context.startActivity(intent, options)
        val activity = context as? android.app.Activity
        if (activity != null) {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                activity.overrideActivityTransition(android.app.Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(0, 0)
            }
        }
    }

    /**
     * Core dispatcher for any file open event. Evaluates the ADR 0006 4-tier precedence:
     * - Tier 1: Emergency recovery check.
     * - Tier 2: Active note conflict in running session.
     * - Tier 3: Paired hidden autosave resolution.
     * - Tier 4: User default action preference (Edit / View / Ask).
     */
    fun handleFileOpen(
        context: Context,
        file: File,
        pdfExportManager: PdfExportManager,
        scope: CoroutineScope,
        repository: DocumentRepository? = null,
        localView: View? = null,
        onShowPrompt: (File) -> Unit,
        onShowActiveNotePrompt: ((File, ActiveNotesTracker.ActiveNoteMatch) -> Unit)? = null,
        onShowAutosavePrompt: ((NoteDocument, AutosaveInfo) -> Unit)? = null,
        onConvertingState: ((Boolean) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        val mainActivity = findMainActivity(context)
        mainActivity?.checkEmergencySave()
        val hasEmergency = mainActivity?.hasPendingEmergencySave() == true
        val activeMatch = if (onShowActiveNotePrompt != null) ActiveNotesTracker.findActiveNote(context, file) else null
        val repo = repository ?: DocumentRepository.getInstance(context)
        val parentDir = file.parentFile ?: repo.getRootNotesDirectory()
        val autosaveFile = if (onShowAutosavePrompt != null) repo.findMatchingAutosave(parentDir, file) else null
        val defaultAction = getDefaultAction(context, file)

        val decision = resolveNoteOpenPrecedence(
            hasEmergencySave = hasEmergency,
            hasActiveMatch = activeMatch != null,
            hasAutosave = autosaveFile != null && autosaveFile.exists() && autosaveFile.length() > 0L,
            defaultAction = defaultAction
        )

        when (decision) {
            NoteOpenPrecedenceResult.EMERGENCY_SAVE_DEFERRED -> {
                mainActivity?.deferNoteOpenForEmergencySave(file)
            }
            NoteOpenPrecedenceResult.ACTIVE_SESSION_MATCH -> {
                if (activeMatch != null) {
                    onShowActiveNotePrompt?.invoke(file, activeMatch)
                }
            }
            NoteOpenPrecedenceResult.AUTOSAVE_FOUND -> {
                if (autosaveFile != null) {
                    val autoInfo = AutosaveInfo(
                        autosaveFile = autosaveFile,
                        mainFile = file,
                        mainLastModifiedMs = file.lastModified(),
                        autosaveLastModifiedMs = autosaveFile.lastModified(),
                        mainSizeBytes = file.length(),
                        autosaveSizeBytes = autosaveFile.length()
                    )
                    val noteDoc = NoteDocument(
                        file = file,
                        title = file.nameWithoutExtension,
                        path = file.absolutePath,
                        lastModifiedMs = file.lastModified(),
                        sizeBytes = file.length(),
                        autosaveInfo = autoInfo
                    )
                    onShowAutosavePrompt?.invoke(noteDoc, autoInfo)
                }
            }
            NoteOpenPrecedenceResult.ACTION_EDIT -> {
                openInCanvas(context, file, repository, localView)
            }
            NoteOpenPrecedenceResult.ACTION_VIEW -> {
                openAsPdf(context, file, pdfExportManager, scope, repository, onConvertingState, onError)
            }
            NoteOpenPrecedenceResult.ACTION_ASK -> {
                onShowPrompt(file)
            }
        }
    }
}
