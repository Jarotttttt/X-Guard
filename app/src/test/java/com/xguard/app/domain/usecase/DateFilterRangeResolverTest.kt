package com.xguard.app.domain.usecase

import com.xguard.app.core.common.Clock
import com.xguard.app.domain.model.DateFilter
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DateFilterRangeResolverTest {

    private val jakartaZone: ZoneId = ZoneId.of("Asia/Jakarta")

    @Test
    fun `resolve All returns null startMillis and null endMillis`() {
        val resolver = DateFilterRangeResolver(
            clock = FakeClock(Instant.parse("2026-12-07T12:00:00Z").toEpochMilli()),
            zoneId = jakartaZone,
        )

        val range = resolver.resolve(DateFilter.All)

        assertNull(range.startMillis)
        assertNull(range.endMillis)
    }

    @Test
    fun `resolve Today spans local 00_00_00_000 through 23_59_59_999 even when UTC date differs`() {
        // 2026-12-07T20:00:00Z is 2026-12-08T03:00:00+07:00 (Dec 8 in Asia/Jakarta)
        val now = Instant.parse("2026-12-07T20:00:00Z").toEpochMilli()
        val resolver = DateFilterRangeResolver(
            clock = FakeClock(now),
            zoneId = jakartaZone,
        )

        val range = resolver.resolve(DateFilter.Today)

        val expectedStart = ZonedDateTime.of(2026, 12, 8, 0, 0, 0, 0, jakartaZone)
            .toInstant()
            .toEpochMilli()
        val expectedEnd = ZonedDateTime.of(2026, 12, 8, 23, 59, 59, 999_000_000, jakartaZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(TimeRange(expectedStart, expectedEnd), range)
        assertEquals(86_399_999L, range.endMillis!! - range.startMillis!!)
    }

    @Test
    fun `resolve Today respects DST transition day boundaries`() {
        val newYorkZone = ZoneId.of("America/New_York")
        // 2026-11-01 is US fall-back DST day (25 hours long)
        val now = ZonedDateTime.of(2026, 11, 1, 14, 30, 0, 0, newYorkZone)
            .toInstant()
            .toEpochMilli()
        val resolver = DateFilterRangeResolver(
            clock = FakeClock(now),
            zoneId = newYorkZone,
        )

        val range = resolver.resolve(DateFilter.Today)

        val expectedStart = ZonedDateTime.of(2026, 11, 1, 0, 0, 0, 0, newYorkZone)
            .toInstant()
            .toEpochMilli()
        val expectedEnd = ZonedDateTime.of(2026, 11, 2, 0, 0, 0, 0, newYorkZone)
            .toInstant()
            .toEpochMilli() - 1L

        assertEquals(TimeRange(expectedStart, expectedEnd), range)
        assertEquals(25L * 3_600_000L - 1L, range.endMillis!! - range.startMillis!!)
    }

    @Test
    fun `resolve Last7Days and Last30Days compute open-ended rolling windows starting 7 and 30 days ago`() {
        val now = Instant.parse("2026-12-07T15:30:45.123Z").toEpochMilli()
        val resolver = DateFilterRangeResolver(
            clock = FakeClock(now),
            zoneId = jakartaZone,
        )

        val last7Days = resolver.resolve(DateFilter.Last7Days)
        val last30Days = resolver.resolve(DateFilter.Last30Days)

        assertEquals(TimeRange(now - 7L * 86_400_000L, null), last7Days)
        assertNull(last7Days.endMillis)
        assertEquals(TimeRange(now - 30L * 86_400_000L, null), last30Days)
        assertNull(last30Days.endMillis)
    }

    @Test
    fun `resolve CustomRange converts UTC midnight picker dates to local start through end of day`() {
        val resolver = DateFilterRangeResolver(
            clock = FakeClock(0L),
            zoneId = jakartaZone,
        )
        val pickerStartUtc = Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()
        val pickerEndUtc = Instant.parse("2026-12-05T00:00:00Z").toEpochMilli()

        val range = resolver.resolve(DateFilter.CustomRange(pickerStartUtc, pickerEndUtc))

        val expectedStart = ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, jakartaZone)
            .toInstant()
            .toEpochMilli()
        val expectedEnd = ZonedDateTime.of(2026, 12, 5, 23, 59, 59, 999_000_000, jakartaZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(TimeRange(expectedStart, expectedEnd), range)
    }

    @Test
    fun `resolve CustomRange preserves calendar date in negative UTC offset zones`() {
        val newYorkZone = ZoneId.of("America/New_York")
        val resolver = DateFilterRangeResolver(
            clock = FakeClock(0L),
            zoneId = newYorkZone,
        )
        val pickerStartUtc = Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()
        val pickerEndUtc = Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()

        val range = resolver.resolve(DateFilter.CustomRange(pickerStartUtc, pickerEndUtc))

        val expectedStart = ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, newYorkZone)
            .toInstant()
            .toEpochMilli()
        val expectedEnd = ZonedDateTime.of(2026, 12, 1, 23, 59, 59, 999_000_000, newYorkZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(TimeRange(expectedStart, expectedEnd), range)
    }

    @Test
    fun `resolve CustomRange normalizes swapped endpoints and single day range`() {
        val resolver = DateFilterRangeResolver(
            clock = FakeClock(0L),
            zoneId = jakartaZone,
        )
        val dec01Utc = Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()
        val dec05Utc = Instant.parse("2026-12-05T00:00:00Z").toEpochMilli()

        val normalRange = resolver.resolve(DateFilter.CustomRange(dec01Utc, dec05Utc))
        val swappedRange = resolver.resolve(DateFilter.CustomRange(dec05Utc, dec01Utc))

        assertEquals(normalRange, swappedRange)

        val singleDayUtc = Instant.parse("2026-12-03T00:00:00Z").toEpochMilli()
        val singleDayRange = resolver.resolve(DateFilter.CustomRange(singleDayUtc, singleDayUtc))
        val expectedStart = ZonedDateTime.of(2026, 12, 3, 0, 0, 0, 0, jakartaZone)
            .toInstant()
            .toEpochMilli()
        val expectedEnd = ZonedDateTime.of(2026, 12, 3, 23, 59, 59, 999_000_000, jakartaZone)
            .toInstant()
            .toEpochMilli()

        assertEquals(TimeRange(expectedStart, expectedEnd), singleDayRange)
        assertEquals(86_399_999L, singleDayRange.endMillis!! - singleDayRange.startMillis!!)
    }

    private class FakeClock(private val now: Long) : Clock {
        override fun nowMillis(): Long = now
    }
}
