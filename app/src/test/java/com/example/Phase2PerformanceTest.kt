package com.example

import com.example.data.HyperScaleLimits
import com.example.data.OrderArchiveBucket
import com.example.data.Phase2PerfDefaults
import com.example.data.Phase2PerfEngine
import com.example.data.ScaledImageDimensions
import com.example.data.SingleFlightTtlCache
import com.example.ui.components.DebounceDefaults
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger

class Phase2PerformanceTest {

    @Test
    fun defaults_alignToPhase2Specification() {
        assertEquals(50, Phase2PerfDefaults.TABLE_PAGE_SIZE)
        assertEquals(50, HyperScaleLimits.PAGE_SIZE)
        assertEquals(100, HyperScaleLimits.LIVE_WINDOW_LOGS)
        assertEquals(300L, DebounceDefaults.SEARCH_DEBOUNCE_MS)
        assertEquals(30, Phase2PerfDefaults.ARCHIVE_AFTER_DISPATCH_DAYS)
        assertEquals(1280, Phase2PerfDefaults.WEBP_MAX_DIMENSION_PX)
    }

    @Test
    fun singleFlightCache_coalescesConcurrentLoadsAndFallsBackToStaleOnError() = runBlocking {
        val cache = SingleFlightTtlCache<String>(
            defaultTtlMs = 1_000L,
            staleWhileErrorMs = 5_000L,
            maxEntries = 2
        )
        val calls = AtomicInteger(0)
        val deferred = (1..5).map {
            async {
                cache.getOrLoad("rollups:global", nowMs = 1_000L) {
                    val n = calls.incrementAndGet()
                    delay(25)
                    "value-$n"
                }
            }
        }
        val results = deferred.awaitAll()
        assertEquals(1, calls.get())
        assertTrue(results.all { it == "value-1" })

        val fresh = cache.getOrLoad("rollups:global", nowMs = 1_500L) {
            calls.incrementAndGet()
            "value-2"
        }
        assertEquals("value-1", fresh)
        assertEquals(1, calls.get())

        val stale = cache.getOrLoad("rollups:global", nowMs = 3_000L) {
            throw IllegalStateException("offline")
        }
        assertEquals("value-1", stale)

        var threw = false
        try {
            cache.getOrLoad("rollups:global", nowMs = 9_000L) {
                throw IllegalStateException("still offline")
            }
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)

        cache.set("k1", "v1", ttlMs = 10_000L, nowMs = 1_000L)
        cache.set("k2", "v2", ttlMs = 10_000L, nowMs = 1_000L)
        assertEquals("v1", cache.getFresh("k1", 1_000L))
        cache.set("k3", "v3", ttlMs = 10_000L, nowMs = 1_000L)
        assertNull(cache.getFresh("k2", 1_000L))
        assertEquals("v1", cache.getFresh("k1", 1_000L))
        assertEquals("v3", cache.getFresh("k3", 1_000L))
        assertEquals(2, cache.invalidatePrefix("k"))
    }

    @Test
    fun archivePolicy_enforcesExact30DayPostDispatchRule() {
        val nowMs = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 28, 12, 0, 0)
        }.timeInMillis

        assertNotNull(Phase2PerfEngine.parseDateToUtcDayMs("2026-11-28"))
        assertNotNull(Phase2PerfEngine.parseDateToUtcDayMs("28-11-2026"))
        assertNull(Phase2PerfEngine.parseDateToUtcDayMs("2026-02-30"))
        assertNull(Phase2PerfEngine.parseDateToUtcDayMs(""))

        val active = Phase2PerfEngine.evaluateOrderArchiveStatus(
            isFullyCompleted = false,
            dispatchDates = listOf("2026-01-01"),
            nowMs = nowMs
        )
        assertEquals(OrderArchiveBucket.ACTIVE, active.bucket)
        assertFalse(active.isArchived)

        val noDisp = Phase2PerfEngine.evaluateOrderArchiveStatus(
            isFullyCompleted = true,
            dispatchDates = emptyList(),
            nowMs = nowMs
        )
        assertEquals(OrderArchiveBucket.COMPLETED_RECENT, noDisp.bucket)
        assertFalse(noDisp.isArchived)

        val day29 = Phase2PerfEngine.evaluateOrderArchiveStatus(
            isFullyCompleted = true,
            dispatchDates = listOf("2026-11-29"),
            nowMs = nowMs
        )
        assertEquals(OrderArchiveBucket.COMPLETED_RECENT, day29.bucket)
        assertEquals(29, day29.daysSinceLastDispatch)
        assertEquals(1, day29.daysUntilArchive)

        val day30 = Phase2PerfEngine.evaluateOrderArchiveStatus(
            isFullyCompleted = true,
            dispatchDates = listOf("28-11-2026"),
            nowMs = nowMs
        )
        assertEquals(OrderArchiveBucket.ARCHIVED, day30.bucket)
        assertTrue(day30.isArchived)
        assertEquals(30, day30.daysSinceLastDispatch)
        assertEquals(0, day30.daysUntilArchive)

        val multi = Phase2PerfEngine.evaluateOrderArchiveStatus(
            isFullyCompleted = true,
            dispatchDates = listOf("2026-09-01", "2026-12-20", "2026-10-15"),
            nowMs = nowMs
        )
        assertEquals("2026-12-20", multi.lastDispatchDate)
        assertFalse(multi.isArchived)
        assertEquals(8, multi.daysSinceLastDispatch)
    }

    @Test
    fun paginationAndImageScaling_handleBoundsAccurately() {
        val empty = Phase2PerfEngine.computePaginationSlice(0, 1)
        assertEquals(1, empty.totalPages)
        assertEquals(0, empty.displayStart)
        assertEquals(0, empty.displayEnd)

        val clamped = Phase2PerfEngine.computePaginationSlice(125, 99)
        assertEquals(3, clamped.page)
        assertEquals(3, clamped.totalPages)
        assertEquals(100, clamped.startIndex)
        assertEquals(125, clamped.endIndex)
        assertEquals(101, clamped.displayStart)
        assertEquals(125, clamped.displayEnd)

        assertEquals(ScaledImageDimensions(800, 600, false), Phase2PerfEngine.computeScaledImageDimensions(800, 600))
        assertEquals(ScaledImageDimensions(1280, 640, true), Phase2PerfEngine.computeScaledImageDimensions(2560, 1280))
        assertEquals(ScaledImageDimensions(640, 1280, true), Phase2PerfEngine.computeScaledImageDimensions(1920, 3840))
    }
}
