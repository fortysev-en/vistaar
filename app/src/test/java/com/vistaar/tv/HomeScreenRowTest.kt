package com.vistaar.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeScreenRowTest {
    @Test fun firstPublishAddsEverythingInOrder() {
        val p = HomeScreenRow.plan(emptyList(), listOf(3, -1, 2))
        assertEquals(listOf(3L, -1L, 2L), p.add); assertEquals(emptyMap<Long, Long>(), p.update); assertEquals(emptyList<Long>(), p.delete)
    }

    @Test fun keptCardsAreUpdatedInPlaceAndDroppedOnesDeleted() {
        val p = HomeScreenRow.plan(listOf(1L to 10L, 2L to 11L), listOf(2, 5))
        assertEquals(listOf(5L), p.add); assertEquals(mapOf(2L to 11L), p.update); assertEquals(listOf(10L), p.delete)
    }

    @Test fun duplicateAndUnreadableRowsAreCleanedUp() {
        val p = HomeScreenRow.plan(listOf(1L to 10L, 1L to 11L, null to 12L), listOf(1))
        assertEquals(mapOf(1L to 10L), p.update); assertEquals(listOf(11L, 12L), p.delete)
    }

    @Test fun cardFileNamesAreSafeAndChangeWithTheLogo() {
        listOf(5L, -5043960046811816498L).forEach { assertTrue(CardArt.validName(CardArt.name(it, "A", "x"))) }
        assertNotEquals(CardArt.name(5, "A", "x"), CardArt.name(5, "A", "y"))
        listOf("../shared_prefs/vistaar.xml", "a.xml", "", null).forEach { assertFalse(CardArt.validName(it)) }
    }

    @Test fun signatureNoticesOrderAndNames() {
        val a = HomeScreenRow.Card(1, "One", "x"); val b = HomeScreenRow.Card(2, "Two", "y")
        assertNotEquals(HomeScreenRow.signature(listOf(a, b)), HomeScreenRow.signature(listOf(b, a)))
        assertNotEquals(HomeScreenRow.signature(listOf(a)), HomeScreenRow.signature(listOf(HomeScreenRow.Card(1, "Uno", "x"))))
    }
}
