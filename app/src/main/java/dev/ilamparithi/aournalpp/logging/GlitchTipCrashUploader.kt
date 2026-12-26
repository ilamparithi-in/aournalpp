package dev.ilamparithi.aournalpp.logging

import dev.ilamparithi.aournalpp.backup.provider.StorageProviderFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class CrashUploadResult {
    data object Success : CrashUploadResult()
    data class RetryableFailure(val reason: String) : CrashUploadResult()
    data class PermanentFailure(val reason: String) : CrashUploadResult()
}

/**
 * Lightweight OkHttp uploader targeting GlitchTip or self-hosted Sentry via the
 * standard Sentry HTTP Envelope API.
 *
 * Enforces [StorageProviderFactory.LanOnlyCleartextInterceptor] so cleartext HTTP is
 * blocked for non-private hosts while HTTPS everywhere and HTTP on RFC 1918 LANs work.
 */
class GlitchTipCrashUploader(
    private val httpClient: OkHttpClient = defaultHttpClient
) {

    fun upload(
        report: CrashReport,
        dsn: SentryDsn,
        environment: String = "production"
    ): CrashUploadResult {
        val envelopeBytes = SentryEnvelopeBuilder.buildEnvelope(
            report = report,
            dsn = dsn,
            environment = environment
        )
        val request = Request.Builder()
            .url(dsn.envelopeUrl)
            .addHeader("X-Sentry-Auth", dsn.authHeader)
            .addHeader("User-Agent", SentryDsn.SENTRY_CLIENT_NAME)
            .post(envelopeBytes.toRequestBody(ENVELOPE_MEDIA_TYPE))
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> CrashUploadResult.Success
                    response.code == 429 || response.code >= 500 -> {
                        CrashUploadResult.RetryableFailure("HTTP ${response.code}")
                    }
                    else -> {
                        CrashUploadResult.PermanentFailure("HTTP ${response.code}")
                    }
                }
            }
        } catch (e: IOException) {
            CrashUploadResult.RetryableFailure(e.message ?: "Network I/O error")
        } catch (e: Exception) {
            CrashUploadResult.PermanentFailure(e.message ?: "Unexpected upload error")
        }
    }

    companion object {
        private val ENVELOPE_MEDIA_TYPE = "application/x-sentry-envelope".toMediaType()

        val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .addInterceptor(StorageProviderFactory.LanOnlyCleartextInterceptor)
                .addNetworkInterceptor(StorageProviderFactory.LanOnlyCleartextInterceptor)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
