package com.example.services

import android.content.Context
import com.example.data.CompanyInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface AiReportBlock {
    data class Heading(val level: Int, val text: String) : AiReportBlock
    data class Paragraph(val text: String) : AiReportBlock
    data class Bullets(val items: List<String>) : AiReportBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : AiReportBlock
}

object ScreenReportExporter {

    private fun splitPipeRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.drop(1)
        if (s.endsWith("|")) s = s.dropLast(1)
        return s.split("|").map { it.trim() }
    }

    private fun isTableSeparatorRow(line: String): Boolean {
        val trimmed = line.trim()
        if (!trimmed.contains("|")) return false
        val cells = splitPipeRow(trimmed)
        return cells.isNotEmpty() && cells.all { Regex("^:?-{2,}:?$").matches(it) }
    }

    fun parseReportBlocks(markdownText: String): List<AiReportBlock> {
        val lines = markdownText.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<AiReportBlock>()
        var i = 0
        val headingRegex = Regex("^(#{1,4})\\s+(.+)$")
        val bulletRegex = Regex("^([-*•]|\\d+\\.)\\s+(.+)$")

        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.isBlank()) {
                i++
                continue
            }

            if (line.contains("|") && i + 1 < lines.size && isTableSeparatorRow(lines[i + 1])) {
                val headers = splitPipeRow(line)
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size) {
                    val rowLine = lines[i].trim()
                    if (rowLine.isBlank() || !rowLine.contains("|")) break
                    val cells = splitPipeRow(rowLine).toMutableList()
                    while (cells.size < headers.size) cells += ""
                    rows += cells.take(headers.size)
                    i++
                }
                blocks += AiReportBlock.Table(headers, rows)
                continue
            }

            val headingMatch = headingRegex.find(line)
            if (headingMatch != null) {
                blocks += AiReportBlock.Heading(
                    level = headingMatch.groupValues[1].length,
                    text = headingMatch.groupValues[2].replace("**", "").trim()
                )
                i++
                continue
            }

            if (bulletRegex.matches(line)) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val bLine = lines[i].trim()
                    val m = bulletRegex.find(bLine) ?: break
                    items += m.groupValues[2].trim()
                    i++
                }
                blocks += AiReportBlock.Bullets(items)
                continue
            }

            val para = mutableListOf(line)
            i++
            while (i < lines.size) {
                val next = lines[i].trim()
                if (next.isBlank() ||
                    headingRegex.matches(next) ||
                    bulletRegex.matches(next) ||
                    (next.contains("|") && i + 1 < lines.size && isTableSeparatorRow(lines[i + 1]))
                ) {
                    break
                }
                para += next
                i++
            }
            blocks += AiReportBlock.Paragraph(para.joinToString(" "))
        }
        return blocks
    }

    fun exportAiReportCsv(context: Context, screenTitle: String, rawText: String): Result<String> {
        val blocks = parseReportBlocks(rawText)
        val tables = blocks.filterIsInstance<AiReportBlock.Table>()
        val slug = screenTitle.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "screen" }
        val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val prefix = "gvpl_gemini_${slug}_$dateStamp"

        if (tables.size == 1) {
            return PrintAndExportService.exportCsvAndShare(context, prefix, tables[0].headers, tables[0].rows)
        }
        if (tables.size > 1) {
            val maxCols = tables.maxOf { it.headers.size }
            val headers = listOf("Table") + (1..maxCols).map { "Column $it" }
            val rows = mutableListOf<List<String>>()
            tables.forEachIndexed { idx, tbl ->
                rows += listOf("Table ${idx + 1}") + tbl.headers
                tbl.rows.forEach { r -> rows += listOf("Table ${idx + 1}") + r }
            }
            return PrintAndExportService.exportCsvAndShare(context, prefix, headers, rows)
        }

        var currentSection = "Executive Summary"
        val rows = mutableListOf<List<String>>()
        blocks.forEach { blk ->
            when (blk) {
                is AiReportBlock.Heading -> currentSection = blk.text
                is AiReportBlock.Bullets -> blk.items.forEach { item ->
                    rows += listOf(currentSection, item.replace("**", ""))
                }
                is AiReportBlock.Paragraph -> rows += listOf(currentSection, blk.text.replace("**", ""))
                is AiReportBlock.Table -> Unit
            }
        }
        if (rows.isEmpty()) {
            rows += listOf("Screen Analysis", rawText.trim())
        }
        return PrintAndExportService.exportCsvAndShare(context, prefix, listOf("Section", "Finding / Detail"), rows)
    }

    private fun escHtml(v: String): String = v
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun formatBoldHtml(v: String): String =
        Regex("\\*\\*(.+?)\\*\\*").replace(escHtml(v)) { m -> "<strong>${m.groupValues[1]}</strong>" }

    fun buildBrandedAiReportHtml(
        company: CompanyInfo,
        screenTitle: String,
        financialYear: String,
        modelUsed: String,
        question: String?,
        rawText: String
    ): String {
        val blocks = parseReportBlocks(rawText)
        val todayStr = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())
        val renderedBlocks = blocks.joinToString("\n") { blk ->
            when (blk) {
                is AiReportBlock.Heading -> "<h3 class='sec-h'>${escHtml(blk.text)}</h3>"
                is AiReportBlock.Bullets -> "<ul class='sec-ul'>" + blk.items.joinToString("") { "<li>${formatBoldHtml(it)}</li>" } + "</ul>"
                is AiReportBlock.Table -> {
                    val ths = blk.headers.joinToString("") { "<th>${escHtml(it)}</th>" }
                    val trs = blk.rows.joinToString("") { row ->
                        "<tr>" + row.joinToString("") { cell -> "<td>${formatBoldHtml(cell.ifBlank { "-" })}</td>" } + "</tr>"
                    }
                    "<table><thead><tr>$ths</tr></thead><tbody>$trs</tbody></table>"
                }
                is AiReportBlock.Paragraph -> "<p class='sec-p'>${formatBoldHtml(blk.text)}</p>"
            }
        }

        val coName = company.companyName.ifBlank { "Ghanshyam Valves Private Limited" }
        val qHtml = if (!question.isNullOrBlank()) {
            "<div class='q-box'><strong>Prompt / Query:</strong> ${escHtml(question)}</div>"
        } else {
            ""
        }

        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8" />
            <style>
              @page { size: A4 portrait; margin: 10mm; }
              * { box-sizing: border-box; }
              body { font-family: Arial, Helvetica, sans-serif; color: #0F172A; font-size: 11px; margin: 0; padding: 8px; background: #FFFFFF; }
              .sheet-wrap { border: 1.5px solid #1E293B; background: #FFFFFF; }
              .gvpl-lh { width: 100%; background: #FFFFFF; padding: 4px 6px 2px 6px; border-bottom: 1.5px solid #1E293B; }
              .gvpl-lh img { width: 100%; height: auto; display: block; object-fit: contain; }
              .docbar { display: flex; justify-content: space-between; align-items: center; padding: 6px 10px; background: #EEF2F7; border-bottom: 1.5px solid #1E293B; }
              .doctitle { font-size: 13px; font-weight: 800; color: #0F172A; text-transform: uppercase; letter-spacing: 0.4px; }
              .metabar { display: flex; flex-wrap: wrap; gap: 12px; padding: 6px 10px; background: #F8FAFC; border-bottom: 1px solid #CBD5E1; font-size: 10px; color: #334155; }
              .sheet-body { position: relative; padding: 12px; min-height: 205mm; }
              .gvpl-wm { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; z-index: 0; overflow: hidden; }
              .gvpl-wm img { width: 68%; max-width: 420px; height: auto; opacity: 0.08; transform: rotate(-22deg); object-fit: contain; }
              .sheet-content { position: relative; z-index: 1; }
              .sec-h { font-size: 11.5px; font-weight: 800; color: #0B57A4; text-transform: uppercase; margin: 12px 0 5px; border-bottom: 1px solid #CBD5E1; padding-bottom: 2px; }
              .sec-p { margin: 4px 0 8px; line-height: 1.48; }
              .sec-ul { margin: 4px 0 9px 18px; padding: 0; line-height: 1.48; }
              .sec-ul li { margin-bottom: 3px; }
              table { width: 100%; border-collapse: collapse; margin: 8px 0 12px; }
              th, td { border: 1px solid #475569; padding: 5px 7px; text-align: left; vertical-align: top; font-size: 10px; }
              th { background: rgba(241, 245, 249, 0.92); font-weight: 700; color: #0F172A; }
              .q-box { background: #EFF6FF; border: 1px solid #BFDBFE; border-radius: 4px; padding: 6px 9px; margin-bottom: 10px; font-size: 10.5px; }
              .ftr { display: flex; justify-content: space-between; padding: 6px 10px; background: #F8FAFC; border-top: 1px solid #94A3B8; font-size: 9.5px; color: #475569; }
            </style>
            </head>
            <body>
              <div class="sheet-wrap">
                <div class="gvpl-lh"><img src="__GVPL_LETTERHEAD_DATA_URI__" alt="GVPL Letterhead" /></div>
                <div class="docbar">
                  <div class="doctitle">AI Screen Analysis &amp; Operational Report</div>
                  <div style="font-family:monospace;font-size:10px;">FY ${escHtml(financialYear)} &nbsp;|&nbsp; $todayStr</div>
                </div>
                <div class="metabar">
                  <div><strong>Active Screen:</strong> ${escHtml(screenTitle)}</div>
                  <div><strong>Model:</strong> ${escHtml(modelUsed.ifBlank { "Gemini AI" })}</div>
                  <div><strong>Organization:</strong> ${escHtml(coName)}</div>
                </div>
                <div class="sheet-body">
                  <div class="gvpl-wm"><img src="__GVPL_WATERMARK_DATA_URI__" alt="" /></div>
                  <div class="sheet-content">
                    $qHtml
                    $renderedBlocks
                  </div>
                </div>
                <div class="ftr">
                  <span>Generated by GVPL Nexus ERP Screen Copilot (${escHtml(screenTitle)})</span>
                  <span>Grounded strictly in live workspace state</span>
                </div>
              </div>
            </body>
            </html>
        """.trimIndent()
    }
}
