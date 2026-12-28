package com.example.data

import kotlin.math.ceil

data class ValveSerialCounterConfig(
    val prefix: String = ValveSerialCounterEngine.DEFAULT_PREFIX,
    val padLength: Int = ValveSerialCounterEngine.DEFAULT_PAD_LENGTH,
    val lastSeq: Long = 0L,
    val updatedByName: String = "",
    val overrideAuditReason: String = "",
    val lastReservedRange: String = ""
)

data class ParsedValveSerialFormat(
    val prefix: String,
    val seq: Long,
    val padLength: Int
)

data class ValveSerialReservationPlan(
    val serialMode: String, // AUTO | CUSTOM | NONE
    val serials: List<String>,
    val startSeq: Long,
    val endSeq: Long,
    val summary: String,
    val consumesCounter: Boolean
)

object ValveSerialCounterEngine {
    const val DEFAULT_PREFIX = "G26"
    const val DEFAULT_PAD_LENGTH = 4
    const val COUNTER_DOC_ID = "valve_serial"

    private val PREFIX_CLEAN_REGEX = Regex("[^A-Z0-9\\-_/]")
    private val SERIAL_SPLIT_REGEX = Regex("[\\s,;\\n\\r|]+")
    private val SERIAL_PARSE_REGEX = Regex("^(.*?)(\\d+)$")

    fun normalizeSerialMode(raw: String?): String {
        return when (raw.orEmpty().trim().uppercase()) {
            "AUTO" -> "AUTO"
            "CUSTOM" -> "CUSTOM"
            "NONE" -> "NONE"
            else -> "NONE"
        }
    }

    fun sanitizePrefix(prefix: String?): String {
        val cleaned = prefix.orEmpty()
            .trim()
            .uppercase()
            .replace(PREFIX_CLEAN_REGEX, "")
            .take(24)
        return cleaned.ifBlank { DEFAULT_PREFIX }
    }

    fun clampPadLength(padLength: Int): Int = padLength.coerceIn(2, 8)

    fun fromRecord(rec: SystemCounterRecord?): ValveSerialCounterConfig {
        if (rec == null) return ValveSerialCounterConfig()
        return ValveSerialCounterConfig(
            prefix = sanitizePrefix(rec.prefix),
            padLength = clampPadLength(rec.padLength),
            lastSeq = rec.lastSeq.coerceAtLeast(0L),
            updatedByName = rec.updatedByName,
            overrideAuditReason = rec.overrideAuditReason,
            lastReservedRange = rec.lastReservedRange
        )
    }

    fun formatValveSerial(
        prefix: String,
        seq: Long,
        padLength: Int = DEFAULT_PAD_LENGTH
    ): String {
        val safePrefix = sanitizePrefix(prefix)
        val safePad = clampPadLength(padLength)
        val safeSeq = seq.coerceAtLeast(1L)
        return safePrefix + safeSeq.toString().padStart(safePad, '0')
    }

    fun parseValveSerialFormat(serial: String): ParsedValveSerialFormat? {
        val trimmed = serial.trim().uppercase()
        val match = SERIAL_PARSE_REGEX.matchEntire(trimmed) ?: return null
        val rawPrefix = match.groupValues[1]
        val digits = match.groupValues[2]
        val seq = digits.toLongOrNull() ?: return null
        if (seq < 0L) return null
        return ParsedValveSerialFormat(
            prefix = sanitizePrefix(rawPrefix.ifBlank { DEFAULT_PREFIX }),
            seq = seq,
            padLength = clampPadLength(digits.length)
        )
    }

    fun generateSequentialSerials(
        prefix: String,
        startSeq: Long,
        count: Int,
        padLength: Int = DEFAULT_PAD_LENGTH
    ): List<String> {
        if (count <= 0) return emptyList()
        val start = startSeq.coerceAtLeast(1L)
        return (0 until count).map { offset ->
            formatValveSerial(prefix, start + offset, padLength)
        }
    }

    fun parseSerialListText(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        raw.split(SERIAL_SPLIT_REGEX).forEach { token ->
            val clean = token.trim().uppercase()
            if (clean.isNotEmpty()) seen.add(clean)
        }
        return seen.toList()
    }

    fun formatSerialRangeSummary(serials: List<String>): String {
        val clean = parseSerialListText(serials.joinToString(","))
        return when {
            clean.isEmpty() -> ""
            clean.size == 1 -> clean.first()
            else -> "${clean.first()} - ${clean.last()} (${clean.size})"
        }
    }

    fun makeSoLineKey(soNo: String, lineIndex: Int): String {
        val cleanSo = soNo.trim().uppercase().replace(PREFIX_CLEAN_REGEX, "")
        val idx = lineIndex.coerceAtLeast(0)
        return if (cleanSo.isBlank()) "LINE-${idx + 1}" else "$cleanSo#L${idx + 1}".take(80)
    }

    fun planLineSerialReservation(
        serialMode: String,
        qty: Double,
        customSerialsText: String = "",
        config: ValveSerialCounterConfig
    ): ValveSerialReservationPlan {
        val mode = normalizeSerialMode(serialMode)
        val count = ceil(qty.coerceAtLeast(0.0)).toInt()
        if (mode == "NONE" || count <= 0) {
            return ValveSerialReservationPlan(
                serialMode = "NONE",
                serials = emptyList(),
                startSeq = config.lastSeq,
                endSeq = config.lastSeq,
                summary = "Unserialized (Stock / None)",
                consumesCounter = false
            )
        }
        if (mode == "CUSTOM") {
            val customList = parseSerialListText(customSerialsText)
            return ValveSerialReservationPlan(
                serialMode = "CUSTOM",
                serials = customList,
                startSeq = config.lastSeq,
                endSeq = config.lastSeq,
                summary = if (customList.isNotEmpty()) formatSerialRangeSummary(customList) else "Custom Serials Pending",
                consumesCounter = false
            )
        }
        val startSeq = config.lastSeq.coerceAtLeast(0L) + 1L
        val endSeq = startSeq + count - 1L
        val serials = generateSequentialSerials(config.prefix, startSeq, count, config.padLength)
        return ValveSerialReservationPlan(
            serialMode = "AUTO",
            serials = serials,
            startSeq = startSeq,
            endSeq = endSeq,
            summary = formatSerialRangeSummary(serials),
            consumesCounter = true
        )
    }

    fun buildReservedSerialRecord(
        serialNo: String,
        soNo: String,
        soLineKey: String,
        serialMode: String,
        customerName: String,
        productName: String,
        valveType: String = "",
        sizeRating: String = "",
        materialGrade: String = "",
        prcNo: String = "",
        remark: String = ""
    ): ValveSerialRecord {
        // Firestore rule requires valve_serials.prcNo to be non-empty (min 1 char).
        val safePrcNo = prcNo.trim().ifBlank { soNo.trim() }.ifBlank { "PENDING_PRC" }
        return ValveSerialRecord(
            serialNo = serialNo.trim().uppercase().take(80),
            prcNo = safePrcNo.take(60),
            soNo = soNo.trim().take(60),
            customerName = customerName.trim().take(180),
            productName = productName.trim().take(220),
            valveType = valveType.trim().take(80),
            sizeRating = sizeRating.trim().take(80),
            materialGrade = materialGrade.trim().take(120),
            shellTestBar = 0.0,
            seatTestBar = 0.0,
            airTestBar = 0.0,
            holdTimeSec = 60,
            hydroResult = "PENDING",
            ndtStatus = "PENDING",
            finalResult = "PENDING",
            serialMode = normalizeSerialMode(serialMode),
            soLineKey = soLineKey.trim().take(80),
            remark = remark.trim().ifBlank { "Reserved on $soNo" }.take(500)
        )
    }

    fun inferHighestSeqForPrefix(serials: List<ValveSerialRecord>, prefix: String): Long {
        val safePrefix = sanitizePrefix(prefix)
        var maxSeq = 0L
        serials.forEach { s ->
            val parsed = parseValveSerialFormat(s.serialNo)
            if (parsed != null && parsed.prefix == safePrefix && parsed.seq > maxSeq) {
                maxSeq = parsed.seq
            }
        }
        return maxSeq
    }

    fun isValveSerialVoided(serial: ValveSerialRecord): Boolean {
        val ndt = serial.ndtStatus.trim().uppercase()
        if (ndt == "VOID" || ndt == "CANCELLED") return true
        val rem = serial.remark.uppercase()
        return rem.contains("[VOID") || rem.contains("[CANCELLED")
    }

    fun markValveSerialVoidRemark(
        existingRemark: String,
        reason: String,
        statusTag: String = "VOID"
    ): String {
        val cleanTag = if (statusTag.equals("CANCELLED", ignoreCase = true)) "CANCELLED" else "VOID"
        val cleanReason = reason.trim().ifBlank { "SO updated" }.take(120)
        val tag = "[$cleanTag: $cleanReason]"
        val base = existingRemark.trim()
        if (base.isEmpty()) return tag.take(500)
        if (base.uppercase().contains("[$cleanTag:")) return base.take(500)
        val combined = "$base $tag"
        return if (combined.length <= 500) combined else "${base.take((499 - tag.length).coerceAtLeast(0))} $tag"
    }

    fun isValveSerialLinkedDownstream(
        serial: ValveSerialRecord,
        soNo: String,
        activePrcRemarks: List<String> = emptyList()
    ): String? {
        val cleanSo = soNo.ifBlank { serial.soNo }.trim().uppercase()
        val serialNo = serial.serialNo.trim().uppercase()
        if (serial.invoiceNo.isNotBlank()) return "Linked to Invoice ${serial.invoiceNo}"
        if (serial.dcNo.isNotBlank()) return "Linked to Delivery Challan ${serial.dcNo}"
        if (serial.packingNo.isNotBlank()) return "Linked to Packing ${serial.packingNo}"
        if (serial.mtcNo.isNotBlank()) return "Linked to MTC ${serial.mtcNo}"
        val hydro = serial.hydroResult.trim().uppercase()
        if (hydro.isNotEmpty() && hydro != "PENDING") return "Hydro test already recorded ($hydro)"
        val finalRes = serial.finalResult.trim().uppercase()
        if (finalRes.isNotEmpty() && finalRes != "PENDING") return "Final QC already recorded ($finalRes)"
        val ndt = serial.ndtStatus.trim().uppercase()
        if (ndt.isNotEmpty() && ndt != "PENDING" && ndt != "VOID" && ndt != "CANCELLED") {
            return "NDT status already recorded ($ndt)"
        }
        val prcNo = serial.prcNo.trim().uppercase()
        if (prcNo.isNotEmpty() && prcNo != cleanSo && prcNo != "PENDING_PRC") {
            return "Linked to PRC ${serial.prcNo}"
        }
        if (serialNo.isNotEmpty() && activePrcRemarks.any { it.uppercase().contains(serialNo) }) {
            return "Referenced in active PRC"
        }
        return null
    }

    data class SoSerialAutoLineDelta(
        val lineIndex: Int,
        val soLineKey: String,
        val itemName: String,
        val materialGrade: String,
        val existingActiveCount: Int,
        val deltaQty: Int
    )

    data class SoSerialCustomCreate(
        val lineIndex: Int,
        val soLineKey: String,
        val itemName: String,
        val materialGrade: String,
        val serialNo: String
    )

    data class SoSerialVoidAction(
        val id: String,
        val serialNo: String,
        val soLineKey: String,
        val nextRemark: String,
        val statusTag: String
    )

    data class SoSerialBlocked(
        val serialNo: String,
        val reason: String
    )

    data class SoSerialDeltaPlan(
        val additionalAutoQty: Int,
        val autoLineDeltas: List<SoSerialAutoLineDelta>,
        val customToCreate: List<SoSerialCustomCreate>,
        val serialsToVoid: List<SoSerialVoidAction>,
        val blockedSerials: List<SoSerialBlocked>,
        val keptActiveSerials: List<String>,
        val primaryMode: String
    )

    private fun compareSerialOrderDesc(a: ValveSerialRecord, b: ValveSerialRecord): Int {
        val pa = parseValveSerialFormat(a.serialNo)
        val pb = parseValveSerialFormat(b.serialNo)
        if (pa != null && pb != null && pa.prefix == pb.prefix) {
            return pb.seq.compareTo(pa.seq)
        }
        return b.serialNo.compareTo(a.serialNo)
    }

    fun planExistingSoSerialDelta(
        soNo: String,
        lines: List<SalesLineItem>,
        existingSerials: List<ValveSerialRecord>,
        isCancellingOrReversing: Boolean = false,
        statusTag: String = "VOID",
        reason: String = "",
        activePrcRemarks: List<String> = emptyList()
    ): SoSerialDeltaPlan {
        val cleanSo = soNo.trim().uppercase()
        val cleanTag = if (statusTag.equals("CANCELLED", ignoreCase = true)) "CANCELLED" else "VOID"
        val resolvedReason = reason.trim().ifBlank {
            if (isCancellingOrReversing) "SO $cleanSo $cleanTag" else "SO $cleanSo qty reduced"
        }

        val forThisSoActive = existingSerials.filter {
            it.soNo.trim().uppercase() == cleanSo && !isValveSerialVoided(it)
        }

        if (isCancellingOrReversing) {
            val serialsToVoid = mutableListOf<SoSerialVoidAction>()
            val blockedSerials = mutableListOf<SoSerialBlocked>()
            val keptActiveSerials = mutableListOf<String>()
            forThisSoActive.forEach { s ->
                val linkReason = isValveSerialLinkedDownstream(s, cleanSo, activePrcRemarks)
                if (linkReason != null) {
                    blockedSerials.add(SoSerialBlocked(s.serialNo, linkReason))
                    keptActiveSerials.add(s.serialNo)
                } else {
                    serialsToVoid.add(
                        SoSerialVoidAction(
                            id = s.id,
                            serialNo = s.serialNo,
                            soLineKey = s.soLineKey,
                            nextRemark = markValveSerialVoidRemark(s.remark, resolvedReason, cleanTag),
                            statusTag = cleanTag
                        )
                    )
                }
            }
            return SoSerialDeltaPlan(
                additionalAutoQty = 0,
                autoLineDeltas = emptyList(),
                customToCreate = emptyList(),
                serialsToVoid = serialsToVoid,
                blockedSerials = blockedSerials,
                keptActiveSerials = keptActiveSerials,
                primaryMode = "NONE"
            )
        }

        val autoLineDeltas = mutableListOf<SoSerialAutoLineDelta>()
        val customToCreate = mutableListOf<SoSerialCustomCreate>()
        val serialsToVoid = mutableListOf<SoSerialVoidAction>()
        val blockedSerials = mutableListOf<SoSerialBlocked>()
        val keptActiveSerials = mutableListOf<String>()
        val usedActiveIds = mutableSetOf<String>()
        var additionalAutoQty = 0
        var primaryMode = "NONE"

        lines.forEachIndexed { idx, ln ->
            val mode = normalizeSerialMode(ln.serialMode)
            val lineQty = ceil(ln.qty.coerceAtLeast(0.0)).toInt()
            val soLineKey = makeSoLineKey(soNo, idx)
            val lineActive = forThisSoActive.filter {
                it.id !in usedActiveIds && it.soLineKey.trim().uppercase() == soLineKey.uppercase()
            }
            lineActive.forEach { usedActiveIds.add(it.id) }

            when (mode) {
                "AUTO" -> {
                    if (lineQty > 0 || lineActive.isNotEmpty()) primaryMode = "AUTO"
                    val autoActive = lineActive.filter {
                        normalizeSerialMode(it.serialMode) == "AUTO" || it.serialMode.isBlank()
                    }
                    val nonAutoActive = lineActive.filter { it !in autoActive }
                    nonAutoActive.forEach { s ->
                        val linkReason = isValveSerialLinkedDownstream(s, cleanSo, activePrcRemarks)
                        if (linkReason != null) {
                            blockedSerials.add(SoSerialBlocked(s.serialNo, linkReason))
                            keptActiveSerials.add(s.serialNo)
                        } else {
                            serialsToVoid.add(
                                SoSerialVoidAction(
                                    id = s.id,
                                    serialNo = s.serialNo,
                                    soLineKey = soLineKey,
                                    nextRemark = markValveSerialVoidRemark(s.remark, resolvedReason, cleanTag),
                                    statusTag = cleanTag
                                )
                            )
                        }
                    }

                    when {
                        lineQty > autoActive.size -> {
                            val deltaQty = lineQty - autoActive.size
                            additionalAutoQty += deltaQty
                            autoLineDeltas.add(
                                SoSerialAutoLineDelta(
                                    lineIndex = idx,
                                    soLineKey = soLineKey,
                                    itemName = ln.itemName,
                                    materialGrade = ln.materialGrade,
                                    existingActiveCount = autoActive.size,
                                    deltaQty = deltaQty
                                )
                            )
                            autoActive.forEach { keptActiveSerials.add(it.serialNo) }
                        }
                        lineQty < autoActive.size -> {
                            val dropCount = autoActive.size - lineQty
                            val sortedDesc = autoActive.sortedWith(::compareSerialOrderDesc)
                            var dropped = 0
                            sortedDesc.forEach { s ->
                                if (dropped < dropCount) {
                                    val linkReason = isValveSerialLinkedDownstream(s, cleanSo, activePrcRemarks)
                                    if (linkReason != null) {
                                        blockedSerials.add(SoSerialBlocked(s.serialNo, linkReason))
                                        keptActiveSerials.add(s.serialNo)
                                    } else {
                                        serialsToVoid.add(
                                            SoSerialVoidAction(
                                                id = s.id,
                                                serialNo = s.serialNo,
                                                soLineKey = soLineKey,
                                                nextRemark = markValveSerialVoidRemark(s.remark, resolvedReason, cleanTag),
                                                statusTag = cleanTag
                                            )
                                        )
                                        dropped += 1
                                    }
                                } else {
                                    keptActiveSerials.add(s.serialNo)
                                }
                            }
                        }
                        else -> autoActive.forEach { keptActiveSerials.add(it.serialNo) }
                    }
                }
                "CUSTOM" -> {
                    if (primaryMode == "NONE") primaryMode = "CUSTOM"
                    val desired = parseSerialListText(ln.customSerials)
                    val desiredSet = desired.toSet()
                    val activeBySn = lineActive.associateBy { it.serialNo.trim().uppercase() }
                    desired.forEach { sn ->
                        if (sn in activeBySn) {
                            keptActiveSerials.add(sn)
                        } else {
                            customToCreate.add(
                                SoSerialCustomCreate(
                                    lineIndex = idx,
                                    soLineKey = soLineKey,
                                    itemName = ln.itemName,
                                    materialGrade = ln.materialGrade,
                                    serialNo = sn
                                )
                            )
                        }
                    }
                    lineActive.forEach { s ->
                        val sn = s.serialNo.trim().uppercase()
                        if (sn !in desiredSet) {
                            val linkReason = isValveSerialLinkedDownstream(s, cleanSo, activePrcRemarks)
                            if (linkReason != null) {
                                blockedSerials.add(SoSerialBlocked(s.serialNo, linkReason))
                                keptActiveSerials.add(s.serialNo)
                            } else {
                                serialsToVoid.add(
                                    SoSerialVoidAction(
                                        id = s.id,
                                        serialNo = s.serialNo,
                                        soLineKey = soLineKey,
                                        nextRemark = markValveSerialVoidRemark(s.remark, resolvedReason, cleanTag),
                                        statusTag = cleanTag
                                    )
                                )
                            }
                        }
                    }
                }
                else -> {
                    lineActive.forEach { s ->
                        val linkReason = isValveSerialLinkedDownstream(s, cleanSo, activePrcRemarks)
                        if (linkReason != null) {
                            blockedSerials.add(SoSerialBlocked(s.serialNo, linkReason))
                            keptActiveSerials.add(s.serialNo)
                        } else {
                            serialsToVoid.add(
                                SoSerialVoidAction(
                                    id = s.id,
                                    serialNo = s.serialNo,
                                    soLineKey = soLineKey,
                                    nextRemark = markValveSerialVoidRemark(s.remark, resolvedReason, cleanTag),
                                    statusTag = cleanTag
                                )
                            )
                        }
                    }
                }
            }
        }

        forThisSoActive
            .filter { it.id !in usedActiveIds }
            .forEach { s ->
                val linkReason = isValveSerialLinkedDownstream(s, cleanSo, activePrcRemarks)
                if (linkReason != null) {
                    blockedSerials.add(SoSerialBlocked(s.serialNo, linkReason))
                    keptActiveSerials.add(s.serialNo)
                } else {
                    serialsToVoid.add(
                        SoSerialVoidAction(
                            id = s.id,
                            serialNo = s.serialNo,
                            soLineKey = s.soLineKey,
                            nextRemark = markValveSerialVoidRemark(s.remark, resolvedReason, cleanTag),
                            statusTag = cleanTag
                        )
                    )
                }
            }

        return SoSerialDeltaPlan(
            additionalAutoQty = additionalAutoQty,
            autoLineDeltas = autoLineDeltas,
            customToCreate = customToCreate,
            serialsToVoid = serialsToVoid,
            blockedSerials = blockedSerials,
            keptActiveSerials = keptActiveSerials,
            primaryMode = primaryMode
        )
    }
}

