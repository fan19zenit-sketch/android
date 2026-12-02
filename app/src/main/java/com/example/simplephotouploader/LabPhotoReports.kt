package com.example.simplephotouploader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

internal enum class LabReportMode(val label: String) {
    PRODUCT("Продукция"), WASTE("Списание"), PREPARATION("Заготовки"), CLEANING("Чистота"),
    PURCHASE("Закупки");

    val wire: String get() = name.lowercase()

    fun forPhone(pizza: Boolean): LabReportMode = if (pizza && this == CLEANING) PRODUCT else this

    companion object {
        fun availableForPhone(pizza: Boolean): List<LabReportMode> =
            entries.filter { it.forPhone(pizza) == it }
    }
}

internal data class LabReportPerson(val id: String, val name: String) {
    fun json() = JSONObject().put("id", id).put("name", name)

    companion object {
        fun read(json: JSONObject) = LabReportPerson(json.getString("id"), json.getString("name"))
    }
}

internal fun reportJson(mode: LabReportMode, person: LabReportPerson) = JSONObject()
    .put("schemaVersion", 1).put("mode", mode.name.lowercase()).put("responsible", person.json())

internal data class LabReportDraft(val mode: LabReportMode, val people: List<LabReportPerson>) {
    fun json() = JSONObject().put("mode", mode.name)
        .put("people", JSONArray(people.map { it.json() })).toString()

    fun complete(title: String, amount: String, reason: String?, person: LabReportPerson): String {
        require(person in people)
        val (value) = gramsPattern.matchEntire(amount.trim())?.destructured
            ?: throw IllegalArgumentException("Введите количество в граммах")
        val quantity = value.replace(',', '.')
        require(title.trim().length in 1..120) { "Введите продукт" }
        val waste = mode == LabReportMode.WASTE
        val wasteReason = reason.orEmpty().trim()
        if (waste) require(wasteReason.length in 1..300) { "Введите причину списания" }
        require(quantity.toBigDecimal().signum() > 0) { "Введите положительное количество" }
        val report = reportJson(mode, person).put("title", title.trim()).put("amount", quantity).put("unit", "гр")
        if (waste) report.put("reason", wasteReason)
        return report.toString()
    }

    companion object {
        private val gramsPattern = Regex("""([0-9]{1,9}(?:[.,][0-9]{1,3})?)(?:[\p{Zs}\t]*гр?)?""", RegexOption.IGNORE_CASE)

        fun read(raw: String): LabReportDraft {
            val json = JSONObject(raw)
            val people = json.getJSONArray("people")
            return LabReportDraft(LabReportMode.valueOf(json.getString("mode")),
                List(people.length()) { LabReportPerson.read(people.getJSONObject(it)) })
        }
    }
}

internal object LabCleaningChecklist {
    val items = listOf(
        "Холодильник 1", "Холодильник 2", "Холодильник 3", "Морозильник 1", "Морозильник 2", "Морозильник 3",
        "Рабочее место повара", "Горячий цех", "Фритюр", "Отключение электроприборов в горячем цехе",
        "Барная стойка спереди", "Барная стойка сзади", "Склад 1", "Склад 2", "Заготовочный цех", "Раздевалка",
        "Зона мойки", "Стеллаж с посудой", "Туалет", "Лист с выручкой",
    )

    val mandatoryCount = items.size
    const val optionalCount = 5
    val totalCount = mandatoryCount + optionalCount

    fun isOptional(index: Int): Boolean = index in mandatoryCount until totalCount

    fun title(index: Int): String? = items.getOrNull(index) ?: if (isOptional(index))
        "Дополнительное фото ${index - mandatoryCount + 1}" else null

    fun hint(index: Int): String? = when (index) {
        8 -> "Покажите масло внутри фритюра"
        9 -> "Покажите розетки и подключения"
        else -> null
    }
}

internal enum class ReportCameraHandoff {
    WAITING_FOR_SERVER, SERVER_SAVED, RETURN_TO_PRODUCT;

    companion object {
        fun forRecord(status: String?, jobId: String?): ReportCameraHandoff = when {
            !jobId.isNullOrBlank() -> SERVER_SAVED
            status in setOf("queued", "sending", "retrying") -> WAITING_FOR_SERVER
            else -> RETURN_TO_PRODUCT
        }
    }
}

internal data class ReportCameraState(
    val options: List<LabReportMode>,
    val mode: LabReportMode,
    val cleaning: LabReportSession.Cleaning?,
    val reminder: Boolean,
    val waitingForServer: Boolean,
    val draft: PhotoRecordEntity?,
) {
    val cleaningActive: Boolean get() = mode == LabReportMode.CLEANING
}

internal class LabReportSession(private val context: Context) {
    private val prefs get() = context.getSharedPreferences("photo_reports_" + MessageDigest.getInstance("SHA-256")
        .digest((CookLocalSession.identity(context) + "\u0000" + ReportPilotAccess.scope(context)).toByteArray())
        .joinToString("") { "%02x".format(it) }, Context.MODE_PRIVATE)
    private val dao = PilotDatabase.get(context).photoRecordDao()

    var mode: LabReportMode
        get() = LabReportMode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: LabReportMode.PRODUCT
        set(value) { prefs.edit().putString("mode", value.name).apply() }

    private fun waitingForServer(allowed: Set<LabReportMode>): Boolean {
        val id = prefs.getString("awaiting_delivery", null) ?: return false
        val row = dao.getById(id)
        if (ReportCameraHandoff.forRecord(row?.status, row?.jobId) == ReportCameraHandoff.WAITING_FOR_SERVER) {
            val mode = row?.reportData?.let { runCatching { JSONObject(it).optString("mode") }.getOrNull() }
            return allowed.any { it.wire == mode }
        }
        prefs.edit().remove("awaiting_delivery").putString("mode", LabReportMode.PRODUCT.name).apply()
        return false
    }

    fun cameraState(
        resetIdleMode: Boolean,
        currentCleaningShiftKey: String?,
        currentCleaningOperatorIds: Set<String>,
    ): ReportCameraState {
        val allowed = ReportPilotAccess.modes(context)
        val storedCleaning = if (LabReportMode.CLEANING in allowed) cleaning() else null
        val cleaning = storedCleaning?.takeIf { it.isCurrent(currentCleaningShiftKey, currentCleaningOperatorIds) }
        val isolated = LabReportMode.CLEANING in allowed && (cleaning != null ||
            storedCleaning == null && mode == LabReportMode.CLEANING)
        val waiting = !isolated && waitingForServer(allowed)
        val draft = if (isolated) null else ReportPilotAccess.pendingDraft(context, dao)
        if (resetIdleMode && storedCleaning == null && !isolated && !waiting && draft == null) mode = LabReportMode.PRODUCT
        val current = if (isolated) LabReportMode.CLEANING
            else mode.takeIf { it in allowed && it != LabReportMode.CLEANING } ?: LabReportMode.PRODUCT
        val options = LabReportMode.entries.filter { it == LabReportMode.PRODUCT || it in allowed }
        return ReportCameraState(options, current, cleaning, isolated && cleaningReminderRequired(cleaning), waiting, draft)
    }

    fun submitted(id: String) {
        prefs.edit().putString("awaiting_delivery", id).apply()
    }

    data class Cleaning(
        val id: String,
        val shiftKey: String,
        val operator: LabReportPerson,
        val completed: Int,
        val delivered: Int,
        val awaitingDelivery: Boolean,
        val needsAttention: Boolean,
        val totalSteps: Int,
        val lastPhotoStep: Int,
        val expectedPhotos: Int,
    ) {
        val readyToFinish: Boolean get() = completed == totalSteps && !awaitingDelivery
        val step: Int get() = completed
        val canSkip: Boolean get() = !awaitingDelivery && step < totalSteps && LabCleaningChecklist.isOptional(step)

        fun isCurrent(shiftKey: String?, operatorIds: Set<String>): Boolean =
            this.shiftKey == shiftKey && operator.id in operatorIds

        fun captureJson(): String = reportJson(LabReportMode.CLEANING, operator)
            .put("checklistId", id).put("checklistIndex", step + 1).toString()
    }

    @Synchronized
    fun cleaning(): Cleaning? {
        val data = prefs.getString("cleaning", null)?.let(::JSONObject) ?: return null
        val id = data.getString("id")
        val photos = dao.getCleaningPhotos(id)
        val last = photos.lastOrNull()
        val lastPhotoStep = last?.cleaningStep ?: 0
        val totalSteps = if (data.optBoolean(OPTIONAL_STEPS)) LabCleaningChecklist.totalCount
            else LabCleaningChecklist.mandatoryCount
        val captured = photos.mapNotNull { it.cleaningStep }.toSet()
        val skips = data.optJSONArray(SKIPPED_EXTRAS)
        val skipped = if (skips == null) emptySet() else (0 until skips.length()).mapNotNull { index ->
            skips.optInt(index).takeIf { it <= totalSteps && LabCleaningChecklist.isOptional(it - 1) }
        }.toSet()
        val consumed = captured + skipped
        val completed = (1..totalSteps).takeWhile { it in consumed }.size
        val delivered = photos.asSequence().filter {
            it.status == "sent" && !it.messageId.isNullOrBlank()
        }.mapNotNull { it.cleaningStep }.toSet().size
        val awaitingDelivery = completed == totalSteps && last?.status != "cleaning_review"
        if (awaitingDelivery && delivered == captured.size) {
            clearCleaning()
            return null
        }
        return Cleaning(id, data.getString("shift"), LabReportPerson.read(data.getJSONObject("operator")),
            completed, delivered, awaitingDelivery,
            photos.any { it.status in setOf("error", "needs_review", "delivery_unknown", "retrying") },
            totalSteps, lastPhotoStep, captured.size)
    }

    @Synchronized
    fun enterCleaning(currentShiftKey: String? = null, currentOperatorIds: Set<String> = emptySet()): Boolean {
        val store = prefs
        val editor = store.edit().remove("cleaning_paused").remove("cleaning_reminder_seen")
        if (currentShiftKey != null) {
            val previous = store.getString("cleaning", null)
            if (previous != null) {
                val data = JSONObject(previous)
                val operator = LabReportPerson.read(data.getJSONObject("operator"))
                if (data.getString("shift") != currentShiftKey || operator.id !in currentOperatorIds) {
                    // Preserve the original session and its photos without submitting an incomplete report.
                    editor.putString(ARCHIVED_CLEANING_PREFIX + data.getString("id"), previous).remove("cleaning")
                }
            }
        }
        return editor.putString("mode", LabReportMode.CLEANING.name).commit()
    }

    fun cleaningReminderRequired(session: Cleaning? = cleaning()): Boolean =
        mode == LabReportMode.CLEANING && session == null && !prefs.getBoolean("cleaning_reminder_seen", false)

    fun acknowledgeCleaningReminder(): Boolean =
        cleaningReminderRequired() && prefs.edit().putBoolean("cleaning_reminder_seen", true).commit()

    fun cancelCleaningReminder(): Boolean = cleaningReminderRequired() && clearCleaningState().commit()

    fun retryCleaning(sessionId: String) {
        dao.getCleaningPhotos(sessionId).filter { photo ->
            photo.jobId == null && photo.status in setOf("error", "needs_review", "retrying") &&
                java.io.File(photo.photoPath).isFile
        }.forEach { dao.retryLocal(it.photoPath) }
    }

    fun skipCleaningPhoto(): Boolean {
        val session = cleaning()?.takeIf { it.canSkip } ?: return false
        val data = prefs.getString("cleaning", null)?.let(::JSONObject) ?: return false
        if (data.getString("id") != session.id) return false
        val skipped = data.optJSONArray(SKIPPED_EXTRAS) ?: JSONArray()
        data.put(SKIPPED_EXTRAS, skipped.put(session.step + 1))
        return prefs.edit().putString("cleaning", data.toString()).commit()
    }

    fun finishCleaning(): Boolean {
        val session = cleaning()?.takeIf { it.readyToFinish } ?: return false
        if (dao.releaseCleaningPhoto(session.id, session.lastPhotoStep) != 1) return false
        return true
    }

    private fun clearCleaning() = clearCleaningState().apply()

    private fun clearCleaningState() =
        prefs.edit().remove("cleaning").remove("cleaning_paused").remove("cleaning_reminder_seen")
            .putString("mode", LabReportMode.PRODUCT.name)

    fun bindCleaningToShift(shiftKey: String, operator: LabReportPerson): Boolean {
        val current = cleaning()
        if (current != null) return current.shiftKey == shiftKey && current.operator.id == operator.id
        val data = JSONObject().put("id", UUID.randomUUID().toString())
            .put("shift", shiftKey).put("operator", operator.json())
            .put(OPTIONAL_STEPS, ReportPilotAccess.allowsOptionalCleaning(context))
        return prefs.edit().putString("cleaning", data.toString())
            .putString("mode", LabReportMode.CLEANING.name).commit()
    }

    private companion object {
        const val ARCHIVED_CLEANING_PREFIX = "cleaning_archived_"
        const val OPTIONAL_STEPS = "optionalStepsEnabled"
        const val SKIPPED_EXTRAS = "skippedExtras"
    }
}

internal fun labHistoryTitle(entity: PhotoRecordEntity, author: String?): String {
    val report = entity.reportData?.let { runCatching { JSONObject(it) }.getOrNull() }
    val draft = entity.reportDraft?.let { runCatching { LabReportDraft.read(it) }.getOrNull() }
    return when (report?.optString("mode")) {
        "waste", "preparation" -> {
            val mode = if (report.optString("mode") == "waste") LabReportMode.WASTE else LabReportMode.PREPARATION
            val quantity = "${report.optString("amount")} г"
            listOf(mode.label, report.optString("title"), quantity).filter { it.isNotBlank() }.joinToString(" · ")
        }
        "purchase" -> {
            val position = report.optInt("purchaseIndex")
            val subject = if (position == 0) "Чек" else "Позиция $position из ${report.optInt("purchaseItemCount")}"
            val scale = "На весах".takeIf { report.optBoolean("weighed") }
            listOfNotNull(LabReportMode.PURCHASE.label, subject, scale).joinToString(" · ")
        }
        "cleaning" -> listOfNotNull(LabReportMode.CLEANING.label,
            LabCleaningChecklist.title(report.optInt("checklistIndex") - 1)).joinToString(" · ")
        else -> if (draft != null) "${draft.mode.label} · Черновик"
            else listOfNotNull(LabReportMode.PRODUCT.label, author).joinToString(" · ")
    }
}
