package dev.ilamparithi.aournalpp.ui.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentHubLoadingStateTest {

    @Test
    fun shouldShowEmptyState_neverTrueWhileLoading() {
        assertFalse(
            DocumentHubViewModel.shouldShowEmptyState(
                isLoading = true,
                hasFolders = false,
                hasNotes = false,
                hasAudioItems = false
            )
        )
    }

    @Test
    fun shouldShowEmptyState_trueOnlyWhenLoadedAndEverythingEmpty() {
        assertTrue(
            DocumentHubViewModel.shouldShowEmptyState(
                isLoading = false,
                hasFolders = false,
                hasNotes = false,
                hasAudioItems = false
            )
        )
    }

    @Test
    fun shouldShowEmptyState_falseWhenAnyContentExists() {
        assertFalse(
            DocumentHubViewModel.shouldShowEmptyState(
                isLoading = false,
                hasFolders = true,
                hasNotes = false,
                hasAudioItems = false
            )
        )
        assertFalse(
            DocumentHubViewModel.shouldShowEmptyState(
                isLoading = false,
                hasFolders = false,
                hasNotes = true,
                hasAudioItems = false
            )
        )
        assertFalse(
            DocumentHubViewModel.shouldShowEmptyState(
                isLoading = false,
                hasFolders = false,
                hasNotes = false,
                hasAudioItems = true
            )
        )
    }
}
