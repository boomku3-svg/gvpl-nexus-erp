package com.example.data

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Indian industrial ERP formatting helpers (INR, Lakhs/Crores, DD-MM-YYYY),
 * step validation routing, and traceability search scoring for Android.
 */
object LocaleAndStepHelpers {

    fun formatInrCompact(amount: Double): String {
        val safe = if (amount.isFinite()) amount else 0.0
        val abs = kotlin.math.abs(safe)
        val sign = if (safe < 0) "-" else ""
        return when {
            abs >= 1_00_00_000.0 -> String.format(Locale.US, "%sINR %.2f Cr", sign, abs / 1_00_00_000.0)
            abs >= 1_00_000.0 -> String.format(Locale.US, "%sINR %.2f L", sign, abs / 1_00_000.0)
            abs >= 1_000.0 -> String.format(Locale.US, "%sINR %.1f K", sign, abs / 1_000.0)
            else -> String.format(Locale.US, "%sINR %.0f", sign, abs)
        }
    }

    fun formatInrGrouped(amount: Double, showDecimals: Boolean = true): String {
        val safe = if (amount.isFinite()) amount else 0.0
        val sign = if (safe < 0) "-" else ""
        val abs = kotlin.math.abs(safe)
        val intPart = abs.toLong()
        val rawInt = intPart.toString()
        val grouped = if (rawInt.length <= 3) {
            rawInt
        } else {
            val last3 = rawInt.takeLast(3)
            val rest = rawInt.dropLast(3)
            val pairs = rest.reversed().chunked(2).joinToString(",").reversed()
            "$pairs,$last3"
        }
        return if (showDecimals) {
            val df = DecimalFormat(".00", DecimalFormatSymbols(Locale.US))
            val dec = df.format(abs - intPart)
            "${sign}INR $grouped$dec"
        } else {
            "${sign}INR $grouped"
        }
    }

    fun formatDateDdMmYyyy(isoOrDate: String?): String {
        val raw = isoOrDate?.trim().orEmpty()
        if (raw.isEmpty()) return "-"
        if (Regex("""^\d{2}-\d{2}-\d{4}$""").matches(raw)) return raw
        val match = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(raw)
        if (match != null) {
            val (y, m, d) = match.destructured
            return "$d-$m-$y"
        }
        return raw
    }

    fun formatDateDdMmYyyy(epochMillis: Long): String {
        if (epochMillis <= 0L) return "-"
        return SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date(epochMillis))
    }

    fun findFirstInvalidStep(stepErrorCounts: List<Int>): Int {
        return stepErrorCounts.indexOfFirst { it > 0 }
    }

    fun scoreTraceabilityMatch(query: String, fields: List<String>): Int {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return 0
        var best = 0
        fields.forEachIndexed { idx, raw ->
            val v = raw.trim().lowercase(Locale.US)
            if (v.isEmpty()) return@forEachIndexed
            val score = when {
                v == q -> if (idx == 0) 100 else 85
                v.startsWith(q) -> if (idx == 0) 75 else 60
                v.contains(q) -> if (idx == 0) 50 else 30
                else -> 0
            }
            if (score > best) best = score
        }
        return best
    }
}
