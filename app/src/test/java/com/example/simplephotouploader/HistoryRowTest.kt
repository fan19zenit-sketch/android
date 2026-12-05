package com.example.simplephotouploader

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HistoryRowTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun progressKeepsWholeReportWhenFilteringAndOnlyCountsConfirmedPhotos() {
        val confirmed = photo("first", "sent", message = "max-1", cleaning = "report", step = 1)
        val waiting = photo("second", "queued", cleaning = "report", step = 2)
        val unknown = photo("third", "delivery_unknown", cleaning = "report", step = 3)
        val deleted = photo("fourth", "sent", message = "max-4", cleaning = "report", step = 4).copy(chatDeleted = true)
        val noMessage = photo("fifth", "sent", cleaning = "report", step = 5)
        val plain = photo("original", "sent", message = "max-6")
        val rows = HistoryRow.group(listOf(noMessage, deleted, unknown, waiting, plain, confirmed))
        val row = rows.first()
        assertEquals(2, rows.size)
        assertEquals(LabReportMode.CLEANING, row.reportMode)
        assertEquals(listOf(confirmed, waiting, unknown, deleted, noMessage), row.orderedPhotos)
        assertEquals(1, row.deliveredCount)
        assertTrue(row.hasDeleted)
        assertTrue(row.hasUnconfirmed)
        assertEquals(listOf(row), rows.filter { it.matches(HistoryOrder.Filter.IN_PROGRESS) })
    }

    @Test fun reportKindsDoNotMergeAndOnlyLocalFailuresWithOriginalFileCanBeRetried() {
        val cleaning = photo("clean", "cleaning_review", cleaning = "shared-id", step = 1)
        val purchase = photo("receipt", "error").copy(purchaseId = "shared-id", purchaseIndex = 0, isPurchase = true)
        val recoverable = purchase.copy(photoPath = folder.newFile().absolutePath)
        val rows = HistoryRow.group(listOf(cleaning, purchase))
        assertEquals(listOf(LabReportMode.CLEANING, LabReportMode.PURCHASE), rows.map { it.reportMode })
        assertTrue(rows.first().hasDraft)
        assertFalse(purchase.canRetryLocal())
        assertTrue(recoverable.canRetryLocal())
        assertFalse(recoverable.copy(jobId = "known-job").canRetryLocal())
        assertFalse(recoverable.copy(status = "delivery_unknown").canRetryLocal())
        assertFalse(recoverable.copy(status = "sent", jobId = "known-job", messageId = "max").canDeleteInChat())
    }

    private fun photo(id: String, status: String, message: String? = null, cleaning: String? = null, step: Int? = null) =
        PhotoHistoryStore.Entry(id, null, message, false, "missing-$id", null,
            "2026-12-03T08:00:00Z", null, status, null, status == "queued",
            cleaningSession = cleaning, cleaningStep = step)
}
