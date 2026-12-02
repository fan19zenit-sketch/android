package com.example.simplephotouploader

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class CameraQueueSummary(
    val queued: Int = 0,
    val atServer: Int = 0,
    val issues: Int = 0,
    val thumbnailPath: String? = null,
)

@Dao
interface PhotoRecordDao {
    @Query("""
        SELECT COUNT(CASE WHEN queuedInUploadQueue = 1 THEN 1 END) AS queued,
               COUNT(CASE WHEN status IN ('uploaded_to_server', 'sending_to_chat') THEN 1 END) AS atServer,
               COUNT(CASE WHEN status IN ('error', 'needs_review', 'delivery_unknown') THEN 1 END) AS issues,
               (SELECT thumbnailPath FROM photo_records
                WHERE status NOT IN ('local_preparing', 'cleaning_discarded', 'report_discarded', 'purchase_draft')
                ORDER BY capturedAt DESC LIMIT 1) AS thumbnailPath
        FROM photo_records
        WHERE status NOT IN ('local_preparing', 'cleaning_discarded', 'report_discarded', 'purchase_draft')
    """)
    fun observeCameraQueue(): Flow<CameraQueueSummary>

    @Query("UPDATE photo_records SET thumbnailPath = :thumb, status = :status, error = :error, queuedInUploadQueue = :queue, cleaningSession = :session, cleaningStep = :step WHERE photoPath = :path AND status = 'local_preparing' AND jobId IS NULL")
    fun finishLocalPreparation(path: String, thumb: String?, error: String?, status: String, queue: Boolean,
                               session: String?, step: Int?): Int

    @Query("SELECT * FROM photo_records WHERE id = :id LIMIT 1")
    fun getById(id: String): PhotoRecordEntity?

    @Query("SELECT * FROM photo_records WHERE status = 'awaiting_report' ORDER BY capturedAt LIMIT 1")
    fun pendingLabReportForm(): PhotoRecordEntity?

    @Query("SELECT * FROM photo_records WHERE status = 'awaiting_report' ORDER BY capturedAt")
    fun pendingLabReportForms(): List<PhotoRecordEntity>

    @Query("SELECT * FROM lab_purchase_draft WHERE shiftKey = :shiftKey")
    fun getPurchaseDraft(shiftKey: String): LabPurchaseDraftEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertPurchaseDraft(draft: LabPurchaseDraftEntity)

    @Query("DELETE FROM lab_purchase_draft WHERE shiftKey = :shiftKey AND id = :id")
    fun deletePurchaseDraft(shiftKey: String, id: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM lab_purchase_draft WHERE id = :id)")
    fun hasPurchaseDraft(id: String): Boolean

    @Query("SELECT * FROM photo_records WHERE purchaseId = :id ORDER BY purchaseIndex")
    fun getPurchasePhotos(id: String): List<PhotoRecordEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertPurchaseCapture(record: PhotoRecordEntity)

    @Query("""UPDATE photo_records SET reportData = :report, status = 'queued', queuedInUploadQueue = 1
        WHERE id = :id AND purchaseId = :purchaseId AND status = 'purchase_draft' AND jobId IS NULL
        AND reportData IS NULL AND queuedInUploadQueue = 0""")
    fun queuePurchasePhoto(id: String, purchaseId: String, report: String): Int

    @Query("""UPDATE photo_records SET status = 'report_discarded', purchaseId = NULL, purchaseIndex = NULL, purchaseWeighed = NULL
        WHERE purchaseId = :id AND status = 'purchase_draft' AND jobId IS NULL AND queuedInUploadQueue = 0""")
    fun discardPurchasePhotos(id: String): Int

    @Query("SELECT * FROM photo_records WHERE cleaningSession = :session ORDER BY cleaningStep")
    fun getCleaningPhotos(session: String): List<PhotoRecordEntity>

    @Query("SELECT * FROM photo_records WHERE cleaningSession = :session AND cleaningStep = :step ORDER BY rowid DESC LIMIT 1")
    fun getCleaningPhoto(session: String, step: Int): PhotoRecordEntity?

    @Query("UPDATE photo_records SET status = 'queued', queuedInUploadQueue = 1 WHERE cleaningSession = :session AND cleaningStep = :step AND status = 'cleaning_review' AND jobId IS NULL")
    fun releaseCleaningPhoto(session: String, step: Int): Int

    @Query("SELECT * FROM photo_records WHERE status IN ('cleaning_discarded', 'report_discarded')")
    fun discardedLocalPhotos(): List<PhotoRecordEntity>

    @Query("DELETE FROM photo_records WHERE id = :id AND status IN ('cleaning_discarded', 'report_discarded')")
    fun deleteDiscardedLocalPhoto(id: String)

    @Query("""UPDATE photo_records SET reportData = :report, reportDraft = NULL, status = 'queued', queuedInUploadQueue = 1
        WHERE id = :id AND status = 'awaiting_report' AND reportDraft IS NOT NULL
        AND reportData IS NULL AND jobId IS NULL AND queuedInUploadQueue = 0""")
    fun completeLabReport(id: String, report: String): Int

    @Query("""UPDATE photo_records SET status = 'report_discarded', reportDraft = NULL
        WHERE id = :id AND status = 'awaiting_report' AND reportDraft IS NOT NULL
        AND reportData IS NULL AND jobId IS NULL AND queuedInUploadQueue = 0""")
    fun discardLabReport(id: String): Int

    @Query("SELECT photoPath FROM photo_records WHERE status = 'local_preparing' AND jobId IS NULL")
    fun interruptedPaths(): List<String>

    @Query("SELECT COUNT(*) FROM photo_records WHERE queuedInUploadQueue = 1")
    fun queuedCount(): Int

    @Query("SELECT COUNT(*) FROM photo_records WHERE jobId IS NOT NULL AND status IN ('uploaded_to_server', 'sending_to_chat')")
    fun pendingCount(): Int

    @Query("SELECT COUNT(*) FROM photo_records WHERE status IN ('error', 'needs_review', 'delivery_unknown')")
    fun issueCount(): Int

    @Query("SELECT * FROM photo_records WHERE status IN ('error', 'needs_review', 'delivery_unknown')")
    fun getAttentionRecords(): List<PhotoRecordEntity>

    @Query("SELECT MIN(capturedAt) FROM photo_records WHERE queuedInUploadQueue = 1")
    fun oldestQueuedAt(): String?

    @Query("SELECT COUNT(*) FROM photo_records WHERE jobId IS NOT NULL AND photoContext IS NOT NULL AND (photoContextAck IS NULL OR photoContextAck = 'unresolved')")
    fun pendingContextCount(): Int

    @Query("SELECT COUNT(*) FROM photo_records WHERE photoContextAck = 'conflict'")
    fun contextConflictCount(): Int

    @Query("SELECT COUNT(*) FROM photo_records WHERE photoContextAck = 'invalid_context'")
    fun invalidContextCount(): Int

    @Query("SELECT * FROM photo_records WHERE jobId IS NOT NULL AND status IN ('uploaded_to_server', 'sending_to_chat', 'delivery_unknown') ORDER BY capturedAt ASC")
    fun getPendingServerRecords(): List<PhotoRecordEntity>

    @Query("UPDATE photo_records SET jobId = :jobId, status = 'uploaded_to_server', error = NULL, queuedInUploadQueue = 0 WHERE photoPath = :path")
    fun acknowledgeUpload(path: String, jobId: String)

    @Query("SELECT * FROM photo_records WHERE jobId IS NOT NULL AND photoContext IS NOT NULL AND (photoContextAck IS NULL OR photoContextAck = 'unresolved') ORDER BY capturedAt ASC")
    fun getPendingPhotoContexts(): List<PhotoRecordEntity>

    @Query("UPDATE photo_records SET photoContextAck = :resolution WHERE id = :id AND jobId IS NOT NULL AND photoContext = :context AND (photoContextAck IS NULL OR photoContextAck = 'unresolved')")
    fun acknowledgePhotoContext(id: String, context: String, resolution: String): Int

    @Query("UPDATE photo_records SET photoContextAck = 'conflict' WHERE id = :id AND jobId IS NOT NULL AND photoContext = :context AND (photoContextAck IS NULL OR photoContextAck = 'unresolved')")
    fun markPhotoContextConflict(id: String, context: String): Int

    @Query("UPDATE photo_records SET photoContextAck = 'invalid_context' WHERE id = :id AND jobId IS NOT NULL AND photoContext = :context AND (photoContextAck IS NULL OR photoContextAck = 'unresolved')")
    fun markPhotoContextInvalid(id: String, context: String): Int

    @Query("UPDATE photo_records SET photoContextAck = NULL WHERE photoPath = :path AND jobId IS NOT NULL AND photoContextAck = 'invalid_context'")
    fun retryInvalidPhotoContext(path: String): Int

    @Query("UPDATE photo_records SET status = 'queued', error = NULL, queuedInUploadQueue = 1, manualRetryApproved = 1 WHERE photoPath = :path AND jobId IS NULL AND chatDeleted = 0 AND reportDraft IS NULL AND status IN ('error', 'needs_review', 'retrying')")
    fun retryLocal(path: String): Int
    @Query("SELECT * FROM photo_records WHERE status NOT IN ('local_preparing', 'cleaning_discarded', 'report_discarded', 'purchase_draft') ORDER BY capturedAt DESC")
    fun getAllHistory(): List<PhotoRecordEntity>

    @Query("SELECT * FROM photo_records ORDER BY capturedAt DESC LIMIT 1")
    fun getLatest(): PhotoRecordEntity?

    @Query("SELECT photoPath FROM photo_records WHERE queuedInUploadQueue = 1 ORDER BY capturedAt ASC")
    fun getQueuedPaths(): List<String>

    @Query("SELECT * FROM photo_records WHERE queuedInUploadQueue = 1 ORDER BY capturedAt ASC")
    fun getQueuedRecords(): List<PhotoRecordEntity>

    @Query("SELECT * FROM photo_records WHERE photoPath = :photoPath LIMIT 1")
    fun getByPhotoPath(photoPath: String): PhotoRecordEntity?

    @Query("SELECT * FROM photo_records WHERE jobId = :jobId LIMIT 1")
    fun getByJobId(jobId: String): PhotoRecordEntity?

    @Query("SELECT * FROM photo_records WHERE jobId = :jobId")
    fun getAllByJobId(jobId: String): List<PhotoRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(record: PhotoRecordEntity)

    @Update
    fun update(record: PhotoRecordEntity)

    @Query("DELETE FROM photo_records WHERE photoPath = :photoPath")
    fun deleteByPhotoPath(photoPath: String)

    @Query("UPDATE photo_records SET queuedInUploadQueue = :queued WHERE photoPath = :photoPath")
    fun setQueuedState(photoPath: String, queued: Boolean)

    @Query("SELECT COUNT(*) FROM photo_records")
    fun count(): Int
}
