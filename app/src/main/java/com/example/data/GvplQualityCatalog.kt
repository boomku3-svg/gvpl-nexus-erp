package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class QualitySection(val key: String, val label: String, val shortLabel: String) {
    INWARD_QC("INWARD_QC", "Inward QC", "Inward QC"),
    REJECTION_REVIEW("REJECTION_REVIEW", "Rejection Review", "Rejection"),
    SAR_IPR("SAR_IPR", "SAR / IPR", "SAR/IPR"),
    VENDOR_INSPECTION("VENDOR_INSPECTION", "Vendor Inspection", "Vendor QC"),
    PDI("PDI", "PDI (Pre-Dispatch)", "PDI"),
    FINAL_INSPECTION("FINAL_INSPECTION", "Final Inspection", "Final QC"),
    GAUGES_STOCK("GAUGES_STOCK", "Gauges & Inst. Stock", "Gauges"),
    QC_CHALLAN("QC_CHALLAN", "QC Challan", "QC Challan"),
    HYDRO_NDT("HYDRO_NDT", "Hydro / NDT Tests", "Hydro/NDT"),
    SERIALS_MTC("SERIALS_MTC", "Valve Serials & 3.1 MTC", "Serials & MTC"),
    CAPA_8D("CAPA_8D", "Complaints & CAPA 8D", "CAPA 8D"),
    CALIBRATION("CALIBRATION", "NABL Calibration", "Calibration"),
    TPI_INSPECTION("TPI_INSPECTION", "TPI Witness & QAP", "TPI Witness"),
    DOC_VAULT("DOC_VAULT", "Controlled Doc Vault", "Doc Vault"),
    IBR("IBR", "IBR Forging & MTC", "IBR")
}

data class QcParameterRow(
    val parameter: String = "",
    val specification: String = "",
    val tolMin: String = "",
    val tolMax: String = "",
    val usl: String = "",
    val lsl: String = "",
    val instrument: String = "",
    val size: String = "",
    val frequency: String = "100%",
    val reading: String = "",
    val s1: String = "",
    val s2: String = "",
    val s3: String = "",
    val s4: String = "",
    val s5: String = "",
    val result: String = "OK",
    val remark: String = ""
)

data class QualityDetails(
    // Inward QC / GRN / T.P. QC extras
    val grnId: String = "",
    val grnType: String = "Purchase",
    val poNo: String = "",
    val challanNo: String = "",
    val challanDate: String = "",
    val location: String = "",
    val uom: String = "NOS",
    val price: Double = 0.0,
    val shortQty: Double = 0.0,
    val agencyName: String = "",
    val testType: String = "",
    val valSinceMin: String = "",
    // Rejection Review extras
    val sourceType: String = "MANUFACTURING", // MANUFACTURING | GRN | MANUAL
    val sourceDocId: String = "",
    val rejFound: String = "",
    val rejBelongsTo: String = "Inhouse",
    // PDI / Final Inspection extras
    val soNo: String = "",
    val soDate: String = "",
    val revNo: String = "00",
    val lotNo: String = "",
    val processFrom: String = "Assembly",
    val movementQty: Double = 0.0,
    // Gauges & Instruments Stock + QC Challan extras
    val gaugeCode: String = "",
    val category: String = "",
    val make: String = "",
    val leastCount: String = "",
    val permissibleError: String = "",
    val mfgSrNo: String = "",
    val required: String = "Yes",
    val frequencyMonths: Int = 12,
    val certNo: String = "",
    val calDate: String = "",
    val dueDate: String = "",
    val planDate: String = "",
    val rejectDate: String = "",
    val rejectReason: String = "",
    val challanType: String = "Calibration",
    val handoverTo: String = "",
    val issueTo: String = "",
    val linkedGaugeRecordId: String = "",
    // Dimensional / Multi-sample inspection table rows
    val parameters: List<QcParameterRow> = emptyList()
)

object GvplQualityCatalog {

    val REJECTION_DECISIONS = listOf(
        "Rework",
        "Scrap",
        "Accept Under Deviation (Ok)",
        "Return to Vendor"
    )

    val REJECTION_BELONGS_TO = listOf(
        "Inhouse",
        "Vendor",
        "Raw Material",
        "Machine Fault",
        "Operator Error"
    )

    val TP_TEST_TYPES = listOf(
        "Chemical & Mechanical (PMI/UTS)",
        "Radiography Testing (RT)",
        "Ultrasonic Testing (UT)",
        "Magnetic Particle Inspection (MPI)",
        "Dye Penetrant Test (DP)",
        "Hardness & Microstructure",
        "Hydrostatic Third-Party Witness (IBR/EIL)"
    )

    val QC_CHALLAN_TYPES = listOf(
        "Calibration",
        "Third-Party Testing",
        "Gauge Issue",
        "Returnable QC"
    )

    val GAUGE_TABS = listOf(
        "IN_STOCK" to "In Stock",
        "NEW_INWARD" to "New Inward",
        "ISSUED" to "Issued",
        "IN_CALIBRATION" to "In Calibration",
        "REJECTED" to "Rejected",
        "NON_USE" to "Non Use Gauge",
        "DUE_CALIBRATION" to "Due For Calibration"
    )

    fun effectiveModule(qc: QcRecord): String {
        val m = qc.qcModule.trim().uppercase()
        val cat = qc.testCategory.trim().uppercase()
        if (m.isBlank() || m == "HYDRO_NDT" || m == "LINE_QC" || m == "LINE_INSPECTION") {
            return when (cat) {
                "FINAL_INSPECTION" -> "FINAL_INSPECTION"
                "HYDRO_PNEUMATIC", "HYDROSTATIC_TEST", "HYDRO", "NDT" -> "HYDRO_NDT"
                "INWARD_QC" -> "INWARD_QC"
                "TP_QC" -> "TP_QC"
                "REJECTION_REVIEW" -> "REJECTION_REVIEW"
                "SAR" -> "SAR"
                "IPR" -> "IPR"
                "VENDOR_INSPECTION" -> "VENDOR_INSPECTION"
                "PDI" -> "PDI"
                "GAUGE_STOCK" -> "GAUGE_STOCK"
                "QC_CHALLAN" -> "QC_CHALLAN"
                else -> if (m.isBlank()) "HYDRO_NDT" else m
            }
        }
        return m
    }

    fun parseDetails(json: String?): QualityDetails {
        val raw = json?.trim().orEmpty()
        if (raw.isBlank() || !raw.startsWith("{")) return QualityDetails()
        return runCatching {
            val o = JSONObject(raw)
            val paramsArr = o.optJSONArray("parameters")
            val params = buildList {
                if (paramsArr != null) {
                    for (i in 0 until paramsArr.length()) {
                        val p = paramsArr.optJSONObject(i) ?: continue
                        add(
                            QcParameterRow(
                                parameter = p.optString("parameter", ""),
                                specification = p.optString("specification", ""),
                                tolMin = p.optString("tolMin", ""),
                                tolMax = p.optString("tolMax", ""),
                                usl = p.optString("usl", ""),
                                lsl = p.optString("lsl", ""),
                                instrument = p.optString("instrument", ""),
                                size = p.optString("size", ""),
                                frequency = p.optString("frequency", "100%"),
                                reading = p.optString("reading", ""),
                                s1 = p.optString("s1", ""),
                                s2 = p.optString("s2", ""),
                                s3 = p.optString("s3", ""),
                                s4 = p.optString("s4", ""),
                                s5 = p.optString("s5", ""),
                                result = p.optString("result", "OK"),
                                remark = p.optString("remark", "")
                            )
                        )
                    }
                }
            }
            QualityDetails(
                grnId = o.optString("grnId", ""),
                grnType = o.optString("grnType", "Purchase"),
                poNo = o.optString("poNo", ""),
                challanNo = o.optString("challanNo", ""),
                challanDate = o.optString("challanDate", ""),
                location = o.optString("location", ""),
                uom = o.optString("uom", "NOS"),
                price = o.optDouble("price", 0.0).takeIf { it.isFinite() } ?: 0.0,
                shortQty = o.optDouble("shortQty", 0.0).takeIf { it.isFinite() } ?: 0.0,
                agencyName = o.optString("agencyName", ""),
                testType = o.optString("testType", ""),
                valSinceMin = o.optString("valSinceMin", ""),
                sourceType = o.optString("sourceType", "MANUFACTURING"),
                sourceDocId = o.optString("sourceDocId", ""),
                rejFound = o.optString("rejFound", ""),
                rejBelongsTo = o.optString("rejBelongsTo", "Inhouse"),
                soNo = o.optString("soNo", ""),
                soDate = o.optString("soDate", ""),
                revNo = o.optString("revNo", "00"),
                lotNo = o.optString("lotNo", ""),
                processFrom = o.optString("processFrom", "Assembly"),
                movementQty = o.optDouble("movementQty", 0.0).takeIf { it.isFinite() } ?: 0.0,
                gaugeCode = o.optString("gaugeCode", ""),
                category = o.optString("category", ""),
                make = o.optString("make", ""),
                leastCount = o.optString("leastCount", ""),
                permissibleError = o.optString("permissibleError", ""),
                mfgSrNo = o.optString("mfgSrNo", ""),
                required = o.optString("required", "Yes"),
                frequencyMonths = o.optInt("frequencyMonths", 12),
                certNo = o.optString("certNo", ""),
                calDate = o.optString("calDate", ""),
                dueDate = o.optString("dueDate", ""),
                planDate = o.optString("planDate", ""),
                rejectDate = o.optString("rejectDate", ""),
                rejectReason = o.optString("rejectReason", ""),
                challanType = o.optString("challanType", "Calibration"),
                handoverTo = o.optString("handoverTo", ""),
                issueTo = o.optString("issueTo", ""),
                linkedGaugeRecordId = o.optString("linkedGaugeRecordId", ""),
                parameters = params
            )
        }.getOrElse { QualityDetails() }
    }

    fun serializeDetails(d: QualityDetails): String {
        val o = JSONObject()
        fun putIfNotBlank(key: String, value: String) {
            if (value.isNotBlank()) o.put(key, value.trim())
        }
        putIfNotBlank("grnId", d.grnId)
        putIfNotBlank("grnType", d.grnType)
        putIfNotBlank("poNo", d.poNo)
        putIfNotBlank("challanNo", d.challanNo)
        putIfNotBlank("challanDate", d.challanDate)
        putIfNotBlank("location", d.location)
        putIfNotBlank("uom", d.uom)
        if (d.price != 0.0) o.put("price", d.price)
        if (d.shortQty != 0.0) o.put("shortQty", d.shortQty)
        putIfNotBlank("agencyName", d.agencyName)
        putIfNotBlank("testType", d.testType)
        putIfNotBlank("valSinceMin", d.valSinceMin)
        putIfNotBlank("sourceType", d.sourceType)
        putIfNotBlank("sourceDocId", d.sourceDocId)
        putIfNotBlank("rejFound", d.rejFound)
        putIfNotBlank("rejBelongsTo", d.rejBelongsTo)
        putIfNotBlank("soNo", d.soNo)
        putIfNotBlank("soDate", d.soDate)
        putIfNotBlank("revNo", d.revNo)
        putIfNotBlank("lotNo", d.lotNo)
        putIfNotBlank("processFrom", d.processFrom)
        if (d.movementQty != 0.0) o.put("movementQty", d.movementQty)
        putIfNotBlank("gaugeCode", d.gaugeCode)
        putIfNotBlank("category", d.category)
        putIfNotBlank("make", d.make)
        putIfNotBlank("leastCount", d.leastCount)
        putIfNotBlank("permissibleError", d.permissibleError)
        putIfNotBlank("mfgSrNo", d.mfgSrNo)
        putIfNotBlank("required", d.required)
        if (d.frequencyMonths != 12) o.put("frequencyMonths", d.frequencyMonths)
        putIfNotBlank("certNo", d.certNo)
        putIfNotBlank("calDate", d.calDate)
        putIfNotBlank("dueDate", d.dueDate)
        putIfNotBlank("planDate", d.planDate)
        putIfNotBlank("rejectDate", d.rejectDate)
        putIfNotBlank("rejectReason", d.rejectReason)
        putIfNotBlank("challanType", d.challanType)
        putIfNotBlank("handoverTo", d.handoverTo)
        putIfNotBlank("issueTo", d.issueTo)
        putIfNotBlank("linkedGaugeRecordId", d.linkedGaugeRecordId)
        if (d.parameters.isNotEmpty()) {
            val arr = JSONArray()
            d.parameters.take(25).forEach { p ->
                val po = JSONObject()
                po.put("parameter", p.parameter.trim())
                po.put("specification", p.specification.trim())
                po.put("tolMin", p.tolMin.trim())
                po.put("tolMax", p.tolMax.trim())
                po.put("usl", p.usl.trim())
                po.put("lsl", p.lsl.trim())
                po.put("instrument", p.instrument.trim())
                po.put("size", p.size.trim())
                po.put("frequency", p.frequency.trim())
                po.put("reading", p.reading.trim())
                if (p.s1.isNotBlank()) po.put("s1", p.s1.trim())
                if (p.s2.isNotBlank()) po.put("s2", p.s2.trim())
                if (p.s3.isNotBlank()) po.put("s3", p.s3.trim())
                if (p.s4.isNotBlank()) po.put("s4", p.s4.trim())
                if (p.s5.isNotBlank()) po.put("s5", p.s5.trim())
                po.put("result", p.result.trim().ifBlank { "OK" })
                if (p.remark.isNotBlank()) po.put("remark", p.remark.trim())
                arr.put(po)
            }
            o.put("parameters", arr)
        }
        return o.toString().take(15900)
    }

    fun isGaugeDueForCalibration(dueDateStr: String, withinDays: Long = 30L): Boolean {
        if (dueDateStr.isBlank()) return false
        val parsed = parseFlexibleDate(dueDateStr) ?: return false
        val days = ChronoUnit.DAYS.between(LocalDate.now(), parsed)
        return days <= withinDays
    }

    fun computeNextDueDate(calDateStr: String, freqMonths: Int): String {
        val base = parseFlexibleDate(calDateStr) ?: LocalDate.now()
        val safeMonths = freqMonths.coerceIn(1, 120).toLong()
        return base.plusMonths(safeMonths).format(DateTimeFormatter.ISO_LOCAL_DATE)
    }

    private fun parseFlexibleDate(raw: String): LocalDate? {
        val s = raw.trim()
        if (s.isBlank()) return null
        val formats = listOf(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy")
        )
        for (fmt in formats) {
            val parsed = runCatching { LocalDate.parse(s, fmt) }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}
