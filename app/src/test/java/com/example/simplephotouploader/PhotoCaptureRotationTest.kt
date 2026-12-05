package com.example.simplephotouploader

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoCaptureRotationTest {
    @Test fun reportsFollowTheViewfinderInsteadOfThePhoneTilt() {
        for (mode in LabReportMode.entries - LabReportMode.PRODUCT) {
            assertEquals(Surface.ROTATION_0, photoCaptureRotation(mode, Surface.ROTATION_0, Surface.ROTATION_90))
            assertEquals(Surface.ROTATION_270, photoCaptureRotation(mode, Surface.ROTATION_270, Surface.ROTATION_0))
        }
    }

    @Test fun productKeepsDeliberateRotationAndFallsBackToDisplayWhenFlat() {
        val product = LabReportMode.PRODUCT
        assertEquals(Surface.ROTATION_90, photoCaptureRotation(product, Surface.ROTATION_0, Surface.ROTATION_90))
        assertEquals(Surface.ROTATION_270, photoCaptureRotation(product, Surface.ROTATION_270, null))
        assertEquals(Surface.ROTATION_0, photoCaptureRotation(product, null, null))
    }
}
