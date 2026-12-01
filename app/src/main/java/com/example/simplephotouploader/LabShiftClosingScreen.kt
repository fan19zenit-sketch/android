package com.example.simplephotouploader

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.updateLayoutParams

/** Renders the closing flow inside the live camera. Report persistence belongs to LabReportSession. */
internal class LabShiftClosingScreen(private val activity: Activity) {
    private var cleaningReviewDone = false
    private var awaitingDelivery = false
    private var needsAttention = false

    private fun <T : View> findViewById(id: Int): T = activity.findViewById(id)

    private fun getString(id: Int, vararg args: Any): String = activity.getString(id, *args)

    fun confirmEntry(onConfirm: () -> Unit) {
        val body = LayoutInflater.from(activity).inflate(R.layout.lab_cleaning_entry_sheet, null)
        body.minimumHeight = activity.resources.displayMetrics.heightPixels / 2
        body.findViewById<View>(R.id.labCleaningEntryContent).updateLayoutParams<FrameLayout.LayoutParams> {
            val screenWidth = activity.resources.configuration.screenWidthDp
            width = activity.photoDp(minOf(420, screenWidth - 48))
        }
        body.findViewById<TextView>(R.id.labCleaningEntryTitle).apply {
            setText(R.string.lab_cleaning_entry_title)
            ViewCompat.setAccessibilityHeading(this, true)
        }
        val dialog = AlertDialog.Builder(activity).setView(body).create()
        body.findViewById<Button>(R.id.labCleaningEntryCancel).apply {
            stylePhotoButton()
            minimumHeight = activity.photoDp(54)
            setOnClickListener { dialog.cancel() }
        }
        body.findViewById<Button>(R.id.labCleaningEntryConfirm).apply {
            setText(R.string.lab_cleaning_entry_start)
            stylePhotoButton(primary = true)
            minimumHeight = activity.photoDp(54)
            setOnClickListener {
                dialog.dismiss()
                onConfirm()
            }
        }
        dialog.showPhotoSheet()
    }

    fun onReminderStart(onStart: () -> Unit) {
        findViewById<Button>(R.id.labCleaningReminderStart).apply {
            stylePhotoButton(primary = true)
            minimumHeight = activity.photoDp(54)
            setOnClickListener { onStart() }
        }
    }

    fun render(active: Boolean, reminder: Boolean, cleaning: LabReportSession.Cleaning?, status: CharSequence?) {
        findViewById<View>(R.id.labCleaningReminder).visibility = if (reminder) View.VISIBLE else View.GONE
        findViewById<View>(R.id.previewView).importantForAccessibility = if (reminder)
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        val prompt = findViewById<View>(R.id.labCleaningPrompt)
        cleaningReviewDone = active && cleaning?.readyToFinish == true
        awaitingDelivery = active && cleaning?.awaitingDelivery == true
        needsAttention = active && cleaning?.needsAttention == true
        findViewById<View>(R.id.labCleaningControls).visibility = if (active && !reminder) View.VISIBLE else View.GONE
        renderStatus(status)
        if (!active || reminder) {
            prompt.visibility = View.GONE
            return
        }
        val step = (cleaning?.step ?: 0).coerceAtMost(LabCleaningChecklist.items.lastIndex)
        val total = LabCleaningChecklist.items.size
        findViewById<TextView>(R.id.labCleaningProgress).text = if (awaitingDelivery)
            getString(R.string.lab_cleaning_delivered, cleaning?.delivered ?: 0, total)
        else getString(R.string.lab_cleaning_step_number, step + 1, total)
        findViewById<View>(R.id.labCleaningCapture).visibility =
            if (cleaningReviewDone || awaitingDelivery) View.INVISIBLE else View.VISIBLE
        findViewById<View>(R.id.labCleaningRetry).visibility =
            if (needsAttention) View.VISIBLE else View.GONE
        findViewById<View>(R.id.labCleaningFinish).visibility = if (cleaningReviewDone) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.labCleaningItem).text = if (awaitingDelivery)
            getString(R.string.lab_cleaning_waiting_title) else LabCleaningChecklist.items[step]
        findViewById<TextView>(R.id.labCleaningHint).apply {
            val hint = LabCleaningChecklist.hint(step).takeUnless { awaitingDelivery }
            text = hint
            visibility = if (hint == null) View.GONE else View.VISIBLE
        }
        prompt.visibility = View.VISIBLE
    }

    fun renderStatus(status: CharSequence?) {
        val label = findViewById<TextView>(R.id.labCleaningStatus) ?: return
        val captureMessages = listOf(R.string.camera_capturing, R.string.camera_unavailable, R.string.camera_save_error,
            R.string.camera_late_capture, R.string.status_error, R.string.lab_cleaning_save_error)
        val message = when {
            awaitingDelivery && needsAttention -> getString(R.string.lab_cleaning_retry_message)
            awaitingDelivery -> getString(R.string.lab_cleaning_waiting_message)
            cleaningReviewDone -> getString(R.string.lab_cleaning_review_done)
            captureMessages.any { getString(it) == status?.toString() } -> status
            else -> null
        }
        label.text = message
        label.visibility = if (message == null) View.GONE else View.VISIBLE
    }
}
