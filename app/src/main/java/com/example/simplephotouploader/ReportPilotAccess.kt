package com.example.simplephotouploader

import android.content.Context
import org.json.JSONObject

internal object ReportPilotAccess {
    private const val KEY = "photo_report_phone_mode"
    private const val MODES_KEY = "photo_report_allowed_modes"
    private const val OPTIONAL_CLEANING_KEY = "photo_report_optional_cleaning_photos"

    fun scope(context: Context): String? {
        if (BuildConfig.FLAVOR != "clean") return null
        val prefs = context.getSharedPreferences(AppPrefs.PREFS, Context.MODE_PRIVATE)
        val device = prefs.getString(AppPrefs.KEY_DEVICE_UUID, null)
        if (device.isNullOrBlank() || device != prefs.getString(AppPrefs.KEY_MODE_CONFIRMED_DEVICE, null)) return null
        return prefs.getString(AppPrefs.KEY_DEVICE_MODE, null)
            ?.takeIf { it == AppPrefs.DEVICE_MODE_MAIN || it == AppPrefs.DEVICE_MODE_PIZZA }
    }

    fun remember(context: Context, mode: String, capabilities: CookCapabilities) {
        val allowed = modesFrom(capabilities, pizza = mode == AppPrefs.DEVICE_MODE_PIZZA)
        CookLocalSession.preferences(context).edit().apply {
            putString(KEY, mode)
            putStringSet(MODES_KEY, allowed.map { it.name }.toSet())
            putBoolean(OPTIONAL_CLEANING_KEY, LabReportMode.CLEANING in allowed && capabilities.photoReportOptionalCleaningPhotos)
        }.apply()
    }

    internal fun modesFrom(capabilities: CookCapabilities, pizza: Boolean): Set<LabReportMode> {
        if (!capabilities.supportsAttributedCapture) return emptySet()
        val choices = LabReportMode.availableForPhone(pizza).filterNot { it == LabReportMode.PRODUCT }
        val offered = capabilities.photoReportModes
        return choices.filter { mode ->
            if (offered == null) capabilities.photoReports && mode != LabReportMode.PURCHASE
            else mode.wire in offered
        }.toSet()
    }

    fun modes(context: Context): Set<LabReportMode> {
        val phone = scope(context) ?: return emptySet()
        val preferences = CookLocalSession.preferences(context)
        if (preferences.getString(KEY, null) != phone) return emptySet()
        val choices = LabReportMode.availableForPhone(phone == AppPrefs.DEVICE_MODE_PIZZA)
            .filterNot { it == LabReportMode.PRODUCT }
        val saved = preferences.getStringSet(MODES_KEY, null)
        return choices.filter { mode ->
            if (saved == null) mode != LabReportMode.PURCHASE else mode.name in saved
        }.toSet()
    }

    fun allowed(context: Context): Boolean = modes(context).isNotEmpty()

    fun allowsOptionalCleaning(context: Context): Boolean =
        LabReportMode.CLEANING in modes(context) &&
            CookLocalSession.preferences(context).getBoolean(OPTIONAL_CLEANING_KEY, false)

    fun owns(context: Context, row: PhotoRecordEntity): Boolean {
        val prefs = context.getSharedPreferences(AppPrefs.PREFS, Context.MODE_PRIVATE)
        if (row.captureDeviceUuid != prefs.getString(AppPrefs.KEY_DEVICE_UUID, null) ||
            row.captureBackendUrl != prefs.getString(AppPrefs.KEY_BACKEND_URL, AppPrefs.DEFAULT_BACKEND_URL)?.trimEnd('/')) return false
        val local = CookLocalSession.preferences(context)
        val binding = CookDeviceRosterCache(local).load()?.binding ?: CookShiftCache(local).load()?.binding ?: return false
        val captured = runCatching { JSONObject(requireNotNull(row.photoContext)) }.getOrNull() ?: return false
        return captured.optString("branchRef") == binding.branchRef && captured.optInt("bindingRevision") == binding.revision
    }

    fun pendingDraft(context: Context, dao: PhotoRecordDao): PhotoRecordEntity? =
        dao.pendingLabReportForms().firstOrNull { row ->
            owns(context, row) && row.reportDraft?.let {
                runCatching { LabReportDraft.read(it).mode in modes(context) }.getOrDefault(false)
            } == true
        }
}
