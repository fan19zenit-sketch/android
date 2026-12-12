package com.example.simplephotouploader

import org.junit.Assert.*
import org.junit.Test

class UploadRecoveryTest {
    @Test fun delayedWorkerAndCameraShareOneRetryDeadline() {
        val gate = UploadRecovery()
        assertTrue(gate.ready(500))
        gate.defer(500, 30)
        for (now in 500L until 30500L step 137) {
            assertFalse(gate.ready(now))
            assertTrue(now + gate.remainingSeconds(now) * 1000 in 30500L..31499L)
        }
        assertEquals(1L, gate.remainingSeconds(30499))
        assertTrue(gate.ready(30500))
    }

    @Test fun newFailureAndManualSuccessResetTheDeadline() {
        val gate = UploadRecovery()
        gate.defer(1_000L, 300)
        assertFalse(gate.ready(31_000))
        gate.clear()
        assertTrue(gate.ready(31_001))
        gate.defer(32_000L, 30)
        assertTrue(gate.ready(62_000))
    }

    @Test fun oneCameraAndSeveralDiagnosticWakeupsNeverMultiplyAttempts() {
        val gate = UploadRecovery()
        val accepted = mutableSetOf<Int>()
        var attempts = 0
        for (second in 0..600) {
            repeat(4) {
                if (accepted.size == 8 || !gate.ready(second * 1000L)) return@repeat
                attempts++
                if (second < 120) {
                    gate.defer(second * 1000L, 30)
                } else {
                    gate.clear()
                    assertTrue(accepted.add(accepted.size))
                }
            }
        }
        assertEquals(4 + 8, attempts)
        assertEquals(8, accepted.size)
    }
}
