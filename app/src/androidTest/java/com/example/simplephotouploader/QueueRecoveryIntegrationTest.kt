package com.example.simplephotouploader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import kotlinx.coroutines.*
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class QueueRecoveryIntegrationTest {
    @Test fun lostReplyAndConcurrentRetriesKeepOneIdentity() = recover(manual = true)

    @Test fun backgroundRetryRunsWithoutCameraOrManualIntervention() = recover(manual = false)

    private fun recover(manual: Boolean) {
        assumeTrue(BuildConfig.BUILD_TYPE == "localtest" && BuildConfig.FLAVOR == "clean")
        val app = ApplicationProvider.getApplicationContext<Context>()
        val work = WorkManager.getInstance(app)
        val prefs = app.getSharedPreferences(AppPrefs.PREFS, Context.MODE_PRIVATE)
        val oldBackend = prefs.getString(AppPrefs.KEY_BACKEND_URL, null)
        val oldDevice = prefs.getString(AppPrefs.KEY_DEVICE_UUID, null)
        val dao = PilotDatabase.get(app).photoRecordDao()
        val receipts = CopyOnWriteArrayList<String>()
        val file = File.createTempFile("retry-test", ".jpg", app.cacheDir)
        try {
            MockWebServer().use { server ->
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        if (request.method == "POST") {
                            receipts.add(request.body.readUtf8())
                            if (receipts.size == 1) return MockResponse().setResponseCode(503)
                            return MockResponse().setResponseCode(202)
                                .setBody("""{"job":{"job_id":"stable"}}""")
                        }
                        return MockResponse().setBody("""{"job_id":"stable","status":"sent","message_id":"test"}""")
                    }
                }
                server.start(InetAddress.getByName("127.0.0.1"), 18433)
                prefs.edit().putString(AppPrefs.KEY_DEVICE_UUID, "queue-test")
                    .putString(AppPrefs.KEY_BACKEND_URL, "http://127.0.0.1:18433").commit()
                assertEquals(0, dao.queuedCount())
                file.writeBytes(byteArrayOf(1, 2, 3))
                val id = PhotoHistoryStore.addQueued(app, file.absolutePath)
                runBlocking {
                    UploadCoordinator.process(app)
                    assertTrue(dao.getById(id)!!.queuedInUploadQueue)
                    assertTrue(file.exists())
                    repeat(4) { UploadCoordinator.process(app) }
                    assertEquals(1, receipts.size)
                    if (manual) {
                        List(3) { async(Dispatchers.IO) { UploadCoordinator.process(app, file.absolutePath) } }.awaitAll()
                    } else {
                        withTimeout(75_000) {
                            while (dao.getById(id)!!.queuedInUploadQueue) delay(250)
                        }
                    }
                    UploadCoordinator.process(app)
                }
                assertEquals(2, receipts.size)
                assertTrue(receipts.all { it.contains(id) && it.contains("queue-test") })
                assertEquals("stable", dao.getById(id)!!.jobId)
                assertFalse(dao.getById(id)!!.queuedInUploadQueue)
            }
        } finally {
            work.cancelAllWork().result.get()
            dao.deleteByPhotoPath(file.absolutePath)
            file.delete()
            prefs.edit().putString(AppPrefs.KEY_BACKEND_URL, oldBackend)
                .putString(AppPrefs.KEY_DEVICE_UUID, oldDevice).commit()
        }
    }
}
