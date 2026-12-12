package com.example.simplephotouploader

import android.app.Dialog
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.ListPopupWindow
import androidx.core.view.ViewCompat
import androidx.core.widget.doAfterTextChanged

internal class LabPurchaseScreen(private val activity: MainActivity) {
    private val controls: View get() = activity.findViewById(R.id.labPurchaseControls)
    private val panel: View get() = activity.findViewById(R.id.labPurchasePanel)
    private val prompt: TextView get() = activity.findViewById(R.id.labPurchasePrompt)
    private val progress: TextView get() = activity.findViewById(R.id.labPurchaseProgress)
    private val status: TextView get() = activity.findViewById(R.id.labPurchaseStatus)
    private val photoHint: TextView get() = activity.findViewById(R.id.labPurchasePhotoHint)
    private val shutter: View get() = activity.findViewById(R.id.labPurchaseCapture)
    private val submit: Button get() = activity.findViewById(R.id.labPurchaseSubmit)
    private val exit: Button get() = activity.findViewById(R.id.labPurchaseExit)
    private var draft: LabPurchaseDraft? = null
    private var captureReady = false
    private var captureBusy = false
    private var dialog: Dialog? = null
    private var setupInput: SetupInput? = null
    private var restoreSetupOnResume = false

    private data class SetupInput(
        val shiftKey: String,
        val amount: String = "",
        val count: String = "",
        val goods: String = "",
        val responsibleId: String? = null,
    )

    private val captureMessages = setOf(R.string.camera_capturing, R.string.camera_unavailable,
        R.string.camera_save_error, R.string.camera_late_capture, R.string.status_error)

    fun bind(onCapture: () -> Unit, onSubmit: () -> Unit, onExit: () -> Unit) {
        ViewCompat.setAccessibilityHeading(prompt, true)
        shutter.setOnClickListener { onCapture() }
        submit.setOnClickListener { onSubmit() }
        exit.setOnClickListener { onExit() }
        exit.stylePhotoButton()
        submit.stylePhotoButton(primary = true)
    }

    fun canCapture(current: LabPurchaseDraft): Boolean =
        current.id == draft?.id && current.nextIndex == draft?.nextIndex && current.canCapture

    fun render(current: LabPurchaseDraft?, cameraStatus: CharSequence?) {
        if (current != null) setupInput = null
        draft = current
        panel.visibility = if (current == null) View.GONE else View.VISIBLE
        controls.visibility = panel.visibility
        if (current == null) return
        applyStep()
        renderStatus(cameraStatus)
    }

    private fun applyStep() {
        val current = draft ?: return
        val total = current.itemCount
        val needsReceipt = current.nextIndex == 0
        val isItem = !needsReceipt && !current.canSubmit
        progress.text = if (isItem) activity.getString(R.string.lab_purchase_item_progress,
            current.nextIndex, total) else ""
        progress.visibility = if (isItem) View.VISIBLE else View.GONE
        prompt.setText(when {
            needsReceipt -> R.string.lab_purchase_receipt
            current.canSubmit -> R.string.lab_purchase_complete
            else -> R.string.lab_purchase_item_plain
        })
        photoHint.visibility = if (isItem) View.VISIBLE else View.GONE
        shutter.visibility = if (needsReceipt || isItem) View.VISIBLE else View.GONE
        submit.visibility = if (current.canSubmit) View.VISIBLE else View.GONE
        setReady(captureReady, captureBusy)
    }

    fun setReady(ready: Boolean, busy: Boolean) {
        captureReady = ready
        captureBusy = busy
        val current = draft
        shutter.isEnabled = ready && !busy && current?.canCapture == true
        exit.isEnabled = !busy
        submit.isEnabled = !busy
    }

    fun renderStatus(cameraStatus: CharSequence?) {
        val message = cameraStatus?.takeIf { value ->
            draft != null && captureMessages.any { activity.getText(it).toString() == value.toString() }
        }
        status.text = message
        status.visibility = if (message == null) View.GONE else View.VISIBLE
    }

    fun confirmStart(onStart: () -> Unit) {
        if (dialog?.isShowing == true) return
        val confirmation = activity.createPhotoConfirmation(R.string.lab_purchase_start_prompt, onStart)
        dialog = confirmation
        confirmation.setOnDismissListener { if (dialog === confirmation) dialog = null }
        confirmation.showCenteredPhotoDialog()
    }

    fun chooseSetup(
        shiftKey: String,
        people: List<LabReportPerson>,
        labels: List<String>,
        onAccept: (amount: String, count: Int, goods: String, responsible: LabReportPerson, complete: (Boolean) -> Unit) -> Unit,
    ) {
        if (dialog?.isShowing == true || people.isEmpty()) return
        require(people.size == labels.size)
        val initial = setupInput?.takeIf { it.shiftKey == shiftKey } ?: SetupInput(shiftKey)
        var selected = people.indexOfFirst { it.id == initial.responsibleId }
        setupInput = initial.copy(responsibleId = people.getOrNull(selected)?.id)

        val form = Dialog(activity, R.style.Theme_SimplePhotoUploader_LabFullScreenForm)
        val content = LabReportFormView(form.context, R.id.labPurchaseSetupForm,
            activity.getText(R.string.lab_purchase_setup_title), titleSizeSp = 28f)
        val fields = content.fields
        val goods = fields.addReportFormField(R.id.labPurchaseGoodsInput,
            activity.getText(R.string.lab_purchase_setup_goods), MAX_PURCHASE_GOODS_LENGTH,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply {
            minLines = 2
            maxLines = 4
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
            nextFocusForwardId = R.id.labPurchaseAmountInput
            hint = SpannableString(activity.getText(R.string.lab_purchase_goods_hint)).apply {
                setSpan(RelativeSizeSpan(14f / REPORT_FORM_INPUT_TEXT_SIZE), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            setHintTextColor(activity.getColor(R.color.photo_muted))
            setText(initial.goods)
            doAfterTextChanged { setupInput = setupInput?.copy(goods = it.toString()) }
        }
        val amount = fields.addReportFormField(R.id.labPurchaseAmountInput,
            activity.getText(R.string.lab_purchase_setup_amount), null, InputType.TYPE_CLASS_TEXT).apply {
            if (BuildConfig.FLAVOR == "clean") sushiFont(R.attr.sushiNumberFont)
            // Keep pasted comma and dot values intact while requesting a decimal keyboard.
            setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            nextFocusForwardId = R.id.labPurchaseCountInput
            setText(initial.amount)
            doAfterTextChanged { setupInput = setupInput?.copy(amount = it.toString()) }
        }
        val count = fields.addReportFormField(R.id.labPurchaseCountInput,
            activity.getText(R.string.lab_purchase_setup_count), null, InputType.TYPE_CLASS_NUMBER).apply {
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setText(initial.count)
            doAfterTextChanged { setupInput = setupInput?.copy(count = it.toString()) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            for (input in listOf(goods, amount, count)) input.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        fields.addReportFormLabel(activity.getText(R.string.lab_purchase_setup_responsible), R.id.labPurchaseResponsibleInput)
        val formError = TextView(form.context).apply {
            setText(R.string.lab_purchase_setup_responsible_required)
            setTextColor(activity.getColor(R.color.sushi_rose))
            textSize = 15f
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        fields.addPhotoChoice(labels.getOrNull(selected) ?: activity.getString(R.string.lab_purchase_responsible_select)) { anchor ->
            showResponsibleDropdown(anchor, labels) { index ->
                selected = index
                setupInput = setupInput?.copy(responsibleId = people[index].id)
                anchor.text = labels[index]
                formError.visibility = View.GONE
            }
        }.apply {
            id = R.id.labPurchaseResponsibleInput
            minimumHeight = activity.photoDp(60)
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_photo_dropdown, 0)
            compoundDrawablePadding = activity.photoDp(10)
        }
        content.footer.addView(formError, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = activity.photoDp(8)
        })

        val back = form.context.reportFormAction(activity.getText(R.string.lab_purchase_setup_back), primary = false) {
            form.dismiss()
        }.apply { id = R.id.labPurchaseSetupCancel }
        lateinit var proceed: Button
        proceed = form.context.reportFormAction(activity.getText(R.string.lab_purchase_setup_continue), primary = true) {
            val value = normalizePurchaseAmount(amount.text.toString())
            val items = count.text.toString().trim().toIntOrNull()?.takeIf { it in 1..MAX_PURCHASE_REPORT_ITEMS }
            val description = normalizePurchaseGoods(goods.text.toString())
            val person = people.getOrNull(selected)
            amount.error = if (value == null) activity.getString(R.string.lab_purchase_amount_invalid) else null
            count.error = if (items == null)
                activity.getString(R.string.lab_purchase_setup_count_invalid, MAX_PURCHASE_REPORT_ITEMS) else null
            goods.error = if (description == null) activity.getString(R.string.lab_purchase_goods_required) else null
            formError.setText(R.string.lab_purchase_setup_responsible_required)
            formError.visibility = if (person == null) View.VISIBLE else View.GONE
            if (value != null && items != null && description != null && person != null) {
                proceed.isEnabled = false
                back.isEnabled = false
                form.setCancelable(false)
                onAccept(value, items, description, person) { saved ->
                    if (dialog === form && form.isShowing) {
                        if (saved) form.dismiss()
                        else {
                            form.setCancelable(true)
                            back.isEnabled = true
                            proceed.isEnabled = true
                            formError.setText(R.string.lab_purchase_save_error)
                            formError.visibility = View.VISIBLE
                        }
                    }
                }
            }
        }.apply { id = R.id.labPurchaseSetupContinue }
        content.addActions(back, proceed)
        form.setContentView(content.root)
        dialog = form
        form.setCanceledOnTouchOutside(false)
        form.setOnDismissListener {
            if (dialog === form) {
                dialog = null
                setupInput = null
            }
        }
        form.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        fields.requestFocus()
        form.show()
        form.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private fun showResponsibleDropdown(anchor: Button, labels: List<String>, onPick: (Int) -> Unit) {
        val adapter = object : ArrayAdapter<String>(activity, android.R.layout.simple_list_item_1, labels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getView(position, convertView, parent) as TextView).apply {
                    textSize = 16f
                    setTextColor(activity.getColor(R.color.photo_text))
                    sushiFont(R.attr.sushiLabelFont)
                    minHeight = activity.photoDp(48)
                    setPaddingRelative(activity.photoDp(14), activity.photoDp(8),
                        activity.photoDp(14), activity.photoDp(8))
                }
        }
        val popup = ListPopupWindow(activity).apply {
            anchorView = anchor
            setAdapter(adapter)
            width = anchor.width
            verticalOffset = activity.photoDp(4)
            isModal = true
            inputMethodMode = ListPopupWindow.INPUT_METHOD_NOT_NEEDED
            setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = activity.photoDp(14).toFloat()
                setColor(activity.getColor(R.color.photo_panel))
                setStroke(activity.photoDp(1), activity.getColor(R.color.photo_line))
            })
        }
        popup.setOnItemClickListener { _, _, index, _ ->
            onPick(index)
            popup.dismiss()
        }
        popup.show()
    }

    fun saveSetup(outState: Bundle) {
        val input = setupInput ?: return
        outState.putBundle(SETUP_STATE, Bundle().apply {
            putString("shiftScope", input.shiftKey)
            putString("amount", input.amount)
            putString("count", input.count)
            putString("goods", input.goods)
            putString("responsible", input.responsibleId)
        })
    }

    fun restoreSetup(savedInstanceState: Bundle?) {
        val setup = savedInstanceState?.getBundle(SETUP_STATE) ?: return
        val shiftKey = setup.getString("shiftScope")?.takeIf { it.isNotBlank() } ?: return
        setupInput = SetupInput(shiftKey, setup.getString("amount").orEmpty(), setup.getString("count").orEmpty(),
            setup.getString("goods").orEmpty(), setup.getString("responsible"))
        restoreSetupOnResume = true
    }

    fun consumeSetupRestore(shiftKey: String): Boolean {
        if (!restoreSetupOnResume) return false
        restoreSetupOnResume = false
        val restore = draft == null && setupInput?.shiftKey == shiftKey
        if (!restore) setupInput = null
        return restore
    }

    fun confirmExit(onConfirm: () -> Unit) {
        if (dialog?.isShowing == true) return
        val sheet = AlertDialog.Builder(activity)
            .setMessage(R.string.lab_purchase_exit_prompt)
            .setNegativeButton(R.string.lab_purchase_exit_keep, null)
            .setPositiveButton(R.string.lab_purchase_exit_confirm) { _, _ -> onConfirm() }
            .create()
        dialog = sheet
        sheet.setOnDismissListener { if (dialog === sheet) dialog = null }
        sheet.showCenteredPhotoDialog()
    }

    fun dismissDialog() {
        dialog?.dismiss()
    }

    private companion object {
        const val SETUP_STATE = "lab_purchase_setup"
    }
}
