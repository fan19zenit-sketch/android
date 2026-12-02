package com.example.simplephotouploader

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo

@Entity(
    tableName = "photo_records",
    indices = [
        Index(value = ["photoPath"], unique = true),
        Index(value = ["capturedAt"]),
        Index(value = ["queuedInUploadQueue"]),
        Index(value = ["purchaseId", "purchaseIndex"], unique = true),
    ]
)
data class PhotoRecordEntity(
    @PrimaryKey val id: String,
    val jobId: String?,
    val messageId: String?,
    val chatDeleted: Boolean,
    val photoPath: String,
    val thumbnailPath: String?,
    val capturedAt: String,
    val sentAt: String?,
    val status: String,
    val error: String?,
    val queuedInUploadQueue: Boolean,
    @ColumnInfo(defaultValue = "0") val manualRetryApproved: Boolean = false,
    val photoContext: String? = null,
    val photoContextAck: String? = null,
    val captureDeviceUuid: String? = null,
    val captureBackendUrl: String? = null,
    val reportData: String? = null,
    val reportDraft: String? = null,
    val cleaningSession: String? = null,
    val cleaningStep: Int? = null,
    val purchaseId: String? = null,
    val purchaseIndex: Int? = null,
    val purchaseWeighed: Boolean? = null,
)
