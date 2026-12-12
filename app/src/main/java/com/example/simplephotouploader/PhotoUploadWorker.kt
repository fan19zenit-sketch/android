package com.example.simplephotouploader

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class PhotoUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        private const val UNIQUE_WORK_NAME = "photo-upload-queue"
        fun enqueue(context: Context): Operation {
            val request = OneTimeWorkRequestBuilder<PhotoUploadWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build()
            // Preserve a capture arriving while the previous worker finishes.
            return WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = "photo_upload_channel"
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(channel,
                applicationContext.getString(R.string.notification_channel_name), NotificationManager.IMPORTANCE_LOW))
        }
        return ForegroundInfo(1001, NotificationCompat.Builder(applicationContext, channel)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(applicationContext.getString(R.string.notification_title))
            .setContentText(applicationContext.getString(R.string.status_sending))
            .setOngoing(true).build())
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            UploadCoordinator.process(applicationContext)
            Result.success()
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            RemoteSupport.event(applicationContext, "queue_processing_error")
            Result.retry()
        }
    }
}

object UploadCoordinator {
    private val mutex = Mutex()
    private val recovery = UploadRecovery()
    private val kicked = java.util.concurrent.atomic.AtomicBoolean(false)

    fun kick(context: Context) {
        if (!kicked.compareAndSet(false, true)) return
        App.ioScope.launch {
            try { process(context.applicationContext) }
            catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (error: Exception) { RemoteSupport.event(context.applicationContext, "queue_processing_error") }
            finally { kicked.set(false) }
        }
    }

    suspend fun process(context: Context, onlyPath: String? = null) = withContext(Dispatchers.IO) {
        mutex.withLock { drain(context.applicationContext, onlyPath) }
    }

    private suspend fun drain(applicationContext: Context, onlyPath: String?) {
        val prefs = applicationContext.getSharedPreferences(AppPrefs.PREFS, Context.MODE_PRIVATE)
        val backend = prefs.getString(AppPrefs.KEY_BACKEND_URL, AppPrefs.DEFAULT_BACKEND_URL).orEmpty().trimEnd('/')
        val deviceId = prefs.getString(AppPrefs.KEY_DEVICE_UUID, "").orEmpty()
        if (backend.isBlank() || deviceId.isBlank()) return
        val dao = PilotDatabase.get(applicationContext).photoRecordDao()
        if (RemoteSupport.settings(applicationContext).uploadsPaused) {
            updateStatus(applicationContext, R.string.support_paused)
            if (dao.queuedCount() > 0) QueueRetryWorker.schedule(applicationContext, false).result.get()
            return
        }
        val startedAt = SystemClock.elapsedRealtime()
        if (BuildConfig.FLAVOR == "clean" && onlyPath == null && !recovery.ready(startedAt)) {
            // A diagnostic heartbeat can run an extra worker before the durable retry.
            if (dao.queuedCount() > 0) {
                QueueRetryWorker.schedule(applicationContext, false, recovery.remainingSeconds(startedAt)).result.get()
            }
            return
        }
        val records = dao.getQueuedRecords().filter { onlyPath == null || it.photoPath == onlyPath }
        var acknowledged = false
        for (queued in records) {
            kotlin.coroutines.coroutineContext.ensureActive()
            if (RemoteSupport.settings(applicationContext).uploadsPaused) break
            if (SystemClock.elapsedRealtime() - startedAt > 180_000) break
            val item = dao.getByPhotoPath(queued.photoPath) ?: continue
            if (!UploadPolicy.mayUpload(item.jobId, item.status, item.chatDeleted)) {
                dao.setQueuedState(item.photoPath, false)
                continue
            }
            if (UploadPolicy.needsDateApproval(item.capturedAt, item.manualRetryApproved)) {
                dao.update(item.copy(status = "needs_review", queuedInUploadQueue = false,
                    error = applicationContext.getString(R.string.history_older_photo)))
                continue
            }
            val file = File(item.photoPath)
            if (!file.exists()) {
                PhotoHistoryStore.markError(applicationContext, item.photoPath,
                    applicationContext.getString(R.string.history_file_missing))
                continue
            }
            if (!PhotoRouteGuard.sameDeviceAndBackend(item, deviceId, backend)) {
                dao.update(item.copy(status = "needs_review", queuedInUploadQueue = false,
                    error = applicationContext.getString(R.string.history_binding_changed)))
                continue
            }
            // An explicit retry of an interrupted local preparation uses the same original and UUID.
            if (file.name.startsWith(CaptureJpeg.PREFIX)) {
                try { CaptureJpeg.prepare(file, recovered = item.manualRetryApproved) } catch (error: Exception) {
                    PhotoHistoryStore.markError(applicationContext, item.photoPath, applicationContext.getString(R.string.camera_save_error))
                    RemoteSupport.event(applicationContext, "jpeg_prepare_error")
                    continue
                }
            }
            PhotoHistoryStore.markSending(applicationContext, item.photoPath)
            updateStatus(applicationContext, R.string.status_sending)
            val body = PhotoUploadMultipart.build(deviceId, item.id, file, item.photoContext, item.reportData)
            try {
                if (item.photoContext != null) {
                    val client = CookWorkflowClient(backend)
                    if (client.capabilities(deviceId)?.supportsAttributedCapture != true) {
                        throw IOException("Waiting for a server that supports photo attribution")
                    }
                    if (!PhotoRouteGuard.sameBinding(item, client.initializeBinding(deviceId))) {
                        dao.update(item.copy(status = "needs_review", queuedInUploadQueue = false,
                            error = applicationContext.getString(R.string.history_binding_changed)))
                        continue
                    }
                }
                val endpoint = when {
                    item.reportData != null -> "cook-v2/report-upload"
                    item.photoContext != null -> "cook-v2/upload"
                    else -> "upload-v2"
                }
                PhotoApi.execute(Request.Builder().url("$backend/$endpoint").post(body).build()).use { response ->
                        if (response.code == 202) {
                            val payload = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                            val job = payload?.optJSONObject("job")
                            val jobId = job?.optString("job_id").orEmpty()
                            if (jobId.isBlank() || jobId == "null") throw IOException("Missing server acknowledgement")
                            if (item.reportData != null && (payload?.optBoolean("photoReportStored") != true ||
                                    payload.optString("clientUploadId") != item.id)) {
                                throw IOException("Missing report acknowledgement")
                            }
                            // Commit acknowledgement before cleanup or scheduling other work.
                            dao.acknowledgeUpload(item.photoPath, jobId)
                            acknowledged = true
                            recovery.clear()
                            item.photoContext?.let { context ->
                                val resolution = PhotoContextAcknowledgement.resolution(payload, item.id)
                                if (resolution == null || dao.acknowledgePhotoContext(item.id, context, resolution) != 1) {
                                    PhotoContextSyncWorker.enqueue(applicationContext)
                                }
                            }
                            RemoteSupport.event(applicationContext, "upload_acknowledged")
                            updateStatus(applicationContext, R.string.status_server_received)
                            UploadStatusSyncWorker.enqueue(applicationContext)
                        } else if (UploadPolicy.retryableHttp(response.code) || (item.photoContext != null && response.code == 404)) {
                            RemoteSupport.event(applicationContext, "upload_http_${response.code}")
                            throw IOException("HTTP ${response.code}")
                        } else {
                            RemoteSupport.event(applicationContext, "upload_http_${response.code}")
                            PhotoHistoryStore.markError(applicationContext, item.photoPath,
                                applicationContext.getString(R.string.history_http_error, response.code))
                        }
                    }
            } catch (error: IOException) {
                if (!error.message.orEmpty().startsWith("HTTP ")) {
                    RemoteSupport.event(applicationContext, if (error is java.net.SocketTimeoutException)
                        "upload_timeout" else "upload_connection_error")
                }
                PhotoHistoryStore.markRetry(applicationContext, item.photoPath, error.message)
                updateStatus(applicationContext, R.string.status_retrying)
                val delay = RemoteSupport.settings(applicationContext).retrySeconds
                recovery.defer(SystemClock.elapsedRealtime(), delay)
                QueueRetryWorker.schedule(applicationContext, false, delay).result.get()
                RemoteSupport.check(applicationContext, force = true)
                RemoteSupport.checkImmediately(applicationContext)
                // One network failure is sufficient; do not multiply timeouts by the queue size.
                return
            }
        }
        if (dao.queuedCount() > 0) {
            QueueRetryWorker.schedule(applicationContext, false).result.get()
        } else if (BuildConfig.FLAVOR == "clean" && acknowledged) {
            RemoteSupport.queueDrained(applicationContext)
        }
    }

    private fun updateStatus(applicationContext: Context, resource: Int) {
        applicationContext.getSharedPreferences(AppPrefs.PREFS, Context.MODE_PRIVATE).edit()
            .putString(AppPrefs.KEY_LAST_STATUS, applicationContext.getString(resource)).apply()
    }
}
