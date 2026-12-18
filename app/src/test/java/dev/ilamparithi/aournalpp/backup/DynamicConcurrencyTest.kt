package dev.ilamparithi.aournalpp.backup

import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class DynamicConcurrencyTest {

    @Test
    fun testDynamicConcurrencyScaling() = runBlocking {
        val concurrencyFlow = MutableStateFlow(1)
        val inFlightWorkers = AtomicInteger(0)
        val peakWorkers = AtomicInteger(0)
        val processedItems = Collections.synchronizedList(mutableListOf<Int>())

        val items = (1..20).toList()

        val job = launch {
            BackupEngine.processWithDynamicConcurrency(
                items = items,
                concurrencyFlow = concurrencyFlow
            ) { item ->
                val current = inFlightWorkers.incrementAndGet()
                peakWorkers.updateAndGet { prev -> maxOf(prev, current) }
                try {
                    delay(30)
                    processedItems.add(item)
                } finally {
                    inFlightWorkers.decrementAndGet()
                }
            }
        }

        // Initially concurrency is 1. After 50ms, dynamically bump concurrency to 4.
        delay(50)
        concurrencyFlow.value = 4

        job.join()

        assertEquals(20, processedItems.size)
        assertTrue("Peak workers should be >= 3, was ${peakWorkers.get()}", peakWorkers.get() >= 3)
    }
}
