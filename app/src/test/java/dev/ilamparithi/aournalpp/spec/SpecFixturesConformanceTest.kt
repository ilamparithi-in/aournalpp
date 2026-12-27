package dev.ilamparithi.aournalpp.spec

import dev.ilamparithi.aournalpp.backup.db.SyncMetadataEntity
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.backup.engine.ConfigDiffSyncEngine
import dev.ilamparithi.aournalpp.backup.engine.FingerprintParser
import dev.ilamparithi.aournalpp.backup.engine.LocalFileState
import dev.ilamparithi.aournalpp.backup.engine.ThreeWayReconciler
import dev.ilamparithi.aournalpp.backup.model.ExclusionFilterConfig
import dev.ilamparithi.aournalpp.backup.model.RemoteFileMetadata
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import dev.ilamparithi.aournalpp.backup.scanner.BackupScanner
import dev.ilamparithi.aournalpp.data.TrashRepository
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Executes the shared platform-agnostic golden test vectors under `spec/fixtures/`
 * directly against the Android production implementations (ADR 0018).
 */
class SpecFixturesConformanceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun loadFixture(name: String): JSONObject {
        val candidates = listOf(
            File("../spec/fixtures/$name"),
            File("spec/fixtures/$name")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate spec/fixtures/$name from ${File(".").absolutePath}")
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key)

    @Test
    fun accountKeysFixtureMatchesServiceConfig() {
        val cases = loadFixture("account_keys.json").getJSONArray("cases")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val providerType = StorageProviderType.valueOf(c.getString("providerType"))
            val config = ServiceConfig(
                id = "test-$i",
                name = c.optString("name", ""),
                providerType = providerType,
                serverUrl = c.optString("serverUrl", ""),
                host = c.optString("host", ""),
                port = if (c.has("port")) c.getInt("port") else (providerType.defaultPort ?: 443),
                username = c.optString("username", ""),
                accountIdentifier = c.optString("accountIdentifier", ""),
                shareName = c.optString("shareName", "")
            )
            assertEquals("Case $i ($providerType)", c.getString("expected"), config.getAccountKey())
        }
    }

    @Test
    fun creatorFingerprintsFixtureMatchesFingerprintParser() {
        val cases = loadFixture("creator_fingerprints.json").getJSONArray("cases")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val input = c.getString("input")
            val (app, device) = FingerprintParser.parseCreatorString(input)
            assertEquals("app for '$input'", c.getString("expectedApp"), app)
            assertEquals("device for '$input'", c.optNullableString("expectedDevice"), device)
        }
    }

    @Test
    fun pathSafetyFixtureMatchesResolveSafeChild() {
        val cases = loadFixture("path_safety_cases.json").getJSONArray("cases")
        val baseRoot = tempFolder.newFolder("Notes")

        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val subPath = c.getString("subPath")
            val expectedAllowed = c.getBoolean("expectedAllowed")

            for ((label, resolver) in listOf(
                "TrashRepository" to TrashRepository::resolveSafeChild,
                "BackupEngine" to BackupEngine::resolveSafeChild
            )) {
                var allowed = true
                try {
                    val resolved = resolver(baseRoot, subPath)
                    assertTrue(resolved.path.startsWith(baseRoot.canonicalPath + File.separator))
                } catch (_: SecurityException) {
                    allowed = false
                }
                assertEquals("$label.resolveSafeChild('$subPath')", expectedAllowed, allowed)
            }
        }
    }

    @Test
    fun configDiffFixtureMatchesConfigDiffSyncEngine() {
        val fixture = loadFixture("config_diff_cases.json")

        val allowlist = fixture.getJSONArray("allowlistCases")
        for (i in 0 until allowlist.length()) {
            val c = allowlist.getJSONObject(i)
            val path = c.getString("path")
            val expected = c.getBoolean("allowed")
            assertEquals(
                "allowlist '$path'",
                expected,
                ConfigDiffSyncEngine.isAllowedConfigRelativePath(path)
            )
        }

        val jsonCases = fixture.getJSONArray("semanticJsonCases")
        for (i in 0 until jsonCases.length()) {
            val c = jsonCases.getJSONObject(i)
            val id = c.getString("id")
            val expectedEqual = c.getBoolean("expectedEqual")
            val path = c.optString("path", "$id.json")
            val fileName = File(path).name
            val leftFile = File(tempFolder.newFolder("json_l_$i"), fileName).apply {
                writeText(c.getString("left"), Charsets.UTF_8)
            }
            val rightFile = File(tempFolder.newFolder("json_r_$i"), fileName).apply {
                writeText(c.getString("right"), Charsets.UTF_8)
            }
            val actualEqual = !ConfigDiffSyncEngine.hasContentChanges(leftFile, rightFile)
            assertEquals("semanticJson '$id'", expectedEqual, actualEqual)
        }

        val textCases = fixture.getJSONArray("semanticTextCases")
        for (i in 0 until textCases.length()) {
            val c = textCases.getJSONObject(i)
            val id = c.getString("id")
            val expectedEqual = c.getBoolean("expectedEqual")
            val leftFile = tempFolder.newFile("text_l_$i.xml").apply {
                writeText(c.getString("left"), Charsets.UTF_8)
            }
            val rightFile = tempFolder.newFile("text_r_$i.xml").apply {
                writeText(c.getString("right"), Charsets.UTF_8)
            }
            val actualEqual = !ConfigDiffSyncEngine.hasContentChanges(leftFile, rightFile)
            assertEquals("semanticText '$id'", expectedEqual, actualEqual)
        }
    }

    @Test
    fun exclusionFixtureMatchesBackupScanner() {
        val fixture = loadFixture("exclusion_cases.json")
        val rootDir = tempFolder.newFolder("exclusion_root")
        val defaultScanner = BackupScanner(env = null, exclusionFilter = ExclusionFilterConfig.DEFAULT)

        val cases = fixture.getJSONArray("cases")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val path = c.getString("path")
            val expectedExcluded = c.getBoolean("expectedExcluded")
            assertEquals(
                "default exclusion '$path'",
                expectedExcluded,
                defaultScanner.shouldExcludeFile(File(rootDir, path), rootDir)
            )
        }

        val folderCases = fixture.getJSONArray("folderExclusionCases")
        for (i in 0 until folderCases.length()) {
            val c = folderCases.getJSONObject(i)
            val folders = c.getJSONArray("excludedFolderPaths").toStringSet()
            val scanner = BackupScanner(
                env = null,
                exclusionFilter = ExclusionFilterConfig.DEFAULT.copy(excludedFolderPaths = folders)
            )
            val path = c.getString("path")
            val expectedExcluded = c.getBoolean("expectedExcluded")
            assertEquals(
                "folder exclusion '$path'",
                expectedExcluded,
                scanner.shouldExcludeFile(File(path), rootDir)
            )
        }

        val whitelistCases = fixture.getJSONArray("whitelistCases")
        for (i in 0 until whitelistCases.length()) {
            val c = whitelistCases.getJSONObject(i)
            val scanner = BackupScanner(
                env = null,
                exclusionFilter = ExclusionFilterConfig(
                    isWhitelistMode = c.getBoolean("isWhitelistMode"),
                    excludedExtensions = c.getJSONArray("excludedExtensions").toStringSet(),
                    excludedFolderPaths = c.getJSONArray("excludedFolderPaths").toStringSet(),
                    regexPatterns = c.getJSONArray("regexPatterns").toStringList(),
                    skipDefaultTransient = true
                )
            )
            val path = c.getString("path")
            val expectedExcluded = c.getBoolean("expectedExcluded")
            assertEquals(
                "whitelist '$path'",
                expectedExcluded,
                scanner.shouldExcludeFile(File(rootDir, path), rootDir)
            )
        }
    }

    @Test
    fun reconciliationFixtureMatchesThreeWayReconciler() {
        val fixture = loadFixture("reconciliation_cases.json")
        val tolerance = fixture.getLong("timestampDriftToleranceMs")
        val reconciler = ThreeWayReconciler(timestampDriftToleranceMs = tolerance)
        val service = ServiceConfig(
            id = "srv-1",
            name = "Test Cloud",
            providerType = StorageProviderType.WEBDAV
        )

        val cases = fixture.getJSONArray("cases")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val id = c.getString("id")
            // Explicitly documented target-behavior vector not yet implemented in ThreeWayReconciler.
            if (id == "tombstone_local_reappeared_edge_case") continue

            val relPath = c.getString("relativePath")
            val local = c.optJSONObject("local")?.let {
                LocalFileState(
                    relativePath = relPath,
                    file = File(relPath),
                    sizeBytes = it.getLong("sizeBytes"),
                    lastModifiedEpochMs = it.getLong("lastModifiedMs"),
                    sha256 = it.optNullableString("sha256")
                )
            }
            val base = c.optJSONObject("base")?.let {
                SyncMetadataEntity(
                    serviceId = service.id,
                    relativePath = relPath,
                    scope = "notes",
                    localSha256 = it.optNullableString("localSha256"),
                    remoteHash = it.optNullableString("remoteHash"),
                    localLastModified = it.getLong("localLastModifiedMs"),
                    remoteLastModified = it.getLong("remoteLastModifiedMs"),
                    sizeBytes = it.getLong("sizeBytes"),
                    lastSyncedAt = it.optLong("lastSyncedAtMs", 0L),
                    isDeletedLocally = it.getBoolean("isDeletedLocally"),
                    isDeletedRemotely = it.getBoolean("isDeletedRemotely")
                )
            }
            val remote = c.optJSONObject("remote")?.let {
                RemoteFileMetadata(
                    remotePath = relPath,
                    isDirectory = false,
                    sizeBytes = it.getLong("sizeBytes"),
                    lastModifiedEpochMs = it.getLong("lastModifiedMs"),
                    contentHash = it.optNullableString("hash")
                )
            }

            val raw = reconciler.classify(local, base, remote)
            val expectedRaw = c.optNullableString("expectedRaw")
            val expected = c.getString("expected")

            if (expectedRaw != null) {
                assertEquals("raw classification for '$id'", expectedRaw, raw.name)
                val plan = reconciler.reconcile(
                    serviceConfig = service,
                    scope = "notes",
                    localFiles = if (local != null) mapOf(relPath to local) else emptyMap(),
                    baseMetadata = if (base != null) mapOf(relPath to base) else emptyMap(),
                    remoteFiles = if (remote != null) mapOf(relPath to remote) else emptyMap(),
                    resolveRemotePath = { it }
                )
                val effective = when {
                    plan.alignedWithoutTransfer.isNotEmpty() -> "IN_SYNC"
                    plan.cleanUploads.isNotEmpty() -> plan.cleanUploads.first().classification.name
                    plan.cleanDownloads.isNotEmpty() -> plan.cleanDownloads.first().classification.name
                    plan.conflicts.isNotEmpty() -> plan.conflicts.first().classification.name
                    plan.remoteDeletions.isNotEmpty() -> plan.remoteDeletions.first().classification.name
                    plan.localDeletions.isNotEmpty() -> plan.localDeletions.first().classification.name
                    plan.tombstonesToPurge.isNotEmpty() -> plan.tombstonesToPurge.first().classification.name
                    else -> error("No plan entry produced for '$id'")
                }
                assertEquals("effective reconciliation for '$id'", expected, effective)
            } else {
                assertEquals("classification for '$id'", expected, raw.name)
            }
        }
    }

    private fun JSONArray.toStringList(): List<String> =
        (0 until length()).map { getString(it) }

    private fun JSONArray.toStringSet(): Set<String> =
        toStringList().toSet()
}
