package com.example.simplephotouploader

import org.junit.Assert.assertEquals
import org.junit.Test

class CookDuplicateTest {
    private val first = CookEmployee("a", "Тестова Алёна", listOf("trainee"))
    private val second = first.copy(id = "b", displayName = "Тестова Алёна Олеговна")

    @Test fun offerExistingIncludingOfflineSpellingAndOptionalPatronymic() {
        assertEquals(listOf(first), CookEmployeeLabels.candidates(" ТЕСТОВА   Алена ", listOf(first)))
        assertEquals(listOf(first), CookEmployeeLabels.candidates(second.displayName, listOf(first)))
        assertEquals(listOf(second), CookEmployeeLabels.candidates(first.displayName, listOf(second)))
        assertEquals(emptyList<CookEmployee>(), CookEmployeeLabels.candidates("Тестова Алёна Игоревна", listOf(second)))
        assertEquals(emptyList<CookEmployee>(), CookEmployeeLabels.candidates("Тестова А.", listOf(second)))
    }

    @Test fun neverGuessBetweenNamesakes() {
        val people = listOf(first, second)
        assertEquals(people, CookEmployeeLabels.candidates("Тестова Алёна", people))
        assertEquals(emptyList<CookEmployee>(), CookEmployeeLabels.candidates("", people))
    }
}
