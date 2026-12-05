package com.example.simplephotouploader

import java.io.File

internal data class HistoryRow(val id: String, val photos: List<PhotoHistoryStore.Entry>, val reportMode: LabReportMode?) {
    val latest get() = photos.first()
    val deliveredCount get() = photos.count { it.status == "sent" && !it.messageId.isNullOrBlank() && !it.chatDeleted }
    val hasDraft get() = photos.any { it.status == "cleaning_review" }
    val hasUnconfirmed get() = photos.any {
        !it.chatDeleted && (it.status == "delivery_unknown" || it.status == "sent" && it.messageId.isNullOrBlank())
    }
    val hasError get() = photos.any { it.status in setOf("error", "needs_review") }
    val hasDeleted get() = photos.any { it.chatDeleted }
    val orderedPhotos get() = photos.sortedBy { it.cleaningStep ?: it.purchaseIndex ?: 0 }

    fun matches(filter: HistoryOrder.Filter) = photos.any {
        HistoryOrder.matches(filter, it.status, it.queuedInUploadQueue, it.chatDeleted)
    }

    companion object {
        fun group(items: List<PhotoHistoryStore.Entry>): List<HistoryRow> {
            return items.groupBy {
                when {
                    it.cleaningSession != null -> "cleaning:${it.cleaningSession}"
                    it.purchaseId != null -> "purchase:${it.purchaseId}"
                    else -> "photo:${it.id}"
                }
            }.map { (id, photos) ->
                val mode = when {
                    photos.first().cleaningSession != null -> LabReportMode.CLEANING
                    photos.first().purchaseId != null -> LabReportMode.PURCHASE
                    else -> null
                }
                HistoryRow(id, photos, mode)
            }
        }
    }
}

internal fun PhotoHistoryStore.Entry.canRetryLocal() = jobId.isNullOrBlank() && !chatDeleted &&
    status in setOf("error", "needs_review", "retrying") && File(photoPath).isFile

internal fun PhotoHistoryStore.Entry.canDeleteInChat() = status == "sent" && !isPurchase && !chatDeleted &&
    !jobId.isNullOrBlank() && !messageId.isNullOrBlank()
