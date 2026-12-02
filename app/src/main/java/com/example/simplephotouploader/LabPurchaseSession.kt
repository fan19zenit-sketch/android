package com.example.simplephotouploader

import android.content.Context
import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal const val MAX_PURCHASE_REPORT_ITEMS = 99
internal const val MAX_PURCHASE_GOODS_LENGTH = 500
internal const val PURCHASE_DRAFT_STATUS = "purchase_draft"

private val GOODS_WHITESPACE = Regex("""[\s\p{Z}]+""")
private val PURCHASE_AMOUNT = Regex("""[0-9]{1,12}(\.[0-9]{1,2})?""")

internal fun normalizePurchaseGoods(value: String): String? =
    value.replace(GOODS_WHITESPACE, " ").trim().takeIf { goods ->
        goods.length in 1..MAX_PURCHASE_GOODS_LENGTH && goods.none { it.isISOControl() }
    }

internal fun normalizePurchaseAmount(value: String): String? {
    val amount = value.trim().replace(',', '.')
    if (!PURCHASE_AMOUNT.matches(amount)) return null
    return amount.toBigDecimal().takeIf { it.signum() > 0 }?.stripTrailingZeros()?.toPlainString()
}

internal fun purchaseShiftKey(context: Context, snapshot: CachedCookShift): String {
    val scope = JSONArray().put(CookLocalSession.identity(context)).put(ReportPilotAccess.scope(context))
        .put(snapshot.binding.branchRef).put(snapshot.binding.revision).put(snapshot.shift.operationalDate)
        .put(snapshot.shift.id).put(snapshot.shift.revision)
    return MessageDigest.getInstance("SHA-256").digest(scope.toString().toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

@Entity(tableName = "lab_purchase_draft")
data class LabPurchaseDraftEntity(
    @PrimaryKey val shiftKey: String,
    val id: String,
    val responsibleId: String,
    val responsibleName: String,
    val itemCount: Int,
    val goods: String,
    val amount: String,
) {
    internal fun withPhotos(photos: List<PhotoRecordEntity>) = LabPurchaseDraft(
        id, shiftKey, LabReportPerson(responsibleId, responsibleName), itemCount,
        photos.count { it.status == PURCHASE_DRAFT_STATUS }, goods, amount,
    )
}

internal data class LabPurchaseDraft(
    val id: String,
    val shiftKey: String,
    val responsible: LabReportPerson,
    val itemCount: Int,
    val captured: Int,
    val goods: String,
    val amount: String,
) {
    val nextIndex: Int get() = captured
    val canCapture: Boolean get() = nextIndex in 0..itemCount
    val canSubmit: Boolean get() = captured == itemCount + 1

    fun capture(weighed: Boolean): LabPurchaseCapture {
        require(canCapture && (nextIndex != 0 || !weighed))
        return LabPurchaseCapture(id, shiftKey, nextIndex, weighed)
    }
}

internal data class LabPurchaseCapture(val id: String, val shiftKey: String, val index: Int, val weighed: Boolean) {
    fun checkAvailable(dao: PhotoRecordDao) {
        val active = checkNotNull(dao.getPurchaseDraft(shiftKey)) { "Purchase draft is no longer active" }
        val photos = dao.getPurchasePhotos(id)
        check(active.id == id && photos.all { it.status == PURCHASE_DRAFT_STATUS } &&
            photos.map { it.purchaseIndex } == (0 until index).toList() &&
            active.withPhotos(photos).capture(weighed) == this) { "Purchase photo is no longer current" }
    }
}

internal class LabPurchaseSession(
    private val context: Context,
    private val db: PilotDatabase = PilotDatabase.get(context),
) {
    private val dao = db.photoRecordDao()

    fun active(shiftKey: String): LabPurchaseDraft? = db.runInTransaction<LabPurchaseDraft?> {
        val draft = dao.getPurchaseDraft(shiftKey) ?: return@runInTransaction null
        draft.withPhotos(dao.getPurchasePhotos(draft.id))
    }

    fun start(shiftKey: String, responsible: LabReportPerson, itemCount: Int, goods: String, amount: String): Boolean {
        require(shiftKey.isNotBlank() && responsible.id.isNotBlank() && responsible.name.isNotBlank())
        if (itemCount !in 1..MAX_PURCHASE_REPORT_ITEMS) return false
        val normalizedGoods = normalizePurchaseGoods(goods) ?: return false
        val normalizedAmount = normalizePurchaseAmount(amount) ?: return false
        return db.runInTransaction<Boolean> {
            if (dao.getPurchaseDraft(shiftKey) != null) return@runInTransaction false
            dao.insertPurchaseDraft(LabPurchaseDraftEntity(shiftKey, UUID.randomUUID().toString(),
                responsible.id, responsible.name, itemCount, normalizedGoods, normalizedAmount))
            true
        }
    }

    fun submit(shiftKey: String, id: String): Boolean = db.runInTransaction<Boolean> {
        val draft = dao.getPurchaseDraft(shiftKey)?.takeIf { it.id == id } ?: return@runInTransaction false
        val photos = dao.getPurchasePhotos(id)
        if (photos.lastIndex != draft.itemCount ||
            photos.withIndex().any { (index, photo) -> photo.purchaseIndex != index }
        ) return@runInTransaction false

        val receipt = photos.first()
        val binding = receipt.purchaseCaptureBinding() ?: return@runInTransaction false
        if (receipt.purchaseWeighed != false || receipt.captureDeviceUuid.isNullOrBlank() ||
            receipt.captureBackendUrl.isNullOrBlank() || photos.any {
                it.status != PURCHASE_DRAFT_STATUS || it.queuedInUploadQueue || it.jobId != null ||
                    it.reportData != null || it.purchaseWeighed == null || it.purchaseCaptureBinding() != binding ||
                    it.captureDeviceUuid != receipt.captureDeviceUuid || it.captureBackendUrl != receipt.captureBackendUrl ||
                    !File(it.photoPath).isFile || File(it.photoPath).length() == 0L
            }) return@runInTransaction false

        val responsible = LabReportPerson(draft.responsibleId, draft.responsibleName)
        for ((index, photo) in photos.withIndex()) {
            val report = reportJson(LabReportMode.PURCHASE, responsible)
                .put("purchaseId", id)
                .put("purchaseIndex", index)
                .put("purchaseItemCount", draft.itemCount)
                .put("weighed", photo.purchaseWeighed)
                .put("purchaseGoods", draft.goods)
                .put("purchaseAmount", draft.amount)
            check(dao.queuePurchasePhoto(photo.id, id, report.toString()) == 1)
        }
        check(dao.deletePurchaseDraft(shiftKey, id) == 1)
        true
    }

    fun cancel(shiftKey: String, id: String): Boolean {
        val cancelled = db.runInTransaction<Boolean> {
            if (dao.getPurchaseDraft(shiftKey)?.id != id) return@runInTransaction false
            val photos = dao.getPurchasePhotos(id)
            if (photos.any { it.status != PURCHASE_DRAFT_STATUS || it.jobId != null || it.queuedInUploadQueue })
                return@runInTransaction false
            check(dao.discardPurchasePhotos(id) == photos.size)
            check(dao.deletePurchaseDraft(shiftKey, id) == 1)
            true
        }
        if (cancelled) PhotoHistoryStore.purgeDiscardedLocalPhotos(context, dao)
        return cancelled
    }

    private fun PhotoRecordEntity.purchaseCaptureBinding(): List<Any>? = runCatching {
        val raw = JSONObject(requireNotNull(photoContext))
        val ref = raw.getJSONObject("shiftRef")
        listOf(raw.getString("branchRef"), raw.getInt("bindingRevision"), ref.getString("kind"),
            ref.getString("id"), raw.getInt("shiftRevision"))
    }.getOrNull()
}
