package com.vistaar.tv

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CustomEpgTest {
    private fun utc(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int) = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(y, mo - 1, d, h, mi, s)
    }.timeInMillis

    @Test fun parsesUtcAndOffsetTimes() {
        assertEquals(utc(2026, 12, 18, 3, 0, 0), xmltvTime("20261218030000 +0000"))
        // +05:30 local is 05:30 ahead of UTC, so the UTC instant is 5:30 earlier
        assertEquals(utc(2026, 12, 18, 3, 0, 0), xmltvTime("20261218083000 +0530"))
        // -05:00 local is behind UTC, so the UTC instant is 5h later
        assertEquals(utc(2026, 12, 18, 3, 0, 0), xmltvTime("20261217220000 -0500"))
    }

    @Test fun malformedOrMissingTimeBecomesZero() {
        assertEquals(0L, xmltvTime(null))
        assertEquals(0L, xmltvTime("not-a-time"))
    }
}
