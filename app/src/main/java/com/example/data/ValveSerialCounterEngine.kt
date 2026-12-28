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
}
