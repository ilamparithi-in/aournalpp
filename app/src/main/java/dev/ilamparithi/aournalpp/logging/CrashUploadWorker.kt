package dev.ilamparithi.aournalpp.logging

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ilamparithi.aournalpp.BuildConfig
import dev.ilamparithi.aournalpp.data.AppPreferences
import java.util.concurrent.TimeUnit

/**
 * WorkManager background worker that uploads pending crash reports to a configured
 * GlitchTip / Sentry endpoint strictly when the user has opted in.
 *
 * Performs zero network calls when opt-in is disabled or no valid DSN is configured.
 */
class CrashUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!CrashReportingConfig.isEnabled(applicationContext)) {
            Log.d(TAG, "Crash reporting is disabled; skipping upload.")
            return Result.success()
        }

        val dsn = CrashReportingConfig.resolveActiveDsn(applicationContext)
        if (dsn == null) {
            Log.d(TAG, "No valid GlitchTip/Sentry DSN configured; skipping upload.")
            return Result.success()
        }

        val storage = CrashLogStorage(applicationContext)
        val queue = CrashReportUploadQueue(applicationContext)
        val uploader = GlitchTipCrashUploader()
        val environment = BuildConfig.DIAGNOSTICS_DEFAULT_ENVIRONMENT

        val allReports = storage.getAllCrashReports()
        queue.pruneMissing(allReports.map { it.id }.toSet())
        val pending = queue.getPendingReports(allReports)
        if (pending.isEmpty()) {
            return Result.success()
        }

        var needsRetry = false
        for (report in pending) {
            if (!CrashReportingConfig.isEnabled(applicationContext)) {
                return Result.success()
            }
            when (val res = uploader.upload(report, dsn, environment)) {
                is CrashUploadResult.Success -> {
                    queue.markUploaded(report.id)
                    Log.i(TAG, "Uploaded crash report ${report.id} to ${dsn.host}")
                }
                is CrashUploadResult.RetryableFailure -> {
                    queue.markFailed(report.id, res.reason, permanent = false)
                    Log.w(TAG, "Retryable upload failure for ${report.id}: ${res.reason}")
                    needsRetry = true
                }
                is CrashUploadResult.PermanentFailure -> {
                    queue.markFailed(report.id, res.reason, permanent = true)
                    Log.w(TAG, "Permanent upload failure for ${report.id}: ${res.reason}")
                }
            }
        }

        return if (needsRetry && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "CrashUploadWorker"
        const val UNIQUE_WORK_NAME = "aournalpp_crash_upload"

        fun scheduleImmediate(context: Context) {
            try {
                if (!CrashReportingConfig.isEnabled(context)) return
                if (CrashReportingConfig.resolveActiveDsn(context) == null) return

                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val request = OneTimeWorkRequestBuilder<CrashUploadWorker>()
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()

                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    UNIQUE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            } catch (e: Exception) {
                Log.w(TAG, "Unable to enqueue CrashUploadWorker", e)
            }
        }
    }
}

enum class DsnSource {
    NONE,
    DEFAULT,
    CUSTOM
}

/**
 * Central resolver for opt-in crash reporting consent and active GlitchTip/Sentry DSN.
 */
object CrashReportingConfig {

    fun isEnabled(context: Context): Boolean =
        AppPreferences.isCrashReportingEnabled(context)

    fun getCustomDsn(context: Context): String =
        AppPreferences.getCustomGlitchTipDsn(context)

    fun resolveDsnSource(
        customDsnRaw: String,
        defaultDsnRaw: String = BuildConfig.DIAGNOSTICS_SENTRY_DSN
    ): DsnSource {
        if (SentryDsn.parse(customDsnRaw) != null) return DsnSource.CUSTOM
        if (SentryDsn.parse(defaultDsnRaw) != null) return DsnSource.DEFAULT
        return DsnSource.NONE
    }

    fun resolveActiveDsn(
        customDsnRaw: String,
        defaultDsnRaw: String = BuildConfig.DIAGNOSTICS_SENTRY_DSN
    ): SentryDsn? {
        return SentryDsn.parse(customDsnRaw) ?: SentryDsn.parse(defaultDsnRaw)
    }

    fun resolveActiveDsn(context: Context): SentryDsn? =
        resolveActiveDsn(getCustomDsn(context), BuildConfig.DIAGNOSTICS_SENTRY_DSN)

    fun resolveDsnSource(context: Context): DsnSource =
        resolveDsnSource(getCustomDsn(context), BuildConfig.DIAGNOSTICS_SENTRY_DSN)
}
