package com.example.simplephotouploader

import android.app.Activity
import android.view.View
import android.widget.Button
import android.widget.TextView

/** Renders the closing flow inside the live camera. Report persistence belongs to LabReportSession. */
internal class LabShiftClosingScreen(private val activity: Activity) {
    private var cleaningReviewDone = false
    private var awaitingDelivery = false
    private var needsAttention = false

    private fun <T : View> findViewById(id: Int): T = activity.findViewById(id)

    private fun getString(id: Int, vararg args: Any): String = activity.getString(id, *args)

    fun confirmEntry(onConfirm: () -> Unit) {
        activity.createPhotoConfirmation(R.string.lab_cleaning_entry_title, onConfirm).showCenteredPhotoDialog()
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
        val step = (cleaning?.step ?: 0).coerceAtMost(LabCleaningChecklist.totalCount - 1)
        val optional = LabCleaningChecklist.isOptional(step)
        val canSkip = cleaning?.canSkip == true
        findViewById<TextView>(R.id.labCleaningProgress).apply {
            visibility = if (cleaningReviewDone) View.GONE else View.VISIBLE
            text = when {
                awaitingDelivery -> getString(R.string.lab_cleaning_delivered,
                    cleaning?.delivered ?: 0, cleaning?.expectedPhotos ?: LabCleaningChecklist.mandatoryCount)
                optional -> getString(R.string.lab_cleaning_optional_title)
                else -> getString(R.string.lab_cleaning_step_number, step + 1, LabCleaningChecklist.mandatoryCount)
            }
        }
        findViewById<View>(R.id.labCleaningCapture).visibility =
            if (cleaningReviewDone || awaitingDelivery) View.INVISIBLE else View.VISIBLE
        findViewById<View>(R.id.labCleaningSkip).visibility = if (canSkip) View.VISIBLE else View.GONE
        findViewById<View>(R.id.labCleaningRetry).visibility =
            if (needsAttention && !canSkip) View.VISIBLE else View.GONE
        findViewById<View>(R.id.labCleaningFinish).visibility = if (cleaningReviewDone) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.labCleaningItem).text = when {
            awaitingDelivery -> getString(R.string.lab_cleaning_waiting_title)
            cleaningReviewDone -> getString(R.string.lab_cleaning_review_title)
            else -> LabCleaningChecklist.title(step)
        }
        findViewById<TextView>(R.id.labCleaningHint).apply {
            val hint = LabCleaningChecklist.hint(step).takeUnless { awaitingDelivery || cleaningReviewDone }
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
