package com.example

import com.example.data.AppSettingsEngine
import com.example.data.CloudStorageManager
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StorageBackupParityTest {

    @Test
    fun extractRestoreEntriesSupportsObjectMapAndArraySchemasWithoutLeakingMetaId() {
        val objectMap = JSONObject().apply {
            put("item_1", JSONObject().apply {
                put("_id", "item_1")
                put("itemCode", "GV-100")
                put("itemName", "Gate Valve")
            })
            put("item_2", JSONObject().apply {
                put("itemCode", "GV-200")
                put("itemName", "Globe Valve")
            })
        }
        val mapEntries = CloudStorageManager.extractRestoreEntries("items", objectMap)
        assertEquals(2, mapEntries.size)
        assertEquals("item_1", mapEntries[0].first)
        assertFalse(mapEntries[0].second.containsKey("_id"))
        assertEquals("GV-100", mapEntries[0].second["itemCode"])

        val arrayRows = JSONArray().apply {
            put(JSONObject().apply {
                put("_id", "p_1")
                put("companyName", "Alpha Valves")
            })
            put(JSONObject().apply {
                put("id", "p_2")
                put("companyName", "Beta Castings")
            })
            put(JSONObject().apply {
                put("companyName", "Gamma Seals")
            })
        }
        val arrEntries = CloudStorageManager.extractRestoreEntries("parties", arrayRows)
        assertEquals(3, arrEntries.size)
        assertEquals("p_1", arrEntries[0].first)
        assertFalse(arrEntries[0].second.containsKey("_id"))
        assertEquals("p_2", arrEntries[1].first)
        assertEquals("parties_rst_3", arrEntries[2].first)
    }

    @Test
    fun roundTripObjectMapExportPreviewVerifyAndExtractRestore() {
        val bundle = JSONObject().apply {
            put("app", "GVPL Nexus ERP")
            put("schemaVersion", 2)
            put("workspaceId", "gvpl_main")
            put("exportedAt", "2026-12-30T00:00:00Z")
            put("collections", JSONObject().apply {
                put("items", JSONObject().apply {
                    put("i1", JSONObject().apply {
                        put("itemCode", "FG-01")
                        put("itemName", "Ball Valve")
                    })
                })
                put("parties", JSONArray().apply {
                    put(JSONObject().apply {
                        put("_id", "pt1")
                        put("companyName", "Delta Petrochem")
                    })
                })
            })
        }.toString()

        val preview = AppSettingsEngine.parseBackupPreview(bundle)
        assertTrue(preview.ok)
        assertEquals(2, preview.totalDocuments)

        val integrity = AppSettingsEngine.verifyBackupBundleIntegrity(bundle)
        assertTrue(integrity.valid)
        assertEquals(2, integrity.totalDocuments)
        assertEquals(2, integrity.verifiedCollections)

        val root = JSONObject(bundle).getJSONObject("collections")
        val itemEntries = CloudStorageManager.extractRestoreEntries("items", root.get("items"))
        val partyEntries = CloudStorageManager.extractRestoreEntries("parties", root.get("parties"))
        assertEquals("i1", itemEntries.single().first)
        assertEquals("pt1", partyEntries.single().first)
    }

    @Test
    fun transientStorageErrorClassifierAndFailureSummaryDistinguishAuthVsNetwork() {
        val deniedEx = FirebaseFirestoreException("Permission denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
        val unauthEx = FirebaseFirestoreException("Unauthenticated", FirebaseFirestoreException.Code.UNAUTHENTICATED)
        val unavailEx = FirebaseFirestoreException("Service unavailable", FirebaseFirestoreException.Code.UNAVAILABLE)
        val deadlineEx = FirebaseFirestoreException("Deadline exceeded", FirebaseFirestoreException.Code.DEADLINE_EXCEEDED)

        assertFalse(CloudStorageManager.isTransientStorageError(deniedEx))
        assertFalse(CloudStorageManager.isTransientStorageError(unauthEx))
        assertFalse(CloudStorageManager.isTransientStorageError(RuntimeException("MISSING or insufficient permissions")))

        assertTrue(CloudStorageManager.isTransientStorageError(unavailEx))
        assertTrue(CloudStorageManager.isTransientStorageError(deadlineEx))
        assertTrue(CloudStorageManager.isTransientStorageError(RuntimeException("network timeout while reading collection")))

        val summary = CloudStorageManager.summarizeFailures(
            linkedMapOf(
                "items" to "PERMISSION_DENIED",
                "parties" to "NETWORK_UNAVAILABLE",
                "prcs" to "DEADLINE_EXCEEDED",
                "sales_docs" to "UNAVAILABLE",
                "qc_records" to "TIMEOUT"
            )
        )
        assertTrue(summary.contains("Failed collections (5):"))
        assertTrue(summary.contains("items: PERMISSION_DENIED"))
        assertTrue(summary.contains("(+1 more)"))
    }

    @Test
    fun v4EnvelopeWithSystemCountersAndErpRollupsPassesPreviewVerifyAndRestore() {
        val v4Bundle = JSONObject().apply {
            put("app", "GVPL Nexus ERP")
            put("schemaVersion", "GVPL_NEXUS_BACKUP_V4")
            put("workspaceId", "gvpl_main")
            put("exportedAt", "2026-12-30T00:00:00Z")
            put("collections", JSONObject().apply {
                put("system_counters", JSONObject().apply {
                    put("valve_serial_counter", JSONObject().apply {
                        put("prefix", "GVPL-")
                        put("lastSeq", 42)
                    })
                })
                put("erp_rollups", JSONObject().apply {
                    put("fy_26_27", JSONObject().apply {
                        put("totalSales", 150000.0)
                    })
                })
            })
        }.toString()

        val preview = AppSettingsEngine.parseBackupPreview(v4Bundle)
        assertTrue(preview.ok)
        assertEquals("GVPL_NEXUS_BACKUP_V4", preview.schemaVersion)
        assertEquals(2, preview.totalDocuments)
        assertTrue(preview.warnings.isEmpty())

        val integrity = AppSettingsEngine.verifyBackupBundleIntegrity(v4Bundle)
        assertTrue(integrity.valid)
        assertEquals(2, integrity.totalDocuments)
        assertEquals(2, integrity.verifiedCollections)

        val cols = JSONObject(v4Bundle).getJSONObject("collections")
        assertEquals("valve_serial_counter", CloudStorageManager.extractRestoreEntries("system_counters", cols.get("system_counters")).single().first)
        assertEquals("fy_26_27", CloudStorageManager.extractRestoreEntries("erp_rollups", cols.get("erp_rollups")).single().first)
    }
}
