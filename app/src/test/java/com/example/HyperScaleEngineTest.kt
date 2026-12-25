package com.example

import com.example.data.CollectionWindowMeta
import com.example.data.ErpRollupRecord
import com.example.data.HyperScaleEngine
import com.example.data.HyperScaleLimits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HyperScaleEngineTest {

    private data class SyntheticRow(val id: String, val name: String, val code: String)

    @Test
    fun `mergeBoundedWindow enforces strict LRU RAM ceiling across 50000 synthetic rows`() {
        val liveTail = (0 until 300).map { SyntheticRow("id-$it", "Valve $it", "V-$it") }
        val pagedHistory = (250 until 50_250).map { SyntheticRow("id-$it", "Valve $it", "V-$it") }

        val startedNs = System.nanoTime()
        val (merged, capped) = HyperScaleEngine.mergeBoundedWindow(
            liveTail = liveTail,
            pagedHistory = pagedHistory,
            idOf = { it.id }
        )
        val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L

        assertTrue(capped)
        assertEquals(HyperScaleLimits.MAX_IN_MEMORY_ROWS_PER_COLLECTION, merged.size)
        assertEquals("id-0", merged.first().id)
        assertEquals("id-299", merged[299].id)
        assertEquals("id-300", merged[300].id)
        assertTrue("Expected fast merge < 400ms, got ${elapsedMs}ms", elapsedMs < 400L)
    }

    @Test
    fun `formatCompactScaleCount handles up to 10 trillion plus entries without overflow`() {
        assertEquals("0", HyperScaleEngine.formatCompactScaleCount(0L))
        assertEquals("950", HyperScaleEngine.formatCompactScaleCount(950L))
        assertEquals("14.5K", HyperScaleEngine.formatCompactScaleCount(14_500L))
        assertEquals("2.34M", HyperScaleEngine.formatCompactScaleCount(2_340_000L))
        assertEquals("9.87B", HyperScaleEngine.formatCompactScaleCount(9_870_000_000L))
        assertEquals("10.50T", HyperScaleEngine.formatCompactScaleCount(10_500_000_000_000L))
    }

    @Test
    fun `effectiveTotalCount and buildWindowBannerText display multi-trillion counts accurately`() {
        val rollup = ErpRollupRecord(
            id = "global_counters",
            rollupScope = "GLOBAL",
            counts = mapOf("audit_logs" to 10_400_000_000_000L)
        )
        val total = HyperScaleEngine.effectiveTotalCount(
            collectionName = "audit_logs",
            loadedCount = 250,
            rollup = rollup,
            serverExactCount = 10_400_000_000_000L
        )
        assertEquals(10_400_000_000_000L, total)

        val banner = HyperScaleEngine.buildWindowBannerText(
            CollectionWindowMeta(
                collectionName = "audit_logs",
                liveLoadedCount = 250,
                pagedExtraCount = 950,
                totalServerCount = total,
                hasMore = true,
                memoryCapped = true
            )
        )
        assertEquals("Loaded 1200 of 10.40T entries (LRU RAM Cap Active)", banner)
    }

    @Test
    fun `buildNormalizedLookup runs O(N) lookup across 50000 items rapidly`() {
        val records = (0 until 50_000).map { SyntheticRow("id-$it", "25mm Gate Valve $it", "GV-$it") }
        val startedNs = System.nanoTime()
        val lookup = HyperScaleEngine.buildNormalizedLookup(
            records = records,
            primaryKey = { it.name },
            secondaryKey = { it.code }
        )
        val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L

        assertEquals("id-49999", lookup["25mm gate valve 49999"]?.id)
        assertEquals("id-12345", lookup["gv-12345"]?.id)
        assertTrue("Expected fast O(N) lookup < 500ms, got ${elapsedMs}ms", elapsedMs < 500L)
    }

    @Test
    fun `mapInCooperativeChunks transforms 2500 rows with cooperative yields`() = runBlocking {
        val source = (0 until 2_500).toList()
        val out = HyperScaleEngine.mapInCooperativeChunks(source, chunkSize = 400) { "row-$it" }
        assertEquals(2_500, out.size)
        assertEquals("row-0", out.first())
        assertEquals("row-2499", out.last())
    }

    @Test
    fun `HyperScaleLimits respects query window limits and Firestore index guards`() {
        assertEquals(HyperScaleLimits.LIVE_WINDOW_LOGS, HyperScaleLimits.liveWindowLimitFor("audit_logs"))
        assertEquals(HyperScaleLimits.LIVE_WINDOW_TXNS, HyperScaleLimits.liveWindowLimitFor("purchase_orders"))
        assertEquals(HyperScaleLimits.LIVE_WINDOW_MASTERS, HyperScaleLimits.liveWindowLimitFor("items"))
        assertEquals(HyperScaleLimits.LIVE_WINDOW_CONFIG, HyperScaleLimits.liveWindowLimitFor("config_masters"))

        assertTrue(HyperScaleLimits.supportsSingleFieldOrderByUpdatedAt("audit_logs", hasWhereClause = false))
        assertFalse(HyperScaleLimits.supportsSingleFieldOrderByUpdatedAt("team_messages", hasWhereClause = true))
        assertFalse(HyperScaleLimits.supportsSingleFieldOrderByUpdatedAt("company_info", hasWhereClause = false))
    }
}
