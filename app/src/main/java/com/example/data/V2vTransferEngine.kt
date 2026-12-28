package com.example.data

import kotlin.math.round

data class V2vTransferCalculation(
    val incomingMaterialValue: Double,
    val jobWorkCost: Double,
    val carriedMaterialValue: Double
)

object V2vTransferEngine {
    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    private fun r2(v: Double): Double = round(v * 100.0) / 100.0

    fun computeCarriedMaterialValue(
        parentChallan: OutsourceChallanRecord,
        transferQty: Double,
        jobWorkRateOverride: Double? = null
    ): V2vTransferCalculation {
        val qty = transferQty.coerceAtLeast(0.0)
        val fullIncoming = (
            if (parentChallan.carriedMaterialValue > 0.0) parentChallan.carriedMaterialValue
            else parentChallan.materialValue
        ).coerceAtLeast(0.0)
        val shareRatio = if (parentChallan.challanQty > 0.0 && qty > 0.0 && qty < parentChallan.challanQty) {
            qty / parentChallan.challanQty
        } else {
            1.0
        }
        val incoming = fullIncoming * shareRatio
        val unitRate = (jobWorkRateOverride ?: if (parentChallan.rate > 0.0) parentChallan.rate else parentChallan.approxRate)
            .coerceAtLeast(0.0)
        val jobWorkCost = r2(qty * unitRate)
        val carried = r2(incoming + jobWorkCost)
        return V2vTransferCalculation(
            incomingMaterialValue = r2(incoming),
            jobWorkCost = jobWorkCost,
            carriedMaterialValue = carried
        )
    }

    fun buildChildChallan(
        parentChallan: OutsourceChallanRecord,
        newChallanNo: String,
        transferDate: String,
        toVendorName: String,
        nextProcessName: String,
        transferQty: Double,
        expectedReturnDate: String = "",
        nextRate: Double = 0.0,
        remark: String = ""
    ): OutsourceChallanRecord {
        val qty = transferQty.coerceAtLeast(0.0)
        val calc = computeCarriedMaterialValue(parentChallan, qty)
        val due = expectedReturnDate.trim().ifBlank { parentChallan.expectedReturnDate }.ifBlank { parentChallan.deliveryDate }
        return OutsourceChallanRecord(
            challanNo = newChallanNo.trim(),
            challanDate = transferDate.trim(),
            deliveryDate = due,
            vendorName = toVendorName.trim(),
            prcNo = parentChallan.prcNo,
            productName = parentChallan.productName,
            processName = nextProcessName.trim(),
            batchNo = parentChallan.batchNo,
            hsnCode = parentChallan.hsnCode.ifBlank { "73261990" },
            materialGrade = parentChallan.materialGrade,
            descriptionOfGoods = parentChallan.descriptionOfGoods.ifBlank { parentChallan.productName },
            challanQty = qty,
            okQty = 0.0,
            rejQty = 0.0,
            wpReturnQty = 0.0,
            pendingQty = qty,
            rate = nextRate.coerceAtLeast(0.0),
            approxRate = nextRate.coerceAtLeast(0.0),
            materialWeight = parentChallan.materialWeight,
            materialPrice = parentChallan.materialPrice,
            preProcessCost = calc.jobWorkCost,
            materialValue = calc.incomingMaterialValue,
            nextProcess = "",
            nextProcessQty = 0.0,
            netWeightBefore = if (parentChallan.netWeightAfter > 0.0) parentChallan.netWeightAfter else parentChallan.netWeightBefore,
            scrapWeight = 0.0,
            processLost = 0.0,
            netWeightAfter = 0.0,
            transportName = parentChallan.transportName,
            vehicleNo = parentChallan.vehicleNo,
            status = "PENDING",
            remark = remark.trim().ifBlank {
                "Direct V2V transfer: ${parentChallan.vendorName} -> ${toVendorName.trim()} on A/c of Ghanshyam Valves Pvt. Ltd. (Ref: ${parentChallan.challanNo})"
            },
            allocationTarget = parentChallan.allocationTarget.ifBlank { if (parentChallan.soNo.isNotBlank()) "SALES_ORDER" else "GENERAL_STOCK" },
            soNo = parentChallan.soNo,
            soLineKey = parentChallan.soLineKey,
            allocatedSerials = parentChallan.allocatedSerials,
            transferType = "V2V_TRANSFER",
            sourceChallanId = parentChallan.id,
            sourceChallanNo = parentChallan.challanNo,
            fromVendorName = parentChallan.vendorName,
            nextChallanId = "",
            nextChallanNo = "",
            expectedReturnDate = due,
            carriedMaterialValue = calc.carriedMaterialValue
        )
    }

    fun isChallanOverdue(challan: OutsourceChallanRecord, todayIso: String): Boolean {
        if (challan.status != "PENDING" || challan.pendingQty <= 0.0) return false
        val due = challan.expectedReturnDate.ifBlank { challan.deliveryDate }.trim().take(10)
        if (!ISO_DATE_REGEX.matches(due)) return false
        return due < todayIso.take(10)
    }
}
