package dev.ilamparithi.aournalpp.ui.common

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppToastControllerTest {

    @Test
    fun fifoQueue_advancesInOrderOnDismiss() = runTest {
        val queue = AppToastQueue()
        queue.current.test {
            assertNull(awaitItem())

            queue.show("First", ToastDuration.SHORT)
            val first = awaitItem()!!
            assertEquals("First", first.text)
            assertEquals(ToastDuration.SHORT, first.duration)

            queue.show("Second", ToastDuration.LONG)
            queue.show("Third", ToastDuration.SHORT)
            expectNoEvents()

            queue.dismissCurrent(expectedId = first.id)
            val second = awaitItem()!!
            assertEquals("Second", second.text)
            assertEquals(ToastDuration.LONG, second.duration)

            // Mismatched expectedId must not advance the active toast
            queue.dismissCurrent(expectedId = first.id)
            expectNoEvents()

            queue.dismissCurrent(expectedId = second.id)
            val third = awaitItem()!!
            assertEquals("Third", third.text)

            queue.dismissCurrent(expectedId = third.id)
            assertNull(awaitItem())
        }
    }

    @Test
    fun duplicateAndBlankSuppression_dropsNoise() = runTest {
        val queue = AppToastQueue()
        queue.show("   ")
        assertNull(queue.current.value)

        queue.show("Copied")
        val firstId = queue.current.value!!.id
        queue.show("Copied")
        queue.dismissCurrent(firstId)
        assertNull(queue.current.value)

        // Tail duplicate suppression while active toast differs
        queue.show("A")
        val aId = queue.current.value!!.id
        queue.show("B")
        queue.show("B")
        queue.dismissCurrent(aId)
        val bId = queue.current.value!!.id
        assertEquals("B", queue.current.value?.text)
        queue.dismissCurrent(bId)
        assertNull(queue.current.value)
    }

    @Test
    fun dialogWindowDepth_tracksNestedModalsSafely() {
        val queue = AppToastQueue()
        assertEquals(0, queue.activeDialogCount.value)
        queue.onDialogWindowShown()
        queue.onDialogWindowShown()
        assertEquals(2, queue.activeDialogCount.value)
        queue.onDialogWindowHidden()
        assertEquals(1, queue.activeDialogCount.value)
        queue.onDialogWindowHidden()
        queue.onDialogWindowHidden() // clamped at 0
        assertEquals(0, queue.activeDialogCount.value)
    }
}
