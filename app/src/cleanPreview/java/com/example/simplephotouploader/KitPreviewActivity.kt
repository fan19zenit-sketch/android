package com.example.simplephotouploader

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.time.ZoneId
import java.time.ZonedDateTime

/** Offline design preview only. Instrumentation launches MainActivity directly with its own fixtures. */
class KitPreviewActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(AppPrefs.PREFS, MODE_PRIVATE)
        val device = prefs.getString(AppPrefs.KEY_DEVICE_UUID, null)
        if (device.isNullOrBlank() || device == DEMO) {
            prefs.edit().putString(AppPrefs.KEY_DEVICE_UUID, DEMO)
                .putString(AppPrefs.KEY_MODE_CONFIRMED_DEVICE, DEMO)
                .putString(AppPrefs.KEY_DEVICE_MODE, AppPrefs.DEVICE_MODE_MAIN)
                .putString(AppPrefs.KEY_BACKEND_URL, "https://preview.invalid")
                .putString(AppPrefs.KEY_CITY, "Просмотр").apply()
            val now = ZonedDateTime.now(ZoneId.of("Europe/Moscow"))
            val cache = CookLocalSession.cache(this)
            val day = now.toLocalDate().toString()
            if (cache.load()?.shift?.operationalDate != day) {
                val people = listOf(CookEmployee("cook-1", "Иванов Иван", listOf("cook")),
                    CookEmployee("cook-2", "Петрова Анна", listOf("cook")),
                    CookEmployee("operator-1", "Сидорова Мария", listOf("operator")))
                val binding = CookBinding("preview", 1, now.zone.id)
                val shift = CookShift("demo-$day", 1, binding.branchRef, day, now.zone.id,
                    now.toOffsetDateTime().toString(), listOf("cook-1", "cook-2"), listOf("operator-1"), "cook-1")
                CookDeviceRosterCache(CookLocalSession.preferences(this)).save(binding, people)
                cache.save(CachedCookShift(binding, shift, people))
            }
            ReportPilotAccess.remember(this, AppPrefs.DEVICE_MODE_MAIN, CookCapabilities(
                roster = true, shift = true, photoContext = true, photoReportOptionalCleaningPhotos = true,
                photoReportModes = LabReportMode.entries.map { it.wire }.toSet()))
        }
        Toast.makeText(this, "Демо: фотографии не отправляются в MAX", Toast.LENGTH_LONG).show()
        startActivity(Intent(this, MainActivity::class.java).putExtra("presentation_names", true))
        finish()
    }

    private companion object { const val DEMO = "kit-preview" }
}
