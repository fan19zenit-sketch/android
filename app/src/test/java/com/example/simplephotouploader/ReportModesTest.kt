package com.example.simplephotouploader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportModesTest {
    private val ready = CookCapabilities(roster = true, shift = true, photoContext = true)
    private val forms = setOf(LabReportMode.PREPARATION, LabReportMode.WASTE)

    @Test fun onlyServerAllowedModesAppear() {
        val caps = ready.copy(photoReportModes = setOf("waste", "preparation", "future-mode"))
        assertEquals(forms, ReportPilotAccess.modesFrom(caps, pizza = false))
    }

    @Test fun pizzaNeverGetsCleaningEvenIfServerOffersIt() {
        val caps = ready.copy(photoReportModes = setOf("waste", "preparation", "cleaning"))
        assertEquals(forms, ReportPilotAccess.modesFrom(caps, pizza = true))
        assertEquals(forms + LabReportMode.CLEANING, ReportPilotAccess.modesFrom(caps, pizza = false))
    }

    @Test fun purchaseRequiresAnExplicitOfferOnEitherPhone() {
        val legacy = ready.copy(photoReports = true)
        assertEquals(forms + LabReportMode.CLEANING, ReportPilotAccess.modesFrom(legacy, pizza = false))
        assertEquals(forms, ReportPilotAccess.modesFrom(legacy, pizza = true))
        val current = legacy.copy(photoReportModes = setOf("purchase", "cleaning"))
        assertEquals(setOf(LabReportMode.PURCHASE, LabReportMode.CLEANING),
            ReportPilotAccess.modesFrom(current, pizza = false))
        assertEquals(setOf(LabReportMode.PURCHASE), ReportPilotAccess.modesFrom(current, pizza = true))
    }

    @Test fun emptyListOverridesOldFlagAndMissingAttributionDisablesReports() {
        val caps = ready.copy(photoReports = true, photoReportModes = emptySet())
        assertEquals(emptySet<LabReportMode>(), ReportPilotAccess.modesFrom(caps, pizza = false))
        assertEquals(emptySet<LabReportMode>(), ReportPilotAccess.modesFrom(caps.copy(
            photoContext = false, photoReportModes = setOf("waste")), pizza = false))
    }
}
