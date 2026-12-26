package dev.ilamparithi.aournalpp.logging

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class GitHubIssueHelperTest {

    private val meta = DeviceMetadata(
        manufacturer = "Samsung",
        model = "Galaxy Tab S9",
        device = "gts9",
        androidVersion = "14",
        sdkInt = 34,
        supportedAbis = listOf("arm64-v8a"),
        appVersionName = "1.0.0",
        appVersionCode = 50L,
        availableRamMb = 2500L,
        totalRamMb = 8000L
    )

    @Test
    fun buildsPreFilledRedactedBugUrlWithinSafeLength() {
        val report = CrashReport(
            id = "crash_1",
            timestamp = 1700000000000L,
            type = CrashType.NATIVE_PROCESS,
            processName = "dev.ilamparithi.aournalpp:canvas",
            errorClass = "NativeProcessCrash (xournalpp)",
            errorMessage = "failed with password=mySecretValue",
            stackTrace = "line\n".repeat(1000),
            deviceMetadata = meta,
            exitCode = 139
        )

        val url = GitHubIssueHelper.buildIssueUrl(metadata = meta, crashReport = report)
        assertTrue(url.startsWith(GitHubIssueHelper.REPO_ISSUES_NEW_URL))
        assertTrue(url.contains("labels=bug"))
        assertFalse(url.contains("mySecretValue"))

        val decoded = URLDecoder.decode(url, "UTF-8")
        assertTrue(decoded.contains("Galaxy Tab S9"))
        assertTrue(decoded.contains("arm64-v8a"))
        assertTrue(decoded.contains("Exit Code:** `139`"))
        assertTrue(decoded.contains("[REDACTED]"))
        assertTrue(decoded.contains("truncated"))
    }
}
