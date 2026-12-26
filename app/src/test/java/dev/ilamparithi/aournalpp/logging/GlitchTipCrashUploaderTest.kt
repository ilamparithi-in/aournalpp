package dev.ilamparithi.aournalpp.logging

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlitchTipCrashUploaderTest {

    private val dsn = SentryDsn.parse("https://pub123@glitchtip.example.com/9")!!
    private val report = CrashReport(
        id = "crash_upload_test",
        timestamp = 1766750400000L,
        type = CrashType.JVM_EXCEPTION,
        processName = "dev.ilamparithi.aournalpp",
        errorClass = "RuntimeException",
        errorMessage = "boom",
        stackTrace = "at A.b(A.kt:1)",
        deviceMetadata = DeviceMetadata("M", "Model", "dev", "14", 34, listOf("arm64-v8a"), "1.0", 1L)
    )

    private fun clientReturning(statusCode: Int, captureUrl: (String, String?) -> Unit = { _, _ -> }): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                captureUrl(req.url.toString(), req.header("X-Sentry-Auth"))
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(statusCode)
                    .message("Test")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
    }

    @Test
    fun mapsHttpStatusesToUploadResults() {
        var seenUrl = ""
        var seenAuth: String? = null
        val okUploader = GlitchTipCrashUploader(clientReturning(200) { u, a ->
            seenUrl = u
            seenAuth = a
        })
        assertEquals(CrashUploadResult.Success, okUploader.upload(report, dsn))
        assertEquals("https://glitchtip.example.com/api/9/envelope/", seenUrl)
        assertTrue(seenAuth!!.contains("sentry_key=pub123"))

        assertTrue(GlitchTipCrashUploader(clientReturning(429)).upload(report, dsn) is CrashUploadResult.RetryableFailure)
        assertTrue(GlitchTipCrashUploader(clientReturning(502)).upload(report, dsn) is CrashUploadResult.RetryableFailure)
        assertTrue(GlitchTipCrashUploader(clientReturning(400)).upload(report, dsn) is CrashUploadResult.PermanentFailure)
    }

    @Test
    fun blocksCleartextHttpToPublicHost() {
        val publicHttpDsn = SentryDsn.parse("http://pub123@glitchtip.example.com/9")!!
        val uploader = GlitchTipCrashUploader()
        val result = uploader.upload(report, publicHttpDsn)
        assertTrue(result is CrashUploadResult.RetryableFailure)
        assertTrue((result as CrashUploadResult.RetryableFailure).reason.contains("Cleartext HTTP is blocked"))
    }
}
