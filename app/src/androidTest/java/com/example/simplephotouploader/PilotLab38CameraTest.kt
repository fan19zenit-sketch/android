package com.example.simplephotouploader

import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.camera.core.UseCase
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.RootMatchers.isPlatformPopup
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.startsWith
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** Exercises the pilot camera using cached test capabilities and loopback-only transport. */
@RunWith(AndroidJUnit4::class)
class PilotLab38CameraTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dao get() = PilotDatabase.get(context).photoRecordDao()
    private val cook = CookEmployee("fixture-cook", "Тестовый Повар", listOf("cook"))
    private val operator = CookEmployee("fixture-operator", "Тестовый Оператор", listOf("operator"))

    @Test fun mainPurchasePersistsReceiptAndTwelvePositions() = verifyPurchase(pizza = false, count = 12)

    @Test fun pizzaPurchasePersistsReceiptAndOnePosition() = verifyPurchase(pizza = true, count = 1)

    @Test fun optionalCleaningQueuesOnlyTakenPhotos() = verifyCleaning(optional = true, capturedExtras = setOf(2, 5))

    @Test fun allOptionalCleaningPhotosCanBeSkipped() = verifyCleaning(optional = true)

    @Test fun unadvertisedExtensionsStayOff() = verifyCleaning(optional = false)

    @Test fun preparationReturnsToCameraWhileOffline() = verifyFormHandoff(LabReportMode.PREPARATION)

    @Test fun wasteReturnsToCameraWhileOffline() = verifyFormHandoff(LabReportMode.WASTE)

    private fun verifyFormHandoff(mode: LabReportMode) {
        prepare(pizza = false, modes = setOf("waste", "preparation"), optional = false)
        ActivityScenario.launch(MainActivity::class.java).use { camera ->
            await("main camera") { enabled(R.id.captureButton) && visible(mode.label) }
            onView(withText(mode.label)).perform(click())
            await("report camera") { enabled(R.id.captureButton) && LabReportSession(context).mode == mode }
            onView(withId(R.id.captureButton)).perform(click())
            await("report form") { enabled(R.id.labReportSubmit) }
            val draft = checkNotNull(ReportPilotAccess.pendingDraft(context, dao))
            onView(withId(R.id.labReportTitle)).perform(scrollTo(), replaceText("Рис"))
            onView(withId(R.id.labReportAmount)).perform(scrollTo(), replaceText("345"))
            if (mode == LabReportMode.WASTE) {
                onView(withId(R.id.labReportDetail)).perform(scrollTo(), replaceText("Учебный пример"))
            }
            closeSoftKeyboard()
            onView(withId(R.id.labReportResponsible)).perform(scrollTo(), click())
            onView(withText(cook.displayName)).inRoot(isPlatformPopup()).perform(click())
            onView(withId(R.id.labReportSubmit)).perform(click())
            await("main camera without delivery") { enabled(R.id.captureButton) && visible("Продукция") }
            camera.recreate()
            await("main camera after recreation") { enabled(R.id.captureButton) && visible("Продукция") }
            val queued = checkNotNull(dao.getById(draft.id))
            assertNull(queued.jobId)
            assertTrue(isPersistedForDelivery(queued))
            assertEquals(mode.wire, JSONObject(checkNotNull(queued.reportData)).getString("mode"))
            assertEquals(draft.photoPath, queued.photoPath)
            assertEquals(1, dao.getQueuedRecords().count { it.id == draft.id })
        }
    }

    private fun verifyPurchase(pizza: Boolean, count: Int) {
        val shift = prepare(pizza, setOf("waste", "preparation", "cleaning", "purchase"), optional = true)
        val key = purchaseShiftKey(context, shift)
        val person = if (pizza) cook else operator
        val goods = "Огурцы малосольные, салфетки"
        ActivityScenario.launch(MainActivity::class.java).use { camera ->
            await("purchase mode") { enabled(R.id.captureButton) && visible(cook.displayName) && visible("Закупки") }
            if (pizza) {
                onView(withText("Чистота")).check(doesNotExist())
                assertFalse(ReportPilotAccess.allowsOptionalCleaning(context))
            }
            onView(withText("Закупки")).perform(click())
            onView(withText("Создать отчёт по закупкам?")).inRoot(isDialog()).check(matches(isDisplayed()))
            onView(withId(R.id.labCleaningEntryCancel)).inRoot(isDialog()).check(matches(withText("Отмена"))).perform(click())
            await("return after canceling purchase entry") { enabled(R.id.captureButton) && visible("Закупки") }
            assertNull(dao.getPurchaseDraft(key))
            onView(withText("Закупки")).perform(click())
            onView(withId(R.id.labCleaningEntryConfirm)).inRoot(isDialog()).check(matches(withText("Начать"))).perform(click())
            await("purchase form") { enabled(R.id.labPurchaseSetupContinue) }

            assertFullForm()
            onView(withId(R.id.labPurchaseGoodsInput)).perform(scrollTo(), replaceText(goods))
            onView(withId(R.id.labPurchaseAmountInput)).perform(scrollTo(), replaceText("580,50"))
            onView(withId(R.id.labPurchaseCountInput)).perform(scrollTo(), replaceText(count.toString()))
            closeSoftKeyboard()
            onView(withId(R.id.labPurchaseResponsibleInput)).perform(scrollTo())
                .check(matches(withText("Выберите сотрудника"))).perform(click())
            onView(withText(person.displayName)).inRoot(isPlatformPopup()).perform(click())
            if (!pizza) {
                camera.recreate()
                await("purchase form after recreation") { enabled(R.id.labPurchaseSetupContinue) }
                onView(withId(R.id.labPurchaseGoodsInput)).check(matches(withText(goods)))
                onView(withId(R.id.labPurchaseAmountInput)).check(matches(withText("580,50")))
                onView(withId(R.id.labPurchaseCountInput)).check(matches(withText(count.toString())))
                onView(withId(R.id.labPurchaseResponsibleInput)).check(matches(withText(person.displayName)))
            }
            assertNull(dao.getPurchaseDraft(key))
            onView(withId(R.id.labPurchaseSetupContinue)).check(matches(withText("Отправить"))).perform(click())

            await("receipt shutter") { enabled(R.id.labPurchaseCapture) && visible("Сфотографируйте чек") }
            val draft = checkNotNull(dao.getPurchaseDraft(key))
            assertEquals(count, draft.itemCount)
            assertEquals(goods, draft.goods)
            assertEquals("580.5", draft.amount)
            assertEquals(person.id, draft.responsibleId)
            assertTrue(dao.getPurchasePhotos(draft.id).isEmpty())
            val viewfinderOrientation = if (InstrumentationRegistry.getArguments()
                    .getString("mismatchedViewfinderRotation") == "1") {
                assertMismatchedViewfinder(camera)
            } else null
            onView(withId(R.id.labPurchaseCapture)).perform(click())

            for (position in 1..count) {
                await("purchase position $position") {
                    enabled(R.id.labPurchaseCapture) && visible("Позиция $position из $count")
                }
                val prepared = dao.getPurchasePhotos(draft.id)
                assertEquals((0 until position).toList(), prepared.map { it.purchaseIndex })
                assertTrue(prepared.all { !it.queuedInUploadQueue && it.reportData == null })
                onView(withId(R.id.labPurchaseCapture)).perform(click())
            }
            await("purchase submit") { enabled(R.id.labPurchaseSubmit) }
            onView(withId(R.id.labPurchaseSubmit)).perform(click())
            await("saved purchase and main camera") { dao.getPurchaseDraft(key) == null && enabled(R.id.captureButton) }
            val photos = dao.getPurchasePhotos(draft.id)
            assertEquals((0..count).toList(), photos.map { it.purchaseIndex })
            assertTrue(photos.all(::isPersistedForDelivery))
            for ((index, photo) in photos.withIndex()) {
                val report = JSONObject(checkNotNull(photo.reportData))
                assertEquals("purchase", report.getString("mode"))
                assertEquals(draft.id, report.getString("purchaseId"))
                assertEquals(index, report.getInt("purchaseIndex"))
                assertEquals(count, report.getInt("purchaseItemCount"))
                assertEquals(goods, report.getString("purchaseGoods"))
                assertEquals("580.5", report.getString("purchaseAmount"))
                assertEquals(person.id, report.getJSONObject("responsible").getString("id"))
                if (viewfinderOrientation != null) {
                    val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(photo.photoPath, dimensions)
                    assertTrue(dimensions.outWidth > 0 && dimensions.outHeight > 0)
                    assertEquals("JPEG pixels for purchase frame $index: ${dimensions.outWidth}x${dimensions.outHeight}",
                        viewfinderOrientation == Configuration.ORIENTATION_PORTRAIT,
                        dimensions.outHeight > dimensions.outWidth)
                    assertEquals(ExifInterface.ORIENTATION_NORMAL, ExifInterface(photo.photoPath)
                        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL))
                }
            }
        }
    }

    private fun assertMismatchedViewfinder(camera: ActivityScenario<MainActivity>): Int {
        val sensed = AtomicInteger(-1)
        var displayRotation = -1
        var orientation = Configuration.ORIENTATION_UNDEFINED
        lateinit var sensor: OrientationEventListener
        camera.onActivity { activity ->
            displayRotation = checkNotNull(activity.findViewById<View>(R.id.previewView).display).rotation
            orientation = activity.resources.configuration.orientation
            sensor = object : OrientationEventListener(activity) {
                override fun onOrientationChanged(degrees: Int) {
                    sensed.set(if (degrees == ORIENTATION_UNKNOWN) -1 else UseCase.snapToSurfaceRotation(degrees))
                }
            }
            sensor.enable()
        }
        try {
            await("a physical rotation different from the viewfinder") {
                sensed.get() >= 0 && (sensed.get() - displayRotation) % 2 != 0
            }
        } finally {
            instrumentation.runOnMainSync { sensor.disable() }
        }
        return orientation
    }

    private fun verifyCleaning(optional: Boolean, capturedExtras: Set<Int> = emptySet()) {
        val modes = setOf("cleaning", "waste", "preparation") + if (optional) setOf("purchase") else emptySet()
        prepare(pizza = false, modes = modes, optional = optional)
        val reports = LabReportSession(context)
        ActivityScenario.launch(MainActivity::class.java).use { camera ->
            await("cleaning mode") { enabled(R.id.captureButton) && visible(cook.displayName) && visible("Чистота") }
            if (!optional) onView(withText("Закупки")).check(doesNotExist())
            onView(withText("Чистота")).perform(click())
            onView(withId(R.id.labCleaningEntryConfirm)).inRoot(isDialog()).perform(click())
            await("cleaning reminder") { enabled(R.id.labCleaningReminderStart) }
            onView(withId(R.id.labCleaningReminderStart)).perform(click())
            for (title in LabCleaningChecklist.items) {
                await(title) { enabled(R.id.labCleaningCapture) && visible(title) }
                onView(withId(R.id.labCleaningSkip)).check(matches(not(isDisplayed())))
                onView(withId(R.id.labCleaningCapture)).perform(click())
            }

            val expected = (1..20).toList() + capturedExtras.sorted().map { 20 + it }
            if (optional) {
                for (slot in 1..5) {
                    val action = if (slot in capturedExtras) R.id.labCleaningCapture else R.id.labCleaningSkip
                    await("optional slot $slot") { enabled(action) && visible("Дополнительное фото $slot") }
                    onView(withId(action)).perform(click())
                }
            }
            await("cleaning ready") { enabled(R.id.labCleaningFinish) }
            onView(withId(R.id.labCleaningSkip)).check(matches(not(isDisplayed())))
            val cleaning = checkNotNull(reports.cleaning())
            assertEquals(if (optional) 25 else 20, cleaning.totalSteps)
            assertEquals(expected.size, cleaning.expectedPhotos)
            assertEquals(expected.last(), cleaning.lastPhotoStep)
            onView(withId(R.id.labCleaningFinish)).perform(click())
            await("captured cleaning photos released") {
                dao.getCleaningPhotos(cleaning.id).let { it.size == expected.size && it.all(::isPersistedForDelivery) }
            }
            await("main camera before MAX delivery") { enabled(R.id.captureButton) && visible("Продукция") }
            camera.recreate()
            await("main camera after recreation") { enabled(R.id.captureButton) && visible("Продукция") }
            val shiftKey = cleaning.shiftKey
            val operators = setOf(operator.id)
            val reopened = LabReportSession(context)
            val state = reopened.cameraState(true, shiftKey, operators)
            assertEquals(LabReportMode.PRODUCT, state.mode)
            assertTrue(state.cleaningPending)
            assertFalse(reopened.enterCleaning(shiftKey, operators))
            assertFalse(reopened.enterCleaning(shiftKey.substringBeforeLast('|') + "|updated-shift", operators))
            assertFalse(reopened.finishCleaning())
            val photos = dao.getCleaningPhotos(cleaning.id)
            assertTrue(photos.all { it.jobId == null })
            assertEquals(expected, photos.map { it.cleaningStep })
            for ((photo, index) in photos.zip(expected)) {
                val report = JSONObject(checkNotNull(photo.reportData))
                assertEquals("cleaning", report.getString("mode"))
                assertEquals(cleaning.id, report.getString("checklistId"))
                assertEquals(index, report.getInt("checklistIndex"))
                assertEquals(operator.id, report.getJSONObject("responsible").getString("id"))
            }
            val history = HistoryRow.group(PhotoHistoryStore.list(context)).single { it.id == "cleaning:${cleaning.id}" }
            assertEquals(expected.size, history.photos.size)
            assertEquals(0, history.deliveredCount)
            onView(withId(R.id.captureButton)).perform(click())
            await("a new product photo while cleaning is queued") {
                dao.getQueuedRecords().any { it.reportData == null && it.photoContext != null &&
                    it.captureDeviceUuid == photos.first().captureDeviceUuid && File(it.photoPath).isFile }
            }
            if (capturedExtras.isNotEmpty()) {
                ActivityScenario.launch(HistoryActivity::class.java).use {
                    await("grouped report progress") { visible("Доставлено 0 из ${expected.size}") }
                    onView(withText("Доставлено 0 из ${expected.size}")).perform(click())
                    onView(withText(startsWith("Чистота · Холодильник 1 ·"))).inRoot(isDialog()).perform(click())
                    onView(withId(R.id.ivFullscreenPhoto)).check(matches(isDisplayed()))
                    onView(withId(R.id.btnCloseViewer)).perform(click())
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun assertFullForm() {
        onView(withId(R.id.labPurchaseSetupForm)).check { view, error ->
            if (error != null) throw error
            val form = checkNotNull(view)
            val decor = form.rootView
            val window = decor.layoutParams as WindowManager.LayoutParams
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, window.width)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, window.height)
            assertEquals(PixelFormat.OPAQUE, form.background?.opacity)
            assertNull(decor.findViewById<View>(R.id.previewView))
        }
    }

    private fun prepare(pizza: Boolean, modes: Set<String>, optional: Boolean): CachedCookShift {
        assumeTrue(BuildConfig.BUILD_TYPE == "localtest" &&
            InstrumentationRegistry.getArguments().getString("isolatedPilotCamera") == "1")
        assertEquals("com.example.photovchistotu.localtest", BuildConfig.APPLICATION_ID)
        val device = "pilot-camera-" + UUID.randomUUID()
        val mode = if (pizza) AppPrefs.DEVICE_MODE_PIZZA else AppPrefs.DEVICE_MODE_MAIN
        val automation = instrumentation.uiAutomation
        automation.grantRuntimePermission(context.packageName, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            automation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        assertTrue(context.getSharedPreferences(AppPrefs.PREFS, Context.MODE_PRIVATE).edit()
            .putString(AppPrefs.KEY_BACKEND_URL, "http://127.0.0.1:18433")
            .putString(AppPrefs.KEY_CITY, "Тест")
            .putString(AppPrefs.KEY_DEVICE_UUID, device)
            .putString(AppPrefs.KEY_MODE_CONFIRMED_DEVICE, device)
            .putString(AppPrefs.KEY_DEVICE_MODE, mode)
            .commit())
        val local = CookLocalSession.preferences(context)
        assertTrue(local.edit().putBoolean("workflow_enabled", true).commit())
        val now = ZonedDateTime.now(ZoneId.of("Europe/Moscow"))
        val binding = CookBinding("fixture-pilot", 1, now.zone.id)
        val operators = if (pizza) emptyList() else listOf(operator.id)
        val people = if (pizza) listOf(cook) else listOf(cook, operator)
        val shift = CookShift("fixture-shift", 1, binding.branchRef, now.toLocalDate().toString(), now.zone.id,
            now.minusSeconds(1).toOffsetDateTime().toString(), listOf(cook.id), operators, cook.id)
        val snapshot = CachedCookShift(binding, shift, people)
        assertTrue(CookDeviceRosterCache(local).save(binding, people))
        assertTrue(CookLocalSession.cache(context).save(snapshot))
        ReportPilotAccess.remember(context, mode, CookCapabilities(
            roster = true, shift = true, photoContext = true, photoReportModes = modes,
            photoReportOptionalCleaningPhotos = optional,
        ))
        return snapshot
    }

    private fun isPersistedForDelivery(photo: PhotoRecordEntity): Boolean =
        (photo.queuedInUploadQueue || photo.jobId != null) && photo.photoContext != null && File(photo.photoPath).isFile

    private fun enabled(id: Int) = runCatching {
        onView(withId(id)).check(matches(allOf(isDisplayed(), isEnabled())))
    }.isSuccess

    private fun visible(text: String) = runCatching {
        onView(withText(text)).check(matches(isDisplayed()))
    }.isSuccess

    private fun await(step: String, predicate: () -> Boolean) {
        val until = SystemClock.elapsedRealtime() + 20_000
        while (SystemClock.elapsedRealtime() < until) {
            if (predicate()) return
            SystemClock.sleep(120)
        }
        assertTrue("The camera did not reach $step", predicate())
    }
}
