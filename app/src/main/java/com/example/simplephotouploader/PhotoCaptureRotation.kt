package com.example.simplephotouploader

import android.view.Surface

internal fun photoCaptureRotation(mode: LabReportMode, display: Int?, sensed: Int?): Int {
    // For documents and checklists, the framing the employee sees is the reference.
    // Pointing the camera straight down can make the physical rotation ambiguous.
    return sensed.takeIf { mode == LabReportMode.PRODUCT } ?: display ?: Surface.ROTATION_0
}
