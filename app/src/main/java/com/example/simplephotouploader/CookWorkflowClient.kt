package com.example.simplephotouploader

import java.io.IOException
import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

data class CookCapabilities(val roster: Boolean, val shift: Boolean, val photoContext: Boolean, val shiftPresence: Boolean = false,
                            val shiftAssistants: Boolean = false, val operatorPhotoAuthor: Boolean = false,
                            val branchShiftTemplate: Boolean = false, val employeeVisibility: Boolean = false,
                            val shiftTrainees: Boolean = false, val photoReports: Boolean = false,
                            val photoReportModes: Set<String>? = null,
                            val photoReportOptionalCleaningPhotos: Boolean = false) {
    val supportsAttributedCapture: Boolean get() = roster && shift && photoContext
}
data class CookEmployee(val id: String, val displayName: String, val roles: List<String>)
data class HiddenCookEmployee(val id: String, val displayName: String)
data class CookRoster(val branchRef: String, val employees: List<CookEmployee>)
data class CookBinding(val branchRef: String, val revision: Int, val timezone: String? = null)
data class CookBranchShiftTemplate(val branchRef: String, val operationalDate: String, val timezone: String,
                                   val revision: Int, val staffCount: Int, val operators: List<String>,
                                   val cooks: List<String>, val assistants: List<String>, val confirmedAt: String? = null,
                                   val trainees: List<String> = emptyList())
data class CookShift(val id: String, val revision: Int, val branchRef: String, val operationalDate: String,
                     val timezone: String, val confirmedAt: String, val cooks: List<String>,
                     val operators: List<String>, val mainCookId: String, val assistants: List<String> = emptyList(),
                     val trainees: List<String> = emptyList())

class CookApiHttpException(val status: Int) : IOException("Cook API HTTP $status")
class CookApiProtocolException(message: String, cause: Throwable? = null) : IOException(message, cause)
class InvalidSavedPhotoContextException(cause: Throwable) : IOException("Invalid saved photo context", cause)

/** No call here implies photo metadata was accepted; capability and acknowledgement are separate. */
class CookWorkflowClient(baseUrl: String, private val execute: (Request) -> Response = { PhotoApi.execute(it) }) {
    private val base = baseUrl.trimEnd('/').toHttpUrl()

    internal fun matchesBackend(value: String): Boolean =
        runCatching { value.trimEnd('/').toHttpUrl() == base }.getOrDefault(false)

    private fun request(path: String, params: Map<String, String> = emptyMap(), body: JSONObject? = null,
                        method: String = "POST"): JSONObject? {
        val builder = base.newBuilder().addPathSegment("cook-v2")
        path.split('/').forEach { builder.addPathSegment(it) }
        params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        val request = Request.Builder().url(builder.build()).apply {
            if (body != null) method(method, body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        }.build()
        execute(request).use { response ->
            if (response.code == 404 && path == "capabilities") return null
            if (!response.isSuccessful) throw CookApiHttpException(response.code)
            val raw = response.body?.string() ?: throw CookApiProtocolException("Cook API response missing")
            return try { JSONObject(raw) } catch (error: Exception) { throw CookApiProtocolException("Invalid Cook API response", error) }
        }
    }

    fun capabilities(deviceId: String? = null): CookCapabilities? = request("capabilities",
        deviceId?.takeIf { it.isNotBlank() }?.let { mapOf("deviceUuid" to it) } ?: emptyMap())?.let {
        if (it.optInt("schemaVersion") != 1) throw IOException("Unsupported Cook API schema")
        CookCapabilities(it.optBoolean("roster"), it.optBoolean("shift"), it.optBoolean("photoContext"), it.optBoolean("shiftPresence"),
            it.optBoolean("shiftAssistants"), it.optBoolean("operatorPhotoAuthor"), it.optBoolean("branchShiftTemplate"),
            it.optBoolean("employeeVisibility"), it.optBoolean("shiftTrainees"), it.optBoolean("photoReports"),
            if (it.has("photoReportModes")) it.optJSONArray("photoReportModes")?.let(::strings)?.toSet().orEmpty() else null,
            photoReportOptionalCleaningPhotos = it.opt("photoReportOptionalCleaningPhotos") == true)
    }

    fun initializeBinding(deviceId: String): CookBinding {
        val json = request("binding/initialize", body = JSONObject().put("deviceUuid", deviceId))
            ?: throw IOException("Missing device binding")
        val branch = json.optString("branchRef")
        val revision = json.optInt("bindingRevision")
        if (branch.isBlank() || revision < 1) throw IOException("Invalid device binding")
        val timezone = json.optString("timezone").takeIf { it.isNotBlank() }
        if (timezone != null) try { java.time.ZoneId.of(timezone) } catch (error: Exception) {
            throw IOException("Invalid branch timezone", error)
        }
        return CookBinding(branch, revision, timezone)
    }

    fun roster(deviceId: String): CookRoster? = request("employees", mapOf("deviceUuid" to deviceId, "includeTrainees" to "true"))?.let { json ->
        val employees = json.getJSONArray("employees")
        CookRoster(json.getString("branchRef"), (0 until employees.length()).map { index ->
            val entry = employees.getJSONObject(index)
            CookEmployee(entry.getString("employeeId"), entry.getString("displayName"), strings(entry.getJSONArray("roles")))
        })
    }

    fun branchShift(deviceId: String, day: String, binding: CookBinding): CookBranchShiftTemplate? {
        val json = request("branch-shift", mapOf("deviceUuid" to deviceId, "operationalDate" to day))
            ?: throw CookApiProtocolException("Нет ответа о смене филиала")
        if (json.optString("branchRef") != binding.branchRef) throw CookApiProtocolException("Филиал сменился")
        if (!json.has("shift")) throw CookApiProtocolException("Сервер не подтвердил состояние смены")
        if (json.isNull("shift")) return null
        try {
            val item = json.getJSONObject("shift")
            val operators = strings(item.getJSONArray("operators"))
            val cooks = strings(item.getJSONArray("cooks"))
            val assistants = strings(item.getJSONArray("assistants"))
            val trainees = item.optJSONArray("trainees")?.let(::strings).orEmpty()
            val staffCount = item.getInt("staffCount")
            val revision = item.getInt("revision")
            val timezone = item.getString("timezone")
            require(item.getString("branchRef") == binding.branchRef && item.getString("operationalDate") == day)
            require(binding.timezone == timezone && revision > 0 && staffCount in 1..10)
            require(operators.size in 1..2 && cooks.size in 1..4 && assistants.size in 0..2)
            require(trainees.size <= 3 && trainees.none { it in operators + cooks + assistants })
            require(listOf(operators, cooks, assistants, trainees).all { it.size == it.toSet().size && it.all(String::isNotBlank) })
            require((operators + cooks + assistants + trainees).toSet().size == staffCount)
            if (staffCount == 1) require(operators == cooks && assistants.isEmpty())
            val confirmedAt = item.optString("confirmedAt").takeIf { it.isNotBlank() && it != "null" }
            if (confirmedAt != null) require(java.time.OffsetDateTime.parse(confirmedAt).atZoneSameInstant(
                java.time.ZoneId.of(timezone)).toLocalDate().toString() == day)
            return CookBranchShiftTemplate(binding.branchRef, day, timezone, revision, staffCount, operators, cooks, assistants, confirmedAt, trainees)
        } catch (error: Exception) {
            if (error is CookApiProtocolException) throw error
            throw CookApiProtocolException("Некорректная смена филиала", error)
        }
    }

    private fun validateProvisional(id: String?, binding: CookBinding?) {
        if (id == null) return
        requireNotNull(binding) { "Provisional identity requires a binding" }
        require(UUID.fromString(id).toString() == id) { "Invalid provisional identity" }
    }

    private fun requireProvisionalAck(json: JSONObject, key: String, id: String?, binding: CookBinding?) {
        if (id == null) return
        if (binding == null || json.optString(key) != id || json.optString("branchRef") != binding.branchRef
            || json.opt("bindingRevision") != binding.revision) throw CookApiProtocolException("Provisional mapping was not acknowledged")
    }

    fun addManual(deviceId: String, requestId: String, name: String, roles: List<String>, binding: CookBinding? = null,
                  provisionalEmployeeId: String? = null): CookEmployee? {
        validateProvisional(provisionalEmployeeId, binding)
        return request("employees/manual", body = JSONObject().put("deviceUuid", deviceId).put("requestId", requestId)
            .put("displayName", name).put("roles", JSONArray(roles)).apply {
                if (binding != null) put("branchRef", binding.branchRef).put("bindingRevision", binding.revision)
                if (provisionalEmployeeId != null) put("provisionalEmployeeId", provisionalEmployeeId)
            })?.let {
            requireProvisionalAck(it, "provisionalEmployeeId", provisionalEmployeeId, binding)
            val employee = CookEmployee(it.getString("employeeId"), it.getString("displayName"), strings(it.getJSONArray("roles")))
            if (provisionalEmployeeId != null && (employee.id.isBlank() || employee.roles.toSet() != roles.toSet()
                    || employee.displayName != name.trim().replace(Regex("\\s+"), " ")))
                throw CookApiProtocolException("Provisional employee response conflicts with request")
            employee
        }
    }

    fun promoteTrainee(device: String, binding: CookBinding, id: String, role: String) {
        val result = request("employees/trainee-role", body = JSONObject().put("deviceUuid", device)
            .put("branchRef", binding.branchRef).put("bindingRevision", binding.revision).put("employeeId", id).put("role", role))
        if (result == null || result.optString("branchRef") != binding.branchRef || result.optInt("bindingRevision") != binding.revision ||
            result.optString("employeeId") != id || result.optString("role") != role)
            throw CookApiProtocolException("Назначение стажёра не подтверждено")
    }

    fun setEmployeeHidden(deviceId: String, binding: CookBinding, employeeId: String, hidden: Boolean) {
        require(employeeId.isNotBlank())
        val result = request("employees/visibility", body = JSONObject().put("deviceUuid", deviceId)
            .put("branchRef", binding.branchRef).put("bindingRevision", binding.revision)
            .put("employeeId", employeeId).put("hidden", hidden))
            ?: throw CookApiProtocolException("Нет подтверждения от сервера")
        if (result.optString("branchRef") != binding.branchRef || result.optString("employeeId") != employeeId ||
            !result.has("hidden") || result.opt("hidden") != hidden)
            throw CookApiProtocolException("Сервер не подтвердил изменение списка")
    }

    fun hiddenEmployees(deviceId: String, binding: CookBinding): List<HiddenCookEmployee> {
        val result = request("employees/hidden", mapOf("deviceUuid" to deviceId))
            ?: throw CookApiProtocolException("Нет ответа от сервера")
        if (result.optString("branchRef") != binding.branchRef) throw CookApiProtocolException("Филиал сменился")
        try {
            val array = result.getJSONArray("employees")
            val employees = (0 until array.length()).map { index ->
                val person = array.getJSONObject(index)
                HiddenCookEmployee(person.getString("employeeId"), person.getString("displayName"))
            }
            require(employees.all { it.id.isNotBlank() && it.displayName.isNotBlank() })
            require(employees.map { it.id }.distinct().size == employees.size)
            return employees
        } catch (error: Exception) { throw CookApiProtocolException("Некорректный список сотрудников", error) }
    }

    fun confirmShift(deviceId: String, requestId: String, shift: CookShift, binding: CookBinding? = null,
                     provisionalShiftId: String? = null): Pair<String, Int>? {
        validateProvisional(provisionalShiftId, binding)
        if (shift.trainees.isNotEmpty() && capabilities(deviceId)?.shiftTrainees != true)
            throw CookApiProtocolException("Сервер пока не поддерживает стажёров")
        if (shift.assistants.isNotEmpty() && capabilities(deviceId)?.shiftAssistants != true)
            throw CookApiProtocolException("Сервер пока не поддерживает помощников в смене")
        return request("shifts", body = JSONObject().put("deviceUuid", deviceId).put("requestId", requestId)
            .put("shiftId", shift.id).put("operationalDate", shift.operationalDate).put("timezone", shift.timezone)
            .put("confirmedAt", shift.confirmedAt).put("cooks", JSONArray(shift.cooks))
            .put("operators", JSONArray(shift.operators)).put("mainCookId", shift.mainCookId).apply {
                if (shift.trainees.isNotEmpty()) put("trainees", JSONArray(shift.trainees))
                if (shift.assistants.isNotEmpty()) put("assistants", JSONArray(shift.assistants))
                if (binding != null) put("branchRef", binding.branchRef).put("bindingRevision", binding.revision)
                if (provisionalShiftId != null) put("provisionalShiftId", provisionalShiftId)
            })?.let {
            requireProvisionalAck(it, "provisionalShiftId", provisionalShiftId, binding)
            val returnedId = it.getString("shiftId")
            val revision = it.getInt("shiftRevision")
            if (shift.trainees.isNotEmpty() && it.optJSONArray("trainees")?.let(::strings) != shift.trainees)
                throw CookApiProtocolException("Сервер не подтвердил состав стажёров")
            if (shift.assistants.isNotEmpty() &&
                (it.optJSONArray("assistants")?.let(::strings) != shift.assistants))
                throw CookApiProtocolException("Сервер не подтвердил состав помощников")
            if (provisionalShiftId != null && (returnedId != shift.id || revision < 1))
                throw CookApiProtocolException("Provisional shift response conflicts with request")
            returnedId to revision
        }
    }

    fun shifts(deviceId: String, day: String): List<CookShift>? =
        request("shifts", mapOf("deviceUuid" to deviceId, "operationalDate" to day))?.let { json ->
            val array = json.getJSONArray("shifts")
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                CookShift(item.getString("shiftId"), item.getInt("shiftRevision"), item.getString("branchRef"),
                    item.getString("operationalDate"), item.getString("timezone"), item.getString("confirmedAt"),
                    strings(item.getJSONArray("cooks")), strings(item.getJSONArray("operators")), item.getString("mainCookId"),
                    item.optJSONArray("assistants")?.let(::strings) ?: emptyList(), item.optJSONArray("trainees")?.let(::strings).orEmpty())
            }
        }

    fun syncPhotoContext(deviceId: String, uploadId: String, photoContext: String): String {
        val context = try { JSONObject(photoContext) } catch (error: Exception) {
            throw InvalidSavedPhotoContextException(error)
        }
        val acknowledgement = request("photo-context", body = JSONObject().put("deviceUuid", deviceId)
            .put("clientUploadId", uploadId).put("photoContext", context), method = "PUT")
            ?: throw IOException("Missing photo context acknowledgement")
        return PhotoContextAcknowledgement.resolution(acknowledgement, uploadId)
            ?: throw IOException("Photo context was not acknowledged")
    }

    fun reportShiftPresence(deviceId: String, binding: CookBinding, day: String, state: String, observedAt: String) {
        val result = request("shift-presence", body = JSONObject().put("deviceUuid", deviceId)
            .put("branchRef", binding.branchRef).put("bindingRevision", binding.revision)
            .put("operationalDate", day).put("timezone", requireNotNull(binding.timezone))
            .put("state", state).put("observedAt", observedAt))
        if (result?.optBoolean("accepted") != true) throw CookApiProtocolException("Shift presence was not acknowledged")
    }

    private fun strings(array: JSONArray): List<String> = (0 until array.length()).map { array.getString(it) }
}
