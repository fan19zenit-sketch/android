package com.example.simplephotouploader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

object PhotoHistoryStore {
    private const val THUMB_SIZE = 320

    data class Entry(
        val id: String,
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
        val photoContextAck: String? = null,
        val captureAuthor: String? = null,
        val reportTitle: String? = null,
        val isPurchase: Boolean = false,
        val cleaningSession: String? = null,
        val cleaningStep: Int? = null,
        val purchaseId: String? = null,
        val purchaseIndex: Int? = null,
    )

    internal fun addQueued(
        context: Context,
        photoPath: String,
        capturedAt: String = Instant.now().toString(),
        photoContext: String? = null,
        captureDeviceUuid: String? = null,
        captureBackendUrl: String? = null,
        locallyPreparing: Boolean = false,
        reportData: String? = null,
        reportDraft: String? = null,
        labPurchase: LabPurchaseCapture? = null,
    ): String {
        require(labPurchase == null || locallyPreparing && reportData == null && reportDraft == null)
        val db = PilotDatabase.get(context)
        val dao = db.photoRecordDao()
        val existing = dao.getByPhotoPath(photoPath)
        if (existing != null) {
            if (labPurchase != null) {
                check(existing.purchaseId == labPurchase.id && existing.purchaseIndex == labPurchase.index &&
                    existing.purchaseWeighed == labPurchase.weighed)
            }
            return existing.id
        }

        val id = UUID.randomUUID().toString()
        val thumbnailPath = if (locallyPreparing) null else createThumbnail(context, photoPath, id)
        val record = PhotoRecordEntity(
            id = id,
            jobId = null,
            messageId = null,
            chatDeleted = false,
            photoPath = photoPath,
            thumbnailPath = thumbnailPath,
            capturedAt = capturedAt,
            sentAt = null,
            status = if (locallyPreparing) "local_preparing" else "queued",
            error = null,
            queuedInUploadQueue = !locallyPreparing,
            photoContext = photoContext,
            captureDeviceUuid = captureDeviceUuid,
            captureBackendUrl = captureBackendUrl,
            reportData = reportData,
            reportDraft = reportDraft,
            purchaseId = labPurchase?.id,
            purchaseIndex = labPurchase?.index,
            purchaseWeighed = labPurchase?.weighed,
        )
        if (labPurchase == null) {
            dao.insert(record)
        } else {
            db.runInTransaction {
                labPurchase.checkAvailable(dao)
                dao.insertPurchaseCapture(record)
            }
        }
        return id
    }

    internal fun finishPreparation(context: Context, path: String, id: String, holdReason: String?,
                                   needsReportForm: Boolean = false, cleaning: LabReportSession.Cleaning? = null) {
        val db = PilotDatabase.get(context)
        val dao = db.photoRecordDao()
        val purchaseId = dao.getById(id)?.purchaseId
        if ((cleaning != null || purchaseId != null) && holdReason != null) {
            holdOrDropPreparation(context, File(path))
            return
        }
        val thumbnail = createThumbnail(context, path, id)
        val ready = holdReason == null
        val status = when {
            !ready -> "needs_review"
            needsReportForm -> "awaiting_report"
            cleaning != null -> "cleaning_review"
            purchaseId != null -> PURCHASE_DRAFT_STATUS
            else -> "queued"
        }
        db.runInTransaction {
            if (purchaseId != null) {
                val staged = dao.getById(id)
                check(staged != null && staged.purchaseId == purchaseId && staged.photoPath == path &&
                    dao.hasPurchaseDraft(purchaseId) && File(path).isFile && File(path).length() > 0) {
                    "Purchase capture is unavailable"
                }
            }
            if (cleaning != null) {
                check(dao.getCleaningPhoto(cleaning.id, cleaning.step + 1) == null) {
                    "This cleaning slot already has a photo"
                }
            }
            val updated = dao.finishLocalPreparation(path, thumbnail, holdReason, status,
                ready && !needsReportForm && cleaning == null && purchaseId == null,
                cleaning?.id, cleaning?.step?.plus(1))
            check(updated == 1) { "Preparation no longer owns this capture" }
            if (cleaning != null && cleaning.lastPhotoStep > 0) {
                dao.releaseCleaningPhoto(cleaning.id, cleaning.lastPhotoStep)
            }
        }
    }

    fun holdOrDropPreparation(context: Context, file: File) {
        val db = PilotDatabase.get(context)
        val dao = db.photoRecordDao()
        val discarded = db.runInTransaction<PhotoRecordEntity?> {
            val record = dao.getByPhotoPath(file.absolutePath)
            if (record?.status != "local_preparing") return@runInTransaction null
            val reportMode = record.reportData?.let { runCatching { JSONObject(it).optString("mode") }.getOrNull() }
            if (record.purchaseId != null) {
                dao.update(record.copy(status = "report_discarded", queuedInUploadQueue = false,
                    purchaseId = null, purchaseIndex = null, purchaseWeighed = null))
                return@runInTransaction record
            }
            if (reportMode == "cleaning") {
                dao.update(record.asDiscardedCleaningPhoto())
                return@runInTransaction record
            }
            if (file.length() > 0) dao.update(record.copy(status = "needs_review",
                error = context.getString(R.string.camera_save_error)))
            else dao.deleteByPhotoPath(file.absolutePath)
            null
        }
        discarded?.let { purgeDiscardedLocalPhoto(context, it) }
    }

    private fun PhotoRecordEntity.asDiscardedCleaningPhoto() =
        copy(status = "cleaning_discarded", queuedInUploadQueue = false, cleaningSession = null, cleaningStep = null)

    internal fun discardLabReportDraft(context: Context, id: String): Boolean {
        val dao = PilotDatabase.get(context).photoRecordDao()
        val draft = dao.getById(id) ?: return false
        if (dao.discardLabReport(id) != 1) return false
        purgeDiscardedLocalPhoto(context, draft)
        return true
    }

    internal fun purgeDiscardedLocalPhotos(
        context: Context,
        dao: PhotoRecordDao = PilotDatabase.get(context).photoRecordDao(),
    ) {
        dao.discardedLocalPhotos().forEach { purgeDiscardedLocalPhoto(context, it, dao) }
    }

    private fun purgeDiscardedLocalPhoto(
        context: Context,
        record: PhotoRecordEntity,
        dao: PhotoRecordDao = PilotDatabase.get(context).photoRecordDao(),
    ) {
        val file = File(record.photoPath)
        val thumb = record.thumbnailPath?.let(::File) ?: File(context.filesDir, "history_thumbs/" + record.id + ".jpg")
        if ((file.delete() || !file.exists()) && (thumb.delete() || !thumb.exists())) {
            dao.deleteDiscardedLocalPhoto(record.id)
        }
    }

    fun markSending(context: Context, photoPath: String) = updateByPhotoPath(context, photoPath) {
        it.copy(status = "sending", error = null)
    }

    fun markUploadedToServer(context: Context, photoPath: String, jobId: String) = updateByPhotoPath(context, photoPath) {
        it.copy(jobId = jobId, status = "uploaded_to_server", error = null, queuedInUploadQueue = false)
    }

    fun markSent(context: Context, photoPath: String) = updateByPhotoPath(context, photoPath) {
        it.copy(status = "sent", sentAt = Instant.now().toString(), error = null, queuedInUploadQueue = false)
    }

    fun markRetry(context: Context, photoPath: String, error: String? = null) = updateByPhotoPath(context, photoPath) {
        it.copy(status = "retrying", error = error, queuedInUploadQueue = true)
    }

    fun markError(context: Context, photoPath: String, error: String? = null) = updateByPhotoPath(context, photoPath) {
        it.copy(status = "error", error = error, queuedInUploadQueue = false)
    }

    fun removeByPhotoPath(context: Context, photoPath: String) {
        val dao = PilotDatabase.get(context).photoRecordDao()
        val item = dao.getByPhotoPath(photoPath) ?: return
        item.thumbnailPath?.let { File(it).delete() }
        dao.deleteByPhotoPath(photoPath)
    }

    fun markChatDeleted(context: Context, jobId: String) {
        PilotDatabase.get(context).runInTransaction {
            val dao = PilotDatabase.get(context).photoRecordDao()
            for (item in dao.getAllByJobId(jobId)) {
                dao.update(item.copy(messageId = null, chatDeleted = true))
            }
        }
    }

    fun markServerNeedsReview(context: Context, jobId: String, error: String) {
        PilotDatabase.get(context).runInTransaction {
            val dao = PilotDatabase.get(context).photoRecordDao()
            for (item in dao.getAllByJobId(jobId)) {
                dao.update(item.copy(status = "needs_review", queuedInUploadQueue = false, error = error))
            }
        }
    }

    fun list(context: Context): List<Entry> {
        return PilotDatabase.get(context)
            .photoRecordDao()
            .getAllHistory()
            .map(::toEntry)
    }

    fun getByPhotoPath(context: Context, photoPath: String): Entry? {
        val entity = PilotDatabase.get(context).photoRecordDao().getByPhotoPath(photoPath) ?: return null
        return toEntry(entity)
    }

    fun syncStatuses(
        context: Context,
        jobs: List<Map<String, String?>>,
    ) {
        val dao = PilotDatabase.get(context).photoRecordDao()
        for (job in jobs) {
            val jobId = job["job_id"] ?: continue
            PilotDatabase.get(context).runInTransaction {
                for (item in dao.getAllByJobId(jobId)) {
                    val mappedStatus = when (job["status"]) {
                        "uploaded_to_server" -> "uploaded_to_server"
                        "sending_to_chat" -> "sending_to_chat"
                        "sent" -> "sent"
                        "delivery_unknown" -> "delivery_unknown"
                        "failed" -> if (job["delivery_outcome"] == "unknown") "delivery_unknown" else "error"
                        else -> item.status
                    }
                    val undeliveredPurchase = item.purchaseId != null && item.messageId.isNullOrBlank() &&
                        job["message_id"].isNullOrBlank() && !item.chatDeleted
                    val canRetryReport = (item.cleaningSession != null || undeliveredPurchase) &&
                        job["status"] == "failed" && job["delivery_outcome"] == "not_sent"
                    dao.update(item.copy(
                        jobId = if (canRetryReport) null else item.jobId,
                        status = mappedStatus,
                        sentAt = when {
                            mappedStatus == "sent" -> job["sent_at"] ?: item.sentAt ?: Instant.now().toString()
                            else -> job["sent_at"] ?: item.sentAt
                        },
                        error = job["error"],
                        messageId = job["message_id"] ?: item.messageId,
                        chatDeleted = item.chatDeleted || job["chat_deleted"] == "true",
                        queuedInUploadQueue = false,
                    ))
                }
            }
        }
    }

    fun formatTimestamp(iso: String?): String? {
        if (iso.isNullOrBlank()) return null
        return runCatching {
            DateTimeFormatter.ofPattern("dd.MM HH:mm")
                .format(Instant.parse(iso).atZone(ZoneId.systemDefault()))
        }.getOrNull()
    }

    fun migrateFromLegacyPrefsIfNeeded(context: Context) {
        val dao = PilotDatabase.get(context).photoRecordDao()
        val prefs = context.getSharedPreferences(AppPrefs.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("history_room_migrated", false)) return
        val historyRaw = prefs.getString(AppPrefs.KEY_HISTORY, "[]") ?: "[]"
        val queueRaw = prefs.getString(AppPrefs.KEY_QUEUE, "[]") ?: "[]"
        val queuedPaths = mutableSetOf<String>()
        val queueArray = JSONArray(queueRaw)
        for (index in 0 until queueArray.length()) {
            queueArray.optString(index)?.takeIf { it.isNotBlank() }?.let(queuedPaths::add)
        }

        val historyArray = JSONArray(historyRaw)
        PilotDatabase.get(context).runInTransaction {
        for (index in 0 until historyArray.length()) {
            val obj = historyArray.getJSONObject(index)
            val path = obj.getString("photo_path")
            if (dao.getByPhotoPath(path) != null) continue
            dao.insert(
                PhotoRecordEntity(
                    id = obj.getString("id"),
                    jobId = obj.optString("job_id").takeIf { it.isNotBlank() && it != "null" },
                    messageId = obj.optString("message_id").takeIf { it.isNotBlank() && it != "null" },
                    chatDeleted = obj.optBoolean("chat_deleted", false),
                    photoPath = path,
                    thumbnailPath = obj.optString("thumbnail_path").takeIf { it.isNotBlank() && it != "null" },
                    capturedAt = obj.getString("captured_at"),
                    sentAt = obj.optString("sent_at").takeIf { it.isNotBlank() && it != "null" },
                    status = obj.getString("status"),
                    error = obj.optString("error").takeIf { it.isNotBlank() && it != "null" },
                    queuedInUploadQueue = path in queuedPaths,
                )
            )
        }
        for (path in queuedPaths) {
            if (dao.getByPhotoPath(path) == null && File(path).exists()) {
                val id = UUID.randomUUID().toString()
                dao.insert(PhotoRecordEntity(id, null, null, false, path,
                    createThumbnail(context, path, id), Instant.ofEpochMilli(File(path).lastModified()).toString(),
                    null, "queued", null, true))
            }
        }
        }
        check(prefs.edit().putBoolean("history_room_migrated", true).commit())
    }

    private fun updateByPhotoPath(context: Context, photoPath: String, transform: (PhotoRecordEntity) -> PhotoRecordEntity) {
        PilotDatabase.get(context).runInTransaction {
        val dao = PilotDatabase.get(context).photoRecordDao()
        val item = dao.getByPhotoPath(photoPath) ?: return@runInTransaction
        dao.update(transform(item))
        }
    }

    private fun createThumbnail(context: Context, photoPath: String, id: String): String? {
        val source = File(photoPath)
        if (!source.exists()) return null

        val thumbDir = File(context.filesDir, "history_thumbs")
        if (!thumbDir.exists()) {
            thumbDir.mkdirs()
        }

        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(photoPath, opts)
        var sampleSize = 1
        while (opts.outWidth / sampleSize > THUMB_SIZE || opts.outHeight / sampleSize > THUMB_SIZE) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeFile(photoPath, decodeOpts) ?: return null
        val target = File(thumbDir, "$id.jpg")
        FileOutputStream(target).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }
        bitmap.recycle()
        return target.absolutePath
    }

    private fun toEntry(entity: PhotoRecordEntity): Entry {
        val captureAuthor = entity.photoContext?.let { raw -> runCatching {
            val data = JSONObject(raw)
            when (data.optString("selectionSource")) {
                "shared" -> "Совместная работа"
                "explicit_unknown" -> null
                else -> (data.opt("cookNameSnapshot") as? String)?.takeIf { it.isNotBlank() }
            }
        }.getOrNull() }
        return Entry(
            id = entity.id,
            jobId = entity.jobId,
            messageId = entity.messageId,
            chatDeleted = entity.chatDeleted,
            photoPath = entity.photoPath,
            thumbnailPath = entity.thumbnailPath,
            capturedAt = entity.capturedAt,
            sentAt = entity.sentAt,
            status = entity.status,
            error = entity.error,
            queuedInUploadQueue = entity.queuedInUploadQueue,
            photoContextAck = entity.photoContextAck,
            captureAuthor = captureAuthor,
            reportTitle = if (entity.reportDraft != null || entity.reportData != null) labHistoryTitle(entity, captureAuthor) else null,
            isPurchase = entity.purchaseId != null,
            cleaningSession = entity.cleaningSession,
            cleaningStep = entity.cleaningStep,
            purchaseId = entity.purchaseId,
            purchaseIndex = entity.purchaseIndex,
        )
    }
}
