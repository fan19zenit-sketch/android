package com.example.simplephotouploader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraAuthorRowTest {
    @Test fun keepsEveryEmployeeInOrderWithoutAnOverflowButton() {
        for (size in 1..10) {
            val people = (1..size).toList()
            val rows = cameraAuthorRows(people)
            assertEquals(people, rows.flatten())
            assertTrue(rows.size in 1..3)
            assertTrue(rows.all { it.size <= 4 })
            assertTrue(rows.maxOf { it.size } - rows.minOf { it.size } <= 1)
        }
        assertTrue(cameraAuthorRows(emptyList<Int>()).isEmpty())
    }
}
