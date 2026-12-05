package com.example.simplephotouploader

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity

class LabReportFormActivity : AppCompatActivity() {
    private var responsible: LabReportPerson? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = PilotDatabase.get(applicationContext).photoRecordDao()
        val row = intent.getStringExtra(REPORT_ID)?.let(dao::getById)
        val draft = row?.reportDraft?.takeIf { row.status == "awaiting_report" }
            ?.let { runCatching { LabReportDraft.read(it) }.getOrNull() }
        if (row == null || draft == null || draft.mode !in ReportPilotAccess.modes(this) || !ReportPilotAccess.owns(this, row)) {
            finish()
            return
        }

        val responsibleId = savedInstanceState?.getString(RESPONSIBLE_ID)
        responsible = draft.people.firstOrNull { it.id == responsibleId }

        val form = LabReportFormView(this, R.id.labReportForm, draft.mode.label)
        val fields = form.fields

        val waste = draft.mode == LabReportMode.WASTE
        val title = fields.addReportFormField(R.id.labReportTitle, "Продукт",
            120, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val amount = fields.addReportFormField(R.id.labReportAmount, "Количество, гр", 64,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
            hint = if (waste) "Например, 250 гр" else "Например, 6000 гр"
            setHintTextColor(getColor(R.color.photo_muted))
        }
        val reason = if (waste) {
            fields.addReportFormField(R.id.labReportDetail, "Причина списания", 300,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        } else null
        fields.addReportFormLabel("Ответственный", R.id.labReportResponsible)
        fields.addPhotoChoice(responsible?.name ?: "Выберите сотрудника") { button ->
            showResponsibleList(button, draft.people)
        }.apply {
            id = R.id.labReportResponsible
            minimumHeight = photoDp(60)
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_photo_dropdown, 0)
            compoundDrawablePadding = photoDp(10)
        }

        val error = TextView(this).apply {
            setTextColor(getColor(R.color.sushi_rose))
            textSize = 15f
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        form.footer.addView(error, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = photoDp(8) })
        val session = LabReportSession(applicationContext)
        fun returnToCamera() {
            if (!PhotoHistoryStore.discardLabReportDraft(applicationContext, row.id)) {
                error.text = "Отчёт уже сохранён или снимок недоступен"
                error.visibility = View.VISIBLE
                return
            }
            session.mode = draft.mode
            finish()
        }

        onBackPressedDispatcher.addCallback(this) { returnToCamera() }
        val proceed = reportFormAction("Отправить", primary = true) {
            if (draft.mode !in ReportPilotAccess.modes(this) || !ReportPilotAccess.owns(this, row)) {
                error.text = "Подключение для этого отчёта изменилось"
                error.visibility = View.VISIBLE
                return@reportFormAction
            }
            val result = runCatching {
                val person = requireNotNull(responsible) { "Выберите ответственного" }
                draft.complete(title.text.toString(), amount.text.toString(), reason?.text?.toString(), person)
            }
            val prepared = result.getOrNull()
            if (prepared != null && dao.completeLabReport(row.id, prepared) == 1) {
                session.returnToProduct()
                PhotoUploadWorker.enqueue(applicationContext)
                UploadCoordinator.kick(applicationContext)
                android.widget.Toast.makeText(this, R.string.lab_report_queued, android.widget.Toast.LENGTH_SHORT).show()
                finish()
            } else {
                error.text = result.exceptionOrNull()?.message ?: "Отчёт уже сохранён или снимок недоступен"
                error.visibility = View.VISIBLE
            }
        }.apply { id = R.id.labReportSubmit }
        val back = reportFormAction("Назад", primary = false, action = ::returnToCamera).apply {
            id = R.id.labReportBack
        }
        form.addActions(back, proceed)
        setContentView(form.root)
        if (savedInstanceState == null) fields.requestFocus()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(RESPONSIBLE_ID, responsible?.id)
    }

    private fun showResponsibleList(anchor: Button, people: List<LabReportPerson>) {
        val choices = reportColumn().apply { setPadding(photoDp(8), 0, photoDp(8), photoDp(7)) }
        val scroll = ScrollView(this).apply { addView(choices) }
        val popup = PopupWindow(scroll, anchor.width, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            elevation = photoDp(8).toFloat()
            isOutsideTouchable = true
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            setBackgroundDrawable(reportFormBackground(R.color.photo_line))
        }
        people.forEach { person ->
            choices.addPhotoChoice(person.name, selected = person == responsible) {
                responsible = person
                anchor.text = person.name
                popup.dismiss()
            }
        }
        val maxHeight = popup.getMaxAvailableHeight(anchor, photoDp(4), true)
        scroll.measure(
            View.MeasureSpec.makeMeasureSpec(anchor.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST)
        )
        popup.height = scroll.measuredHeight
        popup.showAsDropDown(anchor, 0, photoDp(4))
    }

    private fun reportColumn() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    companion object {
        private const val REPORT_ID = "lab_report_id"
        private const val RESPONSIBLE_ID = "lab_report_responsible_id"

        internal fun intent(context: Context, reportId: String) =
            Intent(context, LabReportFormActivity::class.java)
                .putExtra(REPORT_ID, reportId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
