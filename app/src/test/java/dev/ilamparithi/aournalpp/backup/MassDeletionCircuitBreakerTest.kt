package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.engine.MassDeletionCircuitBreaker
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MassDeletionCircuitBreakerTest {

    private lateinit var circuitBreaker: MassDeletionCircuitBreaker
    private lateinit var serviceConfig: ServiceConfig

    @Before
    fun setUp() {
        circuitBreaker = MassDeletionCircuitBreaker()
        serviceConfig = ServiceConfig(
            id = "test_cb_srv",
            name = "Nextcloud",
            providerType = StorageProviderType.NEXTCLOUD,
            maxDeletionCount = 5,
            maxDeletionPercentage = 25
        )
    }

    @Test
    fun testSafeDeletion_BelowThreshold_DoesNotTrip() {
        // 3 files marked for deletion out of 100 total repository files
        val eval = circuitBreaker.evaluate(
            serviceConfig = serviceConfig,
            candidateDeletionCount = 3,
            totalRepositoryCount = 100
        )
        assertFalse("Circuit breaker should not trip for 3 deletions", eval.isTripped)
    }

    @Test
    fun testMassDeletion_ExceedsCountAndPercentage_Trips() {
        // 15 files marked for deletion out of 40 total repository files (37.5% > 25%)
        val eval = circuitBreaker.evaluate(
            serviceConfig = serviceConfig,
            candidateDeletionCount = 15,
            totalRepositoryCount = 40
        )
        assertTrue("Circuit breaker must trip when both count and percentage are breached", eval.isTripped)
    }

    @Test
    fun testZeroDeletions_DoesNotTrip() {
        val eval = circuitBreaker.evaluate(
            serviceConfig = serviceConfig,
            candidateDeletionCount = 0,
            totalRepositoryCount = 50
        )
        assertFalse(eval.isTripped)
    }

    @Test
    fun testSmallRepository_HighDeletionCount_TripsSafeguard() {
        // 6 files marked for deletion out of 8 total files (> maxDeletionCount of 5)
        val eval = circuitBreaker.evaluate(
            serviceConfig = serviceConfig,
            candidateDeletionCount = 6,
            totalRepositoryCount = 8
        )
        assertTrue(eval.isTripped)
    }
}

