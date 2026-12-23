package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.BomDefinitionRecord
import com.example.data.CompanyInfo
import com.example.data.ItemRecord
import com.example.data.ValveEngineeringEngine
import com.example.data.ValveEngineeringEngine.FlowUnit
import com.example.data.ValveEngineeringEngine.TaxSplitMode
import com.example.services.PrintAndExportService
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle

internal fun copyTextToClipboard(context: Context, label: String, text: String, onCopied: () -> Unit) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    onCopied()
}

internal fun sharePlainText(context: Context, subject: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, subject))
}

@Composable
internal fun EngineeringValidationBanner(errors: List<String>, warnings: List<String>) {
    val t = LocalGvplTheme.current
    AnimatedVisibility(visible = errors.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = t.dangerBg,
            border = BorderStroke(1.dp, t.dangerInk.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Fix Input Error", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.dangerInk)
                errors.forEach { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                }
            }
        }
    }
    AnimatedVisibility(visible = errors.isEmpty() && warnings.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = t.warningBg,
            border = BorderStroke(1.dp, t.warningInk.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Engineering Notice", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.warningInk)
                warnings.forEach { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = t.warningInk)
                }
            }
        }
    }
}

@Composable
internal fun FlowSizingTabCard(
    company: CompanyInfo,
    onFeedback: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    var cvInput by remember { mutableStateOf("45") }
    var flowText by remember { mutableStateOf("25") }
    var flowUnitKey by remember { mutableStateOf(FlowUnit.M3H.key) }
    var sgText by remember { mutableStateOf("1.0") }
    var dpText by remember { mutableStateOf("1.0") }
    var dpUnit by remember { mutableStateOf("bar") }
    var nps by remember { mutableStateOf("2\"") }
    var inletBarText by remember { mutableStateOf("6.0") }

    val cvVal = cvInput.toDoubleOrNull() ?: 0.0
    val flowVal = flowText.toDoubleOrNull() ?: Double.NaN
    val sgVal = sgText.toDoubleOrNull() ?: Double.NaN
    val dpVal = dpText.toDoubleOrNull() ?: Double.NaN
    val inletVal = inletBarText.toDoubleOrNull() ?: 0.0
    val flowUnit = FlowUnit.fromKey(flowUnitKey)

    val result = remember(flowVal, flowUnit, sgVal, dpVal, dpUnit, nps, inletVal) {
        ValveEngineeringEngine.calculateLiquidFlowSizing(
            flowValue = flowVal,
            flowUnit = flowUnit,
            specificGravity = sgVal,
            dpValue = dpVal,
            dpIsBar = dpUnit == "bar",
            nps = nps,
            inletPressureBar = inletVal
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GvplCard {
            Text("Quick Cv / Kv Bidirectional Converter", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ErpTextField(
                    value = cvInput,
                    onValueChange = { cvInput = it },
                    label = "Value (Cv or Kv)",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f).testTag("eng_cvkv_input")
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = "$cvInput Cv -> Kv",
                    value = "${ValveEngineeringEngine.fmt2(ValveEngineeringEngine.cvToKv(cvVal))} Kv",
                    valueColor = t.accentPrimary,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "$cvInput Kv -> Cv",
                    value = "${ValveEngineeringEngine.fmt2(ValveEngineeringEngine.kvToCv(cvVal))} Cv",
                    valueColor = t.successInk,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        GvplCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Liquid & Gas Quick Flow Sizing", style = MaterialTheme.typography.titleMedium, color = t.textPrimary, modifier = Modifier.weight(1f))
                val tone = when (result.sizingStatus) {
                    "OPTIMAL" -> BadgeTone.SUCCESS
                    "HIGH_VELOCITY", "CHOKED_RISK" -> BadgeTone.DANGER
                    else -> BadgeTone.WARNING
                }
                if (result.valid) {
                    StatusBadge(result.sizingStatus.replace("_", " "), tone)
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(
                        value = flowText,
                        onValueChange = { flowText = it },
                        label = "Flow Rate",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f).testTag("eng_flow_rate")
                    )
                    ErpDropdownField(
                        label = "Unit",
                        selectedValue = flowUnit.label,
                        options = FlowUnit.entries.map { it.label },
                        onSelect = { lbl -> flowUnitKey = FlowUnit.entries.first { it.label == lbl }.key },
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(
                        value = dpText,
                        onValueChange = { dpText = it },
                        label = "Pressure Drop dP",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f).testTag("eng_flow_dp")
                    )
                    ErpDropdownField(
                        label = "dP Unit",
                        selectedValue = dpUnit,
                        options = listOf("bar", "psi"),
                        onSelect = { dpUnit = it },
                        modifier = Modifier.weight(0.6f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(
                        value = sgText,
                        onValueChange = { sgText = it },
                        label = "Specific Gravity (SG)",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f)
                    )
                    ErpDropdownField(
                        label = "Valve NPS",
                        selectedValue = nps,
                        options = ValveEngineeringEngine.VALVE_NPS_SPECS.map { it.nps },
                        onSelect = { nps = it },
                        modifier = Modifier.weight(0.8f)
                    )
                    ErpTextField(
                        value = inletBarText,
                        onValueChange = { inletBarText = it },
                        label = "P1 (bar)",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(0.8f)
                    )
                }

                EngineeringValidationBanner(result.errors, result.warnings)

                if (result.valid) {
                    HorizontalDivider(color = t.border)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricPill(
                            label = "Required Liquid Cv",
                            value = ValveEngineeringEngine.fmt2(result.requiredCv),
                            valueColor = t.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPill(
                            label = "Required Liquid Kv",
                            value = ValveEngineeringEngine.fmt2(result.requiredKv),
                            valueColor = t.successInk,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    KeyValueLine("Flow Equivalent", "${ValveEngineeringEngine.fmt2(result.flowM3h)} m3/h | ${ValveEngineeringEngine.fmt2(result.flowGpm)} GPM", isMono = true)
                    KeyValueLine("Pressure Drop (dP)", "${ValveEngineeringEngine.fmt2(result.dpBar)} bar | ${ValveEngineeringEngine.fmt2(result.dpPsi)} psi", isMono = true)
                    KeyValueLine("Est. Bore Velocity (NPS $nps)", "${ValveEngineeringEngine.fmt2(result.estimatedVelocityMs)} m/s", isMono = true)
                    KeyValueLine("Gas / Steam Index Cv", "${ValveEngineeringEngine.fmt2(result.gasQuickCv)} (${if (result.gasChokedRisk) "Choked risk" else "Subcritical"})", isMono = true)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val text = "Flow Sizing (NPS $nps): Flow ${ValveEngineeringEngine.fmt2(result.flowM3h)} m3/h (${ValveEngineeringEngine.fmt2(result.flowGpm)} GPM), dP ${ValveEngineeringEngine.fmt2(result.dpBar)} bar, SG $sgText -> Cv ${ValveEngineeringEngine.fmt2(result.requiredCv)} / Kv ${ValveEngineeringEngine.fmt2(result.requiredKv)}, Velocity ${ValveEngineeringEngine.fmt2(result.estimatedVelocityMs)} m/s"
                                copyTextToClipboard(context, "Flow Sizing", text) { onFeedback("Flow sizing copied.") }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("eng_flow_copy_btn"),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Icon(GvplIcons.CopyDoc, contentDescription = "Copy Flow Sizing", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy")
                        }
                        Button(
                            onClick = {
                                val html = ValveEngineeringEngine.buildBrandedReportHtml(
                                    company = company,
                                    title = "Valve Cv / Kv Flow Sizing Sheet",
                                    subtitle = "Liquid sizing (ISA / IEC quick check) — Valve NPS $nps",
                                    rows = listOf(
                                        "Flow Rate" to "${ValveEngineeringEngine.fmt2(result.flowM3h)} m3/h (${ValveEngineeringEngine.fmt2(result.flowGpm)} US GPM)",
                                        "Specific Gravity (SG)" to sgText,
                                        "Pressure Drop (dP)" to "${ValveEngineeringEngine.fmt2(result.dpBar)} bar (${ValveEngineeringEngine.fmt2(result.dpPsi)} psi)",
                                        "Inlet Pressure (P1)" to "$inletBarText bar gauge",
                                        "Required Cv (US)" to ValveEngineeringEngine.fmt2(result.requiredCv),
                                        "Required Kv (Metric)" to ValveEngineeringEngine.fmt2(result.requiredKv),
                                        "Estimated Bore Velocity" to "${ValveEngineeringEngine.fmt2(result.estimatedVelocityMs)} m/s",
                                        "Gas / Steam Quick Index" to "${ValveEngineeringEngine.fmt2(result.gasQuickCv)} (${if (result.gasChokedRisk) "Choked risk" else "Subcritical"})",
                                        "Status" to result.sizingStatus.replace("_", " ")
                                    )
                                )
                                PrintAndExportService.printHtmlDocument(context, "GVPL_CvKv_Sizing_$nps", html)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("eng_flow_pdf_btn"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                        ) {
                            Icon(GvplIcons.ExportCsv, contentDescription = "Print Flow Sizing PDF", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PDF Sheet")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FlangeAndStandardsTabCard(
    company: CompanyInfo,
    onFeedback: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    var subMode by remember { mutableStateOf("FLANGES") }
    var classFilter by remember { mutableStateOf("150#") }
    var query by remember { mutableStateOf("") }

    val filteredFlanges = remember(classFilter, query) {
        val q = query.trim().lowercase()
        ValveEngineeringEngine.ASME_B16_5_FLANGES.filter { f ->
            (classFilter == "ALL" || f.pressureClass == classFilter) &&
                (q.isBlank() || f.nps.lowercase().contains(q) || "dn${f.dn}".contains(q) || f.pressureClass.lowercase().contains(q))
        }
    }

    val filteredCatalog = remember(query) {
        val q = query.trim().lowercase()
        ValveEngineeringEngine.GVPL_VALVE_TYPES.filter { v ->
            q.isBlank() ||
                v.code.lowercase().contains(q) ||
                v.label.lowercase().contains(q) ||
                v.family.lowercase().contains(q) ||
                v.categoryName.lowercase().contains(q)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FilterChipStrip(
            options = listOf(
                "FLANGES" to "ASME B16.5 Flanges",
                "CATALOG" to "34-Type Valve Catalog"
            ),
            selectedKey = subMode,
            onSelect = { subMode = it },
            testTagPrefix = "eng_ref_mode"
        )

        GvplCard {
            ErpTextField(
                value = query,
                onValueChange = { query = it },
                label = if (subMode == "FLANGES") "Search NPS / DN / Class" else "Search Valve Code / Family / Name",
                modifier = Modifier.testTag("eng_ref_search")
            )
            if (subMode == "FLANGES") {
                Spacer(Modifier.height(8.dp))
                FilterChipStrip(
                    options = listOf("ALL" to "All Classes", "150#" to "Class 150#", "300#" to "Class 300#", "600#" to "Class 600#"),
                    selectedKey = classFilter,
                    onSelect = { classFilter = it },
                    testTagPrefix = "eng_flange_cls"
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val res = PrintAndExportService.exportCsvAndShare(
                                context = context,
                                fileNamePrefix = "ASME_B16_5_Flanges_${classFilter.replace("#", "")}",
                                headers = listOf("NPS", "DN", "Class", "OD (mm)", "PCD (mm)", "Bolts", "Hole Dia (mm)", "Bolt Size (in)", "RF Height (mm)"),
                                rows = filteredFlanges.map {
                                    listOf(it.nps, "DN${it.dn}", it.pressureClass, ValveEngineeringEngine.fmt1(it.odMm), ValveEngineeringEngine.fmt1(it.pcdMm), it.boltCount.toString(), ValveEngineeringEngine.fmt1(it.holeDiaMm), it.boltSizeIn, ValveEngineeringEngine.fmt1(it.rfHeightMm))
                                }
                            )
                            onFeedback(res.getOrElse { it.message ?: "CSV export failed." })
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("eng_flange_csv_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("Export CSV")
                    }
                    Button(
                        onClick = {
                            val html = ValveEngineeringEngine.buildFlangeTableHtml(company, filteredFlanges, classFilter)
                            PrintAndExportService.printHtmlDocument(context, "GVPL_ASME_B16_5_Flanges", html)
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("eng_flange_pdf_btn"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                    ) {
                        Text("PDF Table")
                    }
                }
            } else {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val res = PrintAndExportService.exportCsvAndShare(
                            context = context,
                            fileNamePrefix = "GVPL_34_Valve_Catalog",
                            headers = listOf("Code", "Type", "Family", "Category", "Base 15mm Wt (kg)", "Lead Days", "Trim Components", "Routing"),
                            rows = filteredCatalog.map {
                                listOf(it.code, it.label, it.family, it.categoryName, ValveEngineeringEngine.fmt1(it.baseWeightKg15mm), ValveEngineeringEngine.fmt1(it.totalLeadDays), it.trimComponents.joinToString("; "), it.routeSummary)
                            }
                        )
                        onFeedback(res.getOrElse { it.message ?: "CSV export failed." })
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("eng_catalog_csv_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text("Export Catalog CSV (${filteredCatalog.size} types)")
                }
            }
        }

        if (subMode == "FLANGES") {
            filteredFlanges.forEach { f ->
                GvplCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("NPS ${f.nps}  (DN${f.dn})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                        StatusBadge("Class ${f.pressureClass}", BadgeTone.INFO)
                    }
                    Spacer(Modifier.height(6.dp))
                    KeyValueLine("OD / PCD", "${ValveEngineeringEngine.fmt1(f.odMm)} mm / ${ValveEngineeringEngine.fmt1(f.pcdMm)} mm", isMono = true)
                    KeyValueLine("Bolting", "${f.boltCount} x ${f.boltSizeIn} (Hole ${ValveEngineeringEngine.fmt1(f.holeDiaMm)} mm)", isMono = true)
                    KeyValueLine("Raised Face Height", "${ValveEngineeringEngine.fmt1(f.rfHeightMm)} mm", isMono = true)
                }
            }
        } else {
            filteredCatalog.forEach { v ->
                GvplCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${v.code} — ${v.label}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                            Text("${v.family} | ${v.categoryName}", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                        }
                        StatusBadge("${ValveEngineeringEngine.fmt1(v.totalLeadDays)}d lead", BadgeTone.INFO)
                    }
                    Spacer(Modifier.height(6.dp))
                    KeyValueLine("Base 15mm Wt", "${ValveEngineeringEngine.fmt1(v.baseWeightKg15mm)} kg", isMono = true)
                    Text("Trim: ${v.trimComponents.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                    Spacer(Modifier.height(4.dp))
                    Text("Route: ${v.routeSummary}", style = MaterialTheme.typography.labelSmall.merge(MonoCodeStyle), color = t.textMeta)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnitAndGstConverterTabCards(
    onFeedback: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    var category by remember { mutableStateOf("Pressure") }
    var inputVal by remember { mutableStateOf("100") }
    val v = inputVal.toDoubleOrNull() ?: 0.0
    val lines = remember(category, v) { ValveEngineeringEngine.convertUnitCategory(category, v) }

    var amountText by remember { mutableStateOf("100000") }
    var gstPctText by remember { mutableStateOf("18") }
    var exclusive by remember { mutableStateOf(true) }
    var taxSplit by remember { mutableStateOf(TaxSplitMode.LOCAL) }

    val amount = amountText.toDoubleOrNull() ?: Double.NaN
    val gstPct = gstPctText.toDoubleOrNull() ?: Double.NaN
    val gstResult = remember(amount, gstPct, exclusive, taxSplit) {
        ValveEngineeringEngine.calculateGst(amount, gstPct, exclusive, taxSplit)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GvplCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Industrial Unit Converter", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
                TextButton(
                    onClick = {
                        val txt = lines.joinToString("\n") { "${it.label}: ${it.value}" }
                        copyTextToClipboard(context, "Unit Conversion", txt) { onFeedback("Conversions copied.") }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("eng_unit_copy_btn")
                ) {
                    Text("Copy All")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Quantity",
                    selectedValue = category,
                    options = listOf("Pressure", "Length / Bore", "Weight", "Temperature", "Torque", "Flow / Cv-Kv"),
                    onSelect = { category = it },
                    modifier = Modifier.weight(1f)
                )
                ErpTextField(
                    value = inputVal,
                    onValueChange = { inputVal = it },
                    label = "Input Value",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f).testTag("eng_unit_input")
                )
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = t.border)
            Spacer(Modifier.height(6.dp))
            lines.forEach { ln ->
                KeyValueLine(ln.label, ln.value, isMono = true)
            }
        }

        GvplCard {
            Text("GST Commercial Invoice Calculator", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = "Amount",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f).testTag("eng_gst_amount")
                    )
                    ErpDropdownField(
                        label = "GST Slab",
                        selectedValue = "$gstPctText%",
                        options = listOf("0%", "5%", "12%", "18%", "28%"),
                        onSelect = { gstPctText = it.removeSuffix("%") },
                        modifier = Modifier.weight(0.7f)
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChipStrip(
                        options = listOf("EXCL" to "Exclusive (+GST)", "INCL" to "Inclusive (Extract)"),
                        selectedKey = if (exclusive) "EXCL" else "INCL",
                        onSelect = { exclusive = it == "EXCL" },
                        testTagPrefix = "eng_gst_mode"
                    )
                    FilterChipStrip(
                        options = TaxSplitMode.entries.map { it.key to it.label.substringBefore(" ") },
                        selectedKey = taxSplit.key,
                        onSelect = { taxSplit = TaxSplitMode.fromKey(it) },
                        testTagPrefix = "eng_gst_split"
                    )
                }
                EngineeringValidationBanner(gstResult.errors, emptyList())
                if (gstResult.valid) {
                    HorizontalDivider(color = t.border)
                    KeyValueLine("Taxable Value", ErpFormatters.inr(gstResult.taxableValue), isMono = true)
                    when (taxSplit) {
                        TaxSplitMode.LOCAL -> KeyValueLine(
                            "CGST (${ValveEngineeringEngine.fmt1(gstPct / 2)}%) + SGST (${ValveEngineeringEngine.fmt1(gstPct / 2)}%)",
                            "${ErpFormatters.inr(gstResult.cgstAmount)} + ${ErpFormatters.inr(gstResult.sgstAmount)}",
                            isMono = true
                        )
                        TaxSplitMode.INTERSTATE -> KeyValueLine("IGST (${ValveEngineeringEngine.fmt1(gstPct)}%)", ErpFormatters.inr(gstResult.igstAmount), isMono = true)
                        TaxSplitMode.WITHOUT_GST -> KeyValueLine("GST", "INR 0.00 (Without GST / Export)", isMono = true)
                    }
                    KeyValueLine("Invoice Grand Total", ErpFormatters.inr(gstResult.grandTotal), isMono = true)
                }
            }
        }
    }
}

@Composable
internal fun ErpRateAndBomPickerDialog(
    title: String,
    items: List<ItemRecord>,
    boms: List<BomDefinitionRecord>,
    includeBoms: Boolean,
    onPickItem: (ItemRecord) -> Unit,
    onPickBom: (BomDefinitionRecord, ValveEngineeringEngine.BomCostRollup) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var search by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(if (includeBoms && boms.isNotEmpty()) "BOM" else "ITEMS") }

    val filteredItems = remember(items, search) {
        val q = search.trim().lowercase()
        items.filter {
            q.isBlank() || it.itemName.lowercase().contains(q) || it.itemCode.lowercase().contains(q) || it.materialGrade.lowercase().contains(q)
        }.take(60)
    }
    val filteredBoms = remember(boms, items, search) {
        val q = search.trim().lowercase()
        boms.filter {
            q.isBlank() || it.parentItemName.lowercase().contains(q) || it.parentItemCode.lowercase().contains(q)
        }.take(50).map { it to ValveEngineeringEngine.computeBomRollup(it, items) }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = t.cardSurface,
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 600.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = t.textPrimary)
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") }
                }
                if (includeBoms) {
                    FilterChipStrip(
                        options = listOf("ITEMS" to "Item Master (${items.size})", "BOM" to "Valve BOMs (${boms.size})"),
                        selectedKey = tab,
                        onSelect = { tab = it },
                        testTagPrefix = "eng_picker_tab"
                    )
                }
                ErpTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = "Search name, code, or grade",
                    modifier = Modifier.testTag("eng_picker_search")
                )
                HorizontalDivider(color = t.border)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f, fill = false)) {
                    if (tab == "BOM" && includeBoms) {
                        items(filteredBoms, key = { it.first.id.ifBlank { it.first.parentItemName } }) { (bom, rollup) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = t.pageBackground,
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPickBom(bom, rollup) }
                            ) {
                                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(bom.parentItemName.ifBlank { bom.parentItemCode }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = t.textPrimary)
                                        Text("${rollup.componentCount} parts | RM: ${ErpFormatters.inr(rollup.totalRmCost)}", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    StatusBadge(ErpFormatters.inr(rollup.totalCost), BadgeTone.SUCCESS)
                                }
                            }
                        }
                    } else {
                        items(filteredItems, key = { it.id.ifBlank { it.itemCode + it.itemName } }) { item ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = t.pageBackground,
                                border = BorderStroke(1.dp, t.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPickItem(item) }
                            ) {
                                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.itemName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = t.textPrimary)
                                        Text("${item.itemCode.ifBlank { "No code" }} | ${item.materialGrade.ifBlank { item.itemType }} | ${item.uom}", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    StatusBadge(ErpFormatters.inr(item.price), BadgeTone.INFO)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
