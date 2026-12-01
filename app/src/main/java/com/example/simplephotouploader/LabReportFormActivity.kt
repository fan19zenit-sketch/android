package com.example.simplephotouploader

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat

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

        val root = LinearLayout(this).apply {
            id = R.id.labReportForm
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.photo_background))
        }
        val columnWidth = if (resources.configuration.screenWidthDp > 600) photoDp(600) else -1
        val fields = reportColumn().apply {
            setPadding(photoDp(20), photoDp(24), photoDp(20), photoDp(20))
            isFocusableInTouchMode = true
        }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            addView(FrameLayout(this@LabReportFormActivity).apply {
                addView(fields, FrameLayout.LayoutParams(columnWidth, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
            }, FrameLayout.LayoutParams(-1, -2))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        fields.addView(TextView(this).apply {
            text = draft.mode.label
            setTextColor(getColor(R.color.photo_text))
            textSize = 34f
            sushiFont(R.attr.sushiHeadingFont)
            ViewCompat.setAccessibilityHeading(this, true)
        })

        val waste = draft.mode == LabReportMode.WASTE
        val title = fields.addField(R.id.labReportTitle, "Продукт",
            120, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val amount = fields.addField(R.id.labReportAmount, "Количество, гр", 64,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
            hint = if (waste) "Например, 250 гр" else "Например, 6000 гр"
            setHintTextColor(getColor(R.color.photo_muted))
        }
        val reason = if (waste) {
            fields.addField(R.id.labReportDetail, "Причина списания", 300,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        } else null
        fields.addLabel("Ответственный", R.id.labReportResponsible)
        fields.addPhotoChoice(responsible?.name ?: "Выберите сотрудника") { button ->
            showResponsibleList(button, draft.people)
        }.apply {
            id = R.id.labReportResponsible
            minimumHeight = photoDp(60)
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_photo_dropdown, 0)
            compoundDrawablePadding = photoDp(10)
        }

        val footer = reportColumn().apply {
            setPadding(photoDp(20), photoDp(12), photoDp(20), photoDp(16))
        }
        val error = TextView(this).apply {
            setTextColor(getColor(R.color.sushi_rose))
            textSize = 15f
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        footer.addView(error, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = photoDp(8) })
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

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(reportAction("Назад", primary = false, action = ::returnToCamera)
            .apply { id = R.id.labReportBack }, LinearLayout.LayoutParams(0, -2, 1f))
        onBackPressedDispatcher.addCallback(this) { returnToCamera() }
        actions.addView(reportAction("Отправить", primary = true) {
            if (draft.mode !in ReportPilotAccess.modes(this) || !ReportPilotAccess.owns(this, row)) {
                error.text = "Подключение для этого отчёта изменилось"
                error.visibility = View.VISIBLE
                return@reportAction
            }
            val result = runCatching {
                val person = requireNotNull(responsible) { "Выберите ответственного" }
                draft.complete(title.text.toString(), amount.text.toString(), reason?.text?.toString(), person)
            }
            val prepared = result.getOrNull()
            if (prepared != null && dao.completeLabReport(row.id, prepared) == 1) {
                session.submitted(row.id)
                PhotoUploadWorker.enqueue(applicationContext)
                UploadCoordinator.kick(applicationContext)
                finish()
            } else {
                error.text = result.exceptionOrNull()?.message ?: "Отчёт уже сохранён или снимок недоступен"
                error.visibility = View.VISIBLE
            }
        }.apply { id = R.id.labReportSubmit }, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginStart = photoDp(8)
        })
        footer.addView(actions, LinearLayout.LayoutParams(-1, -2))
        root.addView(FrameLayout(this).apply {
            setBackgroundColor(getColor(R.color.photo_panel))
            addView(footer, FrameLayout.LayoutParams(columnWidth, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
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
            setBackgroundDrawable(fieldBackground(R.color.photo_line))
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

    private fun LinearLayout.addLabel(label: String, fieldId: Int) {
        addView(TextView(context).apply {
            text = label
            labelFor = fieldId
            textSize = 16f
            sushiFont(R.attr.sushiLabelFont)
            setTextColor(context.getColor(R.color.photo_text))
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = context.photoDp(18)
            bottomMargin = context.photoDp(7)
        })
    }

    private fun LinearLayout.addField(fieldId: Int, label: String, limit: Int, input: Int): EditText {
        addLabel(label, fieldId)
        val box = EditText(context).apply {
            id = fieldId
            val multiline = input and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
            if (!multiline) setSingleLine(true)
            inputType = input
            if (multiline) {
                minLines = 3
                maxLines = 5
            }
            gravity = Gravity.START or if (multiline) Gravity.TOP else Gravity.CENTER_VERTICAL
            filters = arrayOf(InputFilter.LengthFilter(limit))
            textSize = 19f
            minimumHeight = context.photoDp(60)
            setTextColor(context.getColor(R.color.photo_text))
            backgroundTintList = null
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), fieldBackground(R.color.sushi_pink))
                addState(intArrayOf(), fieldBackground(R.color.photo_line))
            }
            setPadding(context.photoDp(14), context.photoDp(12), context.photoDp(14), context.photoDp(12))
        }
        addView(box, LinearLayout.LayoutParams(-1, -2))
        return box
    }

    private fun fieldBackground(border: Int) = GradientDrawable().apply {
        cornerRadius = photoDp(14).toFloat()
        setColor(getColor(R.color.photo_panel))
        setStroke(photoDp(1), getColor(border))
    }

    private fun reportAction(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 17f
        stylePhotoButton(primary)
        if (!primary) {
            background = RippleDrawable(ColorStateList.valueOf(0x28F975B1), fieldBackground(R.color.photo_action_outline), null)
        }
        minimumHeight = photoDp(56)
        setOnClickListener { action() }
    }

    companion object {
        private const val REPORT_ID = "lab_report_id"
        private const val RESPONSIBLE_ID = "lab_report_responsible_id"

        internal fun intent(context: Context, reportId: String) =
            Intent(context, LabReportFormActivity::class.java)
                .putExtra(REPORT_ID, reportId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
