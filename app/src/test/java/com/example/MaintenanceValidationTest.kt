package com.example

import com.example.data.ComputedDuePmRow
import com.example.data.ConfigMasterRecord
import com.example.data.GvplMaintenanceCatalog
import com.example.data.GvplUserCatalog
import com.example.data.ItemRecord
import com.example.data.MachineDowntimeRecord
import com.example.data.MaintenanceSpareItem
import com.example.data.MaintenanceValidation
import com.example.data.PmDueStatus
import com.example.data.StoreTxnRecord
import com.example.data.toCreateMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MaintenanceValidationTest {

    private fun makeDowntime(
        id: String = "mnt_1",
        logNo: String = "BD/26-27/001",
        machineName: String = "CNC Turning 01",
        startTime: String = "15-06-2026 09:00:00 AM",
        endTime: String = "",
        downtimeMinutes: Int = 0,
        idleReason: String = "Spindle Bearing / Noise",
        category: String = "MECHANICAL",
        status: String = "OPEN",
        recordType: String = "BREAKDOWN",
        activityName: String = "",
        frequency: String = "",
        workflowStage: String = ""
    ) = MachineDowntimeRecord(
        id = id,
        logNo = logNo,
        logDate = "2026-06-15",
        machineName = machineName,
        department = "Machining",
        category = category,
        startTime = startTime,
        endTime = endTime,
        downtimeMinutes = downtimeMinutes,
        idleReason = idleReason,
        status = status,
        recordType = recordType,
        activityName = activityName,
        frequency = frequency,
        workflowStage = workflowStage
    )

    private fun makeItem(
        itemName: String = "SKF 6205 Bearing",
        stockQty: Double = 5.0,
        price: Double = 450.0
    ) = ItemRecord(
        id = "item_1",
        itemType = "CONSUMABLE",
        itemCode = "SP-001",
        itemName = itemName,
        category = "Maintenance Spares",
        uom = "NOS",
        stockQty = stockQty,
        price = price
    )

    private fun makeActivity(
        id: String = "act_1",
        name: String = "Lubrication Oil",
        freqs: String = "Daily, Weekly"
    ) = ConfigMasterRecord(
        id = id,
        masterType = "MAINTENANCE_ACTIVITY",
        code = "ACT-101",
        name = name,
        category = freqs,
        subtitle = freqs,
        status = "ACTIVE"
    )

    @Test
    fun maintenanceRbacEnforcesAdminOnlyDefaultsAndModuleMapping() {
        assertEquals("Maintenance", GvplUserCatalog.collectionToModuleKey("machine_downtime"))

        val operator = MaintenanceValidation.buildRbacCapabilities(
            isAdmin = false,
            canWrite = true,
            canModify = true,
            canDelete = false
        )
        assertTrue(operator.canWriteMaintenance)
        assertTrue(operator.canModifyMaintenance)
        assertFalse(operator.canDeleteMaintenance)
        assertFalse(operator.canLoadMaintenanceDefaults)

        val admin = MaintenanceValidation.buildRbacCapabilities(
            isAdmin = true,
            canWrite = false,
            canModify = false,
            canDelete = false
        )
        assertTrue(admin.canWriteMaintenance)
        assertTrue(admin.canDeleteMaintenance)
        assertTrue(admin.canLoadMaintenanceDefaults)
    }

    @Test
    fun validateBreakdownSaveBlocksInvalidTimestampsAndDuplicateOpenBreakdowns() {
        val existing = listOf(
            makeDowntime(id = "bd_1", logNo = "BD/26-27/001", status = "OPEN"),
            makeDowntime(id = "bd_2", logNo = "BD/26-27/002", idleReason = "Power / Drive Fault", status = "RESOLVED")
        )

        val dupOpen = MaintenanceValidation.validateBreakdownSave(
            record = makeDowntime(id = "", logNo = "BD/26-27/003", status = "OPEN"),
            existingRecords = existing
        )
        assertFalse(dupOpen.valid)
        assertTrue(dupOpen.errors.first().contains("active breakdown", ignoreCase = true))

        val afterResolved = MaintenanceValidation.validateBreakdownSave(
            record = makeDowntime(id = "", logNo = "BD/26-27/004", idleReason = "Power / Drive Fault", status = "OPEN"),
            existingRecords = existing
        )
        assertTrue(afterResolved.valid)

        val invalidDate = MaintenanceValidation.validateBreakdownSave(
            record = makeDowntime(
                id = "",
                logNo = "BD/26-27/005",
                startTime = "31-02-2026 09:00:00 AM",
                idleReason = "Coolant Pump Failure"
            ),
            existingRecords = existing
        )
        assertFalse(invalidDate.valid)

        val endBeforeStart = MaintenanceValidation.validateBreakdownSave(
            record = makeDowntime(
                id = "bd_1",
                startTime = "15-06-2026 10:00:00 AM",
                endTime = "15-06-2026 09:30:00 AM",
                downtimeMinutes = 30,
                status = "RESOLVED"
            ),
            existingRecords = existing,
            editingId = "bd_1"
        )
        assertFalse(endBeforeStart.valid)
    }

    @Test
    fun validateResolveBreakdownRejectsEndBeforeStartFormatMismatchZeroDurationAndBlankAction() {
        assertFalse(
            MaintenanceValidation.validateResolveBreakdown(
                startTime = "15-06-2026 10:00:00 AM",
                endTime = "15-06-2026 09:00:00 AM",
                downtimeMinutes = 60,
                actionTaken = "Fixed"
            ).valid
        )
        assertFalse(
            MaintenanceValidation.validateResolveBreakdown(
                startTime = "15-06-2026 10:00:00 AM",
                endTime = "11:30",
                downtimeMinutes = 90,
                actionTaken = "Fixed"
            ).valid
        )
        assertFalse(
            MaintenanceValidation.validateResolveBreakdown(
                startTime = "15-06-2026 10:00:00 AM",
                endTime = "15-06-2026 10:30:00 AM",
                downtimeMinutes = 0,
                actionTaken = "Fixed"
            ).valid
        )
        assertTrue(
            MaintenanceValidation.validateResolveBreakdown(
                startTime = "15-06-2026 10:00:00 AM",
                endTime = "15-06-2026 10:45:00 AM",
                downtimeMinutes = 45,
                actionTaken = "Replaced bearing"
            ).valid
        )
    }

    @Test
    fun validateHandoverCompleteAndPmStageTransitions() {
        val handoverRec = makeDowntime(
            id = "pm_1",
            recordType = "PM_PLAN",
            workflowStage = "HANDOVER",
            activityName = "Machine Spindle",
            frequency = "Quarterly",
            status = "IN_REPAIR"
        )
        assertFalse(
            MaintenanceValidation.validateHandoverComplete(
                record = handoverRec,
                actionTaken = "Checked spindle",
                durationMinutes = 0
            ).valid
        )
        assertFalse(
            MaintenanceValidation.validateHandoverComplete(
                record = handoverRec.copy(workflowStage = "PLAN_REQUEST"),
                actionTaken = "Checked spindle",
                durationMinutes = 25
            ).valid
        )
        assertTrue(
            MaintenanceValidation.validateHandoverComplete(
                record = handoverRec,
                actionTaken = "Checked spindle",
                durationMinutes = 25
            ).valid
        )
        assertFalse(
            MaintenanceValidation.validatePmStageTransition(
                handoverRec.copy(workflowStage = "ACCEPTANCE", actionTaken = ""),
                "COMPLETED"
            ).valid
        )
        assertTrue(
            MaintenanceValidation.validatePmStageTransition(
                handoverRec.copy(workflowStage = "ACCEPTANCE", actionTaken = "Done", downtimeMinutes = 25),
                "COMPLETED"
            ).valid
        )
    }

    @Test
    fun pmDatesWeeklyFrequencyPreventiveActivitiesManualPlansAndBulkScheduleValidation() {
        assertEquals("22-06-2026", GvplMaintenanceCatalog.computeNextDueDate("15-06-2026", "Weekly"))
        assertNull(GvplMaintenanceCatalog.parseStrictLocalDate("31-02-2026"))

        val ref = LocalDate.of(2026, 6, 15)
        assertEquals(PmDueStatus.OVERDUE, GvplMaintenanceCatalog.getPmDueStatus("14-06-2026", ref))
        assertEquals(PmDueStatus.DUE_TODAY, GvplMaintenanceCatalog.getPmDueStatus("15-06-2026", ref))
        assertEquals(PmDueStatus.UPCOMING, GvplMaintenanceCatalog.getPmDueStatus("16-06-2026", ref))
        assertFalse(GvplMaintenanceCatalog.isDateOverdue("15-06-2026", ref))
        assertTrue(GvplMaintenanceCatalog.isDateDueToday("15-06-2026", ref))

        val activities = listOf(makeActivity())
        assertFalse(
            MaintenanceValidation.validatePreventiveActivity(
                name = "lubrication oil",
                frequencies = listOf("Weekly"),
                existingActivities = activities
            ).valid
        )
        assertTrue(
            MaintenanceValidation.validatePreventiveActivity(
                name = "Coolant Sump Cleaning",
                frequencies = listOf("Weekly", "Monthly"),
                existingActivities = activities
            ).valid
        )

        val openPlan = makeDowntime(
            id = "pm_open",
            recordType = "PM_PLAN",
            machineName = "CNC Turning 01",
            activityName = "Lubrication Oil",
            frequency = "Weekly",
            workflowStage = "PLANNED",
            status = "IN_REPAIR"
        )
        assertFalse(
            MaintenanceValidation.validateManualPmPlan(
                machineName = "VMC-02",
                activityName = "Lubrication Oil",
                frequency = "Monthly",
                lastMaintenanceDate = "20-06-2026",
                dueDate = "15-06-2026",
                existingRecords = listOf(openPlan)
            ).valid
        )
        assertFalse(
            MaintenanceValidation.validateManualPmPlan(
                machineName = "CNC Turning 01",
                activityName = "Lubrication Oil",
                frequency = "Weekly",
                lastMaintenanceDate = "15-06-2026",
                dueDate = "22-06-2026",
                existingRecords = listOf(openPlan)
            ).valid
        )

        val dueRow = ComputedDuePmRow(
            key = "k1",
            existingRecordId = "",
            existingLogNo = "",
            machineName = "CNC Turning 01",
            machineCode = "CNC-01",
            activityName = "Lubrication Oil",
            frequency = "Weekly",
            lastMaintenanceDate = "08-06-2026",
            dueDate = "15-06-2026",
            scheduleDate = "",
            workflowStage = "DUE",
            assignedTo = "",
            remark = "",
            isOverdue = false,
            isDueToday = true,
            dueStatus = PmDueStatus.DUE_TODAY
        )
        assertFalse(
            MaintenanceValidation.validateSchedulePmRows(
                rows = listOf(dueRow),
                scheduleDate = "15-06-2026",
                existingRecords = listOf(openPlan)
            ).valid
        )
    }

    @Test
    fun sparesBatchAndQuickIssueEnforceStorePurchaseRbacStockDuplicatePreventionAndCost() {
        val bearing = makeItem(itemName = "SKF 6205 Bearing", stockQty = 5.0, price = 450.0)
        val multiLine = listOf(
            MaintenanceSpareItem(itemName = "SKF 6205 Bearing", qty = 3.0, source = "STORE_ISSUE"),
            MaintenanceSpareItem(itemName = "SKF 6205 Bearing", qty = 4.0, source = "STORE_ISSUE")
        )
        assertFalse(
            MaintenanceValidation.validateMaintenanceSparesBatch(
                spares = multiLine,
                items = listOf(bearing),
                canWriteStore = true,
                canWritePurchase = true
            ).valid
        )
        assertFalse(
            MaintenanceValidation.validateMaintenanceSparesBatch(
                spares = listOf(MaintenanceSpareItem(itemName = "SKF 6205 Bearing", qty = 2.0, source = "STORE_ISSUE")),
                items = listOf(bearing),
                canWriteStore = false,
                canWritePurchase = true
            ).valid
        )
        assertFalse(
            MaintenanceValidation.validateMaintenanceSparesBatch(
                spares = listOf(MaintenanceSpareItem(itemName = "Oil Seal", qty = 2.0, source = "PURCHASE_INDENT")),
                items = listOf(bearing),
                canWriteStore = true,
                canWritePurchase = false
            ).valid
        )

        val existingLedger = listOf(
            StoreTxnRecord(
                id = "st_1",
                txnType = "TOOL_ISSUE",
                docNo = "MI/26-27/001",
                prcNo = "BD/26-27/001",
                itemName = "SKF 6205 Bearing",
                qty = 2.0,
                status = "ISSUED"
            )
        )
        assertFalse(
            MaintenanceValidation.validateMaintenanceSparesBatch(
                spares = listOf(MaintenanceSpareItem(itemName = "SKF 6205 Bearing", qty = 2.0, source = "STORE_ISSUE")),
                items = listOf(bearing),
                canWriteStore = true,
                canWritePurchase = true,
                existingStoreTxns = existingLedger,
                refDocNo = "BD/26-27/001"
            ).valid
        )
        assertTrue(
            MaintenanceValidation.validateMaintenanceSparesBatch(
                spares = listOf(
                    MaintenanceSpareItem(
                        itemName = "SKF 6205 Bearing",
                        qty = 2.0,
                        source = "STORE_ISSUE",
                        synced = true,
                        syncedDocNo = "MI/26-27/001"
                    )
                ),
                items = listOf(bearing),
                canWriteStore = true,
                canWritePurchase = true,
                existingStoreTxns = existingLedger,
                refDocNo = "BD/26-27/001"
            ).valid
        )

        assertFalse(
            MaintenanceValidation.validateQuickIssueSpare(
                record = makeDowntime(),
                item = bearing,
                qty = 6.0,
                canModifyMaintenance = true,
                canWriteStore = true
            ).valid
        )
        assertTrue(
            MaintenanceValidation.validateQuickIssueSpare(
                record = makeDowntime(),
                item = bearing,
                qty = 2.0,
                canModifyMaintenance = true,
                canWriteStore = true
            ).valid
        )

        val totalCost = GvplMaintenanceCatalog.computeSparesTotalCost(
            spares = listOf(
                MaintenanceSpareItem(itemName = "SKF 6205 Bearing", qty = 2.0, source = "STORE_ISSUE"),
                MaintenanceSpareItem(itemName = "Custom Gasket", qty = 3.0, source = "PURCHASE_INDENT", unitCost = 120.0)
            ),
            items = listOf(bearing)
        )
        assertEquals(1260.0, totalCost, 0.01)
    }

    @Test
    fun linkedGaugeCodeFieldDefaultsAndSerializesCleanly() {
        val blankPlan = makeDowntime(id = "pm_g0", recordType = "PM_PLAN")
        assertEquals("", blankPlan.linkedGaugeCode)
        assertEquals("", blankPlan.toCreateMap("u1", emptyList())["linkedGaugeCode"])

        val linkedPlan = blankPlan.copy(linkedGaugeCode = "  PG-104  ")
        assertEquals("PG-104", linkedPlan.toCreateMap("u1", emptyList())["linkedGaugeCode"])
    }

    @Test
    fun gaugeSyncExactMatchNeverMatchesG1ToG10() {
        val g10ByActivity = makeDowntime(
            id = "pm_g10",
            logNo = "PM/26-27/010",
            recordType = "PM_PLAN",
            workflowStage = "PLANNED",
            status = "OPEN",
            activityName = "Gauge Calibration: G10"
        )
        val g10ByField = makeDowntime(
            id = "pm_g10_f",
            logNo = "PM/26-27/011",
            recordType = "PM_PLAN",
            workflowStage = "PLANNED",
            status = "OPEN",
            activityName = "Routine Gauge Calibration"
        ).copy(linkedGaugeCode = "G10")
        val g1ByActivity = makeDowntime(
            id = "pm_g1",
            logNo = "PM/26-27/001",
            recordType = "PM_PLAN",
            workflowStage = "PLANNED",
            status = "OPEN",
            activityName = "Gauge Calibration: G1"
        )

        assertNull(GvplMaintenanceCatalog.findMatchingOpenGaugePlan(listOf(g10ByActivity, g10ByField), "G1"))
        val matchedG10 = GvplMaintenanceCatalog.findMatchingOpenGaugePlan(listOf(g10ByActivity), "g10")
        assertEquals("pm_g10", matchedG10?.id)
        val matchedG1 = GvplMaintenanceCatalog.findMatchingOpenGaugePlan(listOf(g10ByActivity, g1ByActivity), "G1")
        assertEquals("pm_g1", matchedG1?.id)
    }
}
