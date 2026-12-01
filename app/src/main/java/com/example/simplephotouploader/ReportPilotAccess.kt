package com.example.simplephotouploader

import android.content.Context
import org.json.JSONObject

internal object ReportPilotAccess {
    private const val KEY = "photo_report_phone_mode"

    fun scope(context: Context): String? {
        if (BuildConfig.FLAVOR != "clean") return null
        val prefs = context.getSharedPreferences(AppPrefs.PREFS, Context.MODE_PRIVATE)
        val device = prefs.getString(AppPrefs.KEY_DEVICE_UUID, null)
        if (device.isNullOrBlank() || device != prefs.getString(AppPrefs.KEY_MODE_CONFIRMED_DEVICE, null)) return null
        return prefs.getString(AppPrefs.KEY_DEVICE_MODE, null)
            ?.takeIf { it == AppPrefs.DEVICE_MODE_MAIN || it == AppPrefs.DEVICE_MODE_PIZZA }
    }

    fun remember(context: Context, mode: String, allowed: Boolean) {
        CookLocalSession.preferences(context).edit().apply {
            if (allowed) putString(KEY, mode) else remove(KEY)
        }.apply()
    }

    fun allowed(context: Context): Boolean = scope(context)?.let {
        CookLocalSession.preferences(context).getString(KEY, null) == it
    } == true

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
        dao.pendingLabReportForms().firstOrNull { owns(context, it) }
}
