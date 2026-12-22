package com.example.data

import java.util.Calendar
import java.util.Date

data class FyDateBounds(
    val startIso: String,
    val endIso: String,
    val startYear: Int,
    val endYear: Int
)

object FinancialYearHelper {

    fun computeIndianFy(date: Date = Date()): String {
        val cal = Calendar.getInstance().apply { time = date }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1 // 1 = Jan .. 12 = Dec
        val startYear = if (month >= 4) year else year - 1
        val yy1 = (startYear % 100).toString().padStart(2, '0')
        val yy2 = ((startYear + 1) % 100).toString().padStart(2, '0')
        return "$yy1-$yy2"
    }

    fun getFyDateBounds(fy: String): FyDateBounds {
        val match = Regex("^(\\d{2})-(\\d{2})$").find(fy.trim())
        val baseStart = match?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { 2000 + it }
            ?: (2000 + (computeIndianFy().take(2).toIntOrNull() ?: 26))
        val baseEnd = baseStart + 1
        return FyDateBounds(
            startIso = "$baseStart-04-01",
            endIso = "$baseEnd-03-31",
            startYear = baseStart,
            endYear = baseEnd
        )
    }

    fun parseFlexibleDate(raw: String?): Date? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val s = trimmed.take(10)

        val iso = Regex("^(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})$").find(s)
        if (iso != null) {
            val y = iso.groupValues[1].toIntOrNull() ?: return null
            val m = iso.groupValues[2].toIntOrNull() ?: return null
            val d = iso.groupValues[3].toIntOrNull() ?: return null
            return Calendar.getInstance().apply {
                isLenient = false
                clear()
                set(y, m - 1, d)
            }.runCatching { time }.getOrNull()
        }

        val dmy = Regex("^(\\d{1,2})[-/](\\d{1,2})[-/](\\d{4})$").find(s)
        if (dmy != null) {
            val d = dmy.groupValues[1].toIntOrNull() ?: return null
            val m = dmy.groupValues[2].toIntOrNull() ?: return null
            val y = dmy.groupValues[3].toIntOrNull() ?: return null
            return Calendar.getInstance().apply {
                isLenient = false
                clear()
                set(y, m - 1, d)
            }.runCatching { time }.getOrNull()
        }

        return null
    }

    fun extractFyFromDocNo(docNo: String?): String? {
        if (docNo.isNullOrBlank()) return null
        val m = Regex("/(\\d{2}-\\d{2})/").find(docNo)
        return m?.groupValues?.getOrNull(1)
    }

    fun resolveRecordFy(docNo: String?, dateStr: String?): String? {
        extractFyFromDocNo(docNo)?.let { return it }
        parseFlexibleDate(dateStr)?.let { return computeIndianFy(it) }
        return null
    }

    fun belongsToFy(
        targetFy: String,
        docNo: String?,
        dateStr: String?,
        allowLegacyAll: Boolean = false
    ): Boolean {
        if (allowLegacyAll || targetFy.isBlank()) return true
        val resolved = resolveRecordFy(docNo, dateStr) ?: return targetFy == computeIndianFy()
        return resolved == targetFy
    }

    fun buildAvailableFys(
        docPairs: List<Pair<String?, String?>>,
        workspaceFy: String?
    ): List<String> {
        val currentFy = computeIndianFy()
        val prevStart = (currentFy.take(2).toIntOrNull() ?: 26) - 1
        val prevFy = "${prevStart.toString().padStart(2, '0')}-${(prevStart + 1).toString().padStart(2, '0')}"

        val set = linkedSetOf(currentFy, prevFy)
        val trimmedWs = workspaceFy?.trim().orEmpty()
        if (Regex("^\\d{2}-\\d{2}$").matches(trimmedWs)) {
            set.add(trimmedWs)
        }
        docPairs.forEach { (docNo, dateStr) ->
            resolveRecordFy(docNo, dateStr)?.let { set.add(it) }
        }
        return set.sortedDescending()
    }

    fun nextFyScopedDocNo(
        prefix: String,
        fy: String,
        existingDocNos: List<String?>,
        padDigits: Int = 0
    ): String {
        val cleanFy = fy.trim().ifBlank { computeIndianFy() }
        val regex = Regex("^${Regex.escape(prefix)}/${Regex.escape(cleanFy)}/(\\d+)$", RegexOption.IGNORE_CASE)
        var maxNum = 0
        existingDocNos.forEach { raw ->
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isNotEmpty()) {
                val m = regex.find(trimmed)
                val n = m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                if (n > maxNum) maxNum = n
            }
        }
        val nextVal = maxNum + 1
        val suffix = if (padDigits > 0) nextVal.toString().padStart(padDigits, '0') else nextVal.toString()
        return "$prefix/$cleanFy/$suffix"
    }
}
