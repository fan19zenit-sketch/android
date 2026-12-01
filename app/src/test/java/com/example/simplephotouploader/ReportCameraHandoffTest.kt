package com.example.simplephotouploader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportCameraHandoffTest {
    @Test fun queuedAndTemporaryFailuresWaitForServer() {
        for (status in listOf("queued", "sending", "retrying")) {
            assertEquals(ReportCameraHandoff.WAITING_FOR_SERVER, ReportCameraHandoff.forRecord(status, null))
        }
    }

    @Test fun confirmedServerJobDoesNotWaitForMax() {
        for (status in listOf("uploaded_to_server", "sending_to_chat", "sent", "delivery_unknown")) {
            assertEquals(ReportCameraHandoff.SERVER_SAVED, ReportCameraHandoff.forRecord(status, "stable-job"))
        }
    }

    @Test fun terminalLocalFailuresAndMissingRowsDoNotLockTheCamera() {
        for (status in listOf("needs_review", "error", null)) {
            assertEquals(ReportCameraHandoff.RETURN_TO_PRODUCT, ReportCameraHandoff.forRecord(status, null))
        }
    }
}
