package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BomDefinitionRecord
import com.example.data.CompanyInfo
import com.example.data.GvplSalesCatalog
import com.example.data.ItemRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesLineItem
import com.example.data.ValveEngineeringEngine
import com.example.data.ValveEngineeringEngine.CostingInput
import com.example.data.ValveEngineeringEngine.PressureUnit
import com.example.data.ValveEngineeringEngine.PricingMode
import com.example.data.ValveEngineeringEngine.SeatType
import com.example.data.ValveEngineeringEngine.TaxSplitMode
import com.example.data.ValveEngineeringEngine.ValveTestCategory
import com.example.data.ValveEngineeringEngine.WeightShape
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
import com.example.viewmodel.ErpViewModel
import kotlinx.coroutines.launch

@Composable
fun EngineeringToolsScreen(viewModel: ErpViewModel) {
    val t = LocalGvplTheme.current
    val items by viewModel.items.collectAsStateWithLifecycle()
    val boms by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showFeedback: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    var activeTab by remember { mutableStateOf("WEIGHT") }

    // Cross-tab handoff state: Weight -> Costing
    var sharedRmCost by remember { mutableStateOf("1450") }
    var sharedRmSource by remember { mutableStateOf("") }
    var sharedBodyMaterial by remember { mutableStateOf("ASTM A105 / WCB") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GvplCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Valve Engineering Tools",
                                style = MaterialTheme.typography.titleLarge,
                                color = t.textPrimary
                            )
                            Text(
                                text = "Weight & wastage, exact ASME B16.34 / API 598 Table 4 & 6, Costing & Quotes, Cv/Kv sizing, Flanges & converters",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(label = "B16.34 / 598", tone = BadgeTone.INFO)
                    }
                }
            }

            item {
                FilterChipStrip(
                    options = listOf(
                        "WEIGHT" to "Alloy Weight",
                        "PRESSURE" to "API 598 Test",
                        "COSTING" to "Cost & Quote",
                        "FLOW" to "Cv / Kv Flow",
                        "STANDARDS" to "Flanges & Catalog",
                        "CONVERTER" to "Unit & GST"
                    ),
                    selectedKey = activeTab,
                    onSelect = { activeTab = it },
                    testTagPrefix = "eng_tab"
                )
            }

            item {
                AnimatedContent(targetState = activeTab, label = "eng_tab_content") { tab ->
                    when (tab) {
                        "WEIGHT" -> AlloyWeightCalculatorCard(
                            company = company,
                            items = items,
                            onSendRmToCosting = { unitRmCost, gradeLabel ->
                                sharedRmCost = ValveEngineeringEngine.fmt2(unitRmCost)
                                sharedRmSource = "From Weight Calculator ($gradeLabel)"
                                sharedBodyMaterial = gradeLabel
                                activeTab = "COSTING"
                                showFeedback("Sent RM cost ${ErpFormatters.inr(unitRmCost)}/pc to Cost & Quote.")
                            },
                            onFeedback = showFeedback
                        )
                        "PRESSURE" -> Api598PressureLookupCard(
                            company = company,
                            onFeedback = showFeedback
                        )
                        "COSTING" -> ValveCostEstimatorCard(
                            company = company,
                            items = items,
                            boms = boms,
                            rmCostText = sharedRmCost,
                            onRmCostChange = { sharedRmCost = it },
                            rmSourceLabel = sharedRmSource,
                            onClearRmSource = { sharedRmSource = "" },
                            bodyMaterial = sharedBodyMaterial,
                            onBodyMaterialChange = { sharedBodyMaterial = it },
                            onCreateSalesQuotation = { draft ->
                                viewModel.requestSalesQuotationFromDraft(draft)
                            },
                            onFeedback = showFeedback
                        )
                        "FLOW" -> FlowSizingTabCard(company = company, onFeedback = showFeedback)
                        "STANDARDS" -> FlangeAndStandardsTabCard(company = company, onFeedback = showFeedback)
                        "CONVERTER" -> UnitAndGstConverterTabCards(onFeedback = showFeedback)
                    }
                }
            }
        }
        SnackbarHost(hostState = snackbarHostState)
    }
}

@Composable
private fun AlloyWeightCalculatorCard(
    company: CompanyInfo,
    items: List<ItemRecord>,
    onSendRmToCosting: (Double, String) -> Unit,
    onFeedback: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    var shapeKey by remember { mutableStateOf(WeightShape.ROUND_BAR.key) }
    var alloyKey by remember { mutableStateOf(ValveEngineeringEngine.VALVE_ALLOYS.first().key) }
    var dimA by remember { mutableStateOf("75") }
    var dimB by remember { mutableStateOf("35") }
    var lengthMm by remember { mutableStateOf("1000") }
    var qtyText by remember { mutableStateOf("10") }
    var ratePerKgText by remember { mutableStateOf("115") }
    var wastagePctText by remember { mutableStateOf("5") }
    var rateSource by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }

    val shape = WeightShape.fromKey(shapeKey)
    val alloy = ValveEngineeringEngine.VALVE_ALLOYS.firstOrNull { it.key == alloyKey }
        ?: ValveEngineeringEngine.VALVE_ALLOYS.first()

    val res = remember(shape, alloy, dimA, dimB, lengthMm, qtyText, ratePerKgText, wastagePctText) {
        ValveEngineeringEngine.calculateWeight(
            shape = shape,
            densityGcm3 = alloy.densityGcm3,
            dimAMm = dimA.toDoubleOrNull() ?: Double.NaN,
            dimBMm = if (shape == WeightShape.HOLLOW_PIPE || shape == WeightShape.FLANGE_RING || shape == WeightShape.PLATE_FLAT) {
                dimB.toDoubleOrNull() ?: Double.NaN
            } else 0.0,
            lengthOrThicknessMm = lengthMm.toDoubleOrNull() ?: Double.NaN,
            qty = qtyText.toDoubleOrNull() ?: Double.NaN,
            ratePerKg = ratePerKgText.toDoubleOrNull() ?: Double.NaN,
            wastagePct = wastagePctText.toDoubleOrNull() ?: Double.NaN
        )
    }

    val dimSummary = when (shape) {
        WeightShape.ROUND_BAR -> "OD ${dimA}mm x L ${lengthMm}mm"
        WeightShape.SQUARE_BAR -> "Side ${dimA}mm x L ${lengthMm}mm"
        WeightShape.HEX_BAR -> "AF ${dimA}mm x L ${lengthMm}mm"
        WeightShape.PLATE_FLAT -> "W ${dimA}mm x T ${dimB}mm x L ${lengthMm}mm"
        WeightShape.HOLLOW_PIPE, WeightShape.FLANGE_RING -> "OD ${dimA}mm / ID ${dimB}mm x L/T ${lengthMm}mm"
    }

    if (showPicker) {
        ErpRateAndBomPickerDialog(
            title = "Pull RM Rate from Item Master",
            items = items,
            boms = emptyList(),
            includeBoms = false,
            onPickItem = { it ->
                if (it.price > 0.0) {
                    ratePerKgText = ValveEngineeringEngine.fmt2(it.price)
                    rateSource = "Item: ${it.itemCode.ifBlank { it.itemName }}"
                }
                showPicker = false
                onFeedback("Pulled rate ${ErpFormatters.inr(it.price)} from ${it.itemName}.")
            },
            onPickBom = { _, _ -> showPicker = false },
            onDismiss = { showPicker = false }
        )
    }

    GvplCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Raw Material Weight & Cost", style = MaterialTheme.typography.titleMedium, color = t.textPrimary, modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = { showPicker = true },
                modifier = Modifier.heightIn(min = 48.dp).testTag("eng_weight_pick_item_btn"),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("Pull Rate")
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ErpDropdownField(
                label = "Section / Forging Shape",
                selectedValue = shape.label,
                options = WeightShape.entries.map { it.label },
                onSelect = { lbl -> shapeKey = WeightShape.entries.first { it.label == lbl }.key }
            )
            ErpDropdownField(
                label = "Valve Material Grade",
                selectedValue = alloy.label,
                options = ValveEngineeringEngine.VALVE_ALLOYS.map { it.label },
                onSelect = { lbl ->
                    val picked = ValveEngineeringEngine.VALVE_ALLOYS.first { it.label == lbl }
                    alloyKey = picked.key
                    if (rateSource.isBlank()) ratePerKgText = ValveEngineeringEngine.fmt1(picked.defaultRatePerKg)
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val labelA = when (shape) {
                    WeightShape.ROUND_BAR -> "Diameter OD (mm)"
                    WeightShape.HOLLOW_PIPE, WeightShape.FLANGE_RING -> "Outer Dia OD (mm)"
                    WeightShape.SQUARE_BAR -> "Side Width (mm)"
                    WeightShape.HEX_BAR -> "Across Flats AF (mm)"
                    WeightShape.PLATE_FLAT -> "Width (mm)"
                }
                ErpTextField(
                    value = dimA,
                    onValueChange = { dimA = it },
                    label = labelA,
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f).testTag("eng_weight_dim_a")
                )
                if (shape == WeightShape.HOLLOW_PIPE || shape == WeightShape.FLANGE_RING || shape == WeightShape.PLATE_FLAT) {
                    ErpTextField(
                        value = dimB,
                        onValueChange = { dimB = it },
                        label = if (shape == WeightShape.PLATE_FLAT) "Thickness (mm)" else "Inner Bore ID (mm)",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f).testTag("eng_weight_dim_b")
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = lengthMm,
                    onValueChange = { lengthMm = it },
                    label = if (shape == WeightShape.FLANGE_RING) "Thickness (mm)" else "Length (mm)",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f).testTag("eng_weight_length")
                )
                ErpTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = "Qty (Nos)",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(0.8f).testTag("eng_weight_qty")
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = ratePerKgText,
                    onValueChange = {
                        ratePerKgText = it
                        rateSource = ""
                    },
                    label = "Rate / kg (INR)",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f).testTag("eng_weight_rate")
                )
                ErpTextField(
                    value = wastagePctText,
                    onValueChange = { wastagePctText = it },
                    label = "Kerf / Wastage %",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(0.9f).testTag("eng_weight_wastage")
                )
            }
            if (rateSource.isNotBlank()) {
                StatusBadge("Live ERP: $rateSource", BadgeTone.SUCCESS)
            }

            EngineeringValidationBanner(res.errors, res.warnings)

            if (res.valid) {
                val qty = qtyText.toDoubleOrNull() ?: 1.0
                val rate = ratePerKgText.toDoubleOrNull() ?: 0.0
                val wast = wastagePctText.toDoubleOrNull() ?: 0.0

                HorizontalDivider(color = t.border)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricPill("Net Unit Wt", "${ValveEngineeringEngine.fmt3(res.unitNetKg)} kg", valueColor = t.textPrimary, modifier = Modifier.weight(1f))
                    MetricPill("Gross Unit Wt (+${ValveEngineeringEngine.fmt1(wast)}%)", "${ValveEngineeringEngine.fmt3(res.unitGrossKg)} kg", valueColor = t.accentPrimary, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricPill("Total Gross Wt", "${ValveEngineeringEngine.fmt3(res.totalGrossKg)} kg (${ValveEngineeringEngine.fmt3(res.totalMetricTons)} MT)", modifier = Modifier.weight(1f))
                    MetricPill("Total RM Cost", ErpFormatters.inr(res.totalMaterialCost), valueColor = t.successInk, modifier = Modifier.weight(1f))
                }
                KeyValueLine("Density", "${alloy.densityGcm3} g/cm3 (${alloy.specNote})", isMono = true)
                KeyValueLine("Cutting Allowance", "${ValveEngineeringEngine.fmt3(res.wastageKg)} kg", isMono = true)
                KeyValueLine("Unit Material Cost", ErpFormatters.inr(res.unitMaterialCost), isMono = true)

                Button(
                    onClick = { onSendRmToCosting(res.unitMaterialCost, alloy.label.substringBefore(" (")) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("eng_send_rm_costing_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Icon(GvplIcons.SendArrow, contentDescription = "Send RM Cost to Costing", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Send Unit RM Cost to Costing")
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val txt = ValveEngineeringEngine.buildWeightShareText(company, shape, alloy, dimSummary, qty, wast, rate, res)
                            copyTextToClipboard(context, "RM Weight", txt) { onFeedback("Weight estimate copied.") }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("eng_weight_copy_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) { Text("Copy") }
                    OutlinedButton(
                        onClick = {
                            val html = ValveEngineeringEngine.buildBrandedReportHtml(
                                company = company,
                                title = "Raw Material Weight & Cost Estimate",
                                subtitle = "${shape.label} — ${alloy.label}",
                                rows = listOf(
                                    "Dimensions" to dimSummary,
                                    "Density" to "${alloy.densityGcm3} g/cm3",
                                    "Quantity" to "${ValveEngineeringEngine.fmtQty(qty)} Nos",
                                    "Cutting / Saw Kerf Wastage" to "${ValveEngineeringEngine.fmt1(wast)}%",
                                    "Net Unit Weight" to "${ValveEngineeringEngine.fmt3(res.unitNetKg)} kg",
                                    "Gross Unit Weight" to "${ValveEngineeringEngine.fmt3(res.unitGrossKg)} kg",
                                    "Total Gross Weight" to "${ValveEngineeringEngine.fmt3(res.totalGrossKg)} kg (${ValveEngineeringEngine.fmt3(res.totalMetricTons)} MT)",
                                    "Rate per kg" to ErpFormatters.inr(rate),
                                    "Unit RM Cost" to ErpFormatters.inr(res.unitMaterialCost),
                                    "Total Estimated RM Cost" to ErpFormatters.inr(res.totalMaterialCost)
                                )
                            )
                            PrintAndExportService.printHtmlDocument(context, "GVPL_RM_Weight", html)
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("eng_weight_pdf_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) { Text("PDF") }
                    OutlinedButton(
                        onClick = {
                            val csvRes = PrintAndExportService.exportCsvAndShare(
                                context,
                                "GVPL_RM_Weight",
                                listOf("Shape", "Grade", "Dimensions", "Qty", "Wastage %", "Net Unit kg", "Gross Unit kg", "Total Gross kg", "Rate/kg", "Total Cost"),
                                listOf(listOf(shape.label, alloy.label, dimSummary, ValveEngineeringEngine.fmtQty(qty), ValveEngineeringEngine.fmt1(wast), ValveEngineeringEngine.fmt3(res.unitNetKg), ValveEngineeringEngine.fmt3(res.unitGrossKg), ValveEngineeringEngine.fmt3(res.totalGrossKg), ValveEngineeringEngine.fmt2(rate), ValveEngineeringEngine.fmt2(res.totalMaterialCost)))
                            )
                            onFeedback(csvRes.getOrElse { it.message ?: "CSV export failed." })
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("eng_weight_csv_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) { Text("CSV") }
                }
            }
        }
    }
}

@Composable
private fun Api598PressureLookupCard(
    company: CompanyInfo,
    onFeedback: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    var pressureClass by remember { mutableStateOf("800#") }
    var matGroupKey by remember { mutableStateOf(ValveEngineeringEngine.MATERIAL_GROUPS.first().key) }
    var nps by remember { mutableStateOf("2\"") }
    var valveCatKey by remember { mutableStateOf(ValveTestCategory.NON_CHECK.key) }
    var seatKey by remember { mutableStateOf(SeatType.METAL.key) }
    var unitKey by remember { mutableStateOf(PressureUnit.BAR.key) }

    val unit = PressureUnit.fromKey(unitKey)
    val valveCat = ValveTestCategory.fromKey(valveCatKey)
    val seat = SeatType.fromKey(seatKey)
    val res = remember(pressureClass, matGroupKey, nps, valveCat, seat) {
        ValveEngineeringEngine.calculateApi598(pressureClass, matGroupKey, nps, valveCat, seat)
    }

    GvplCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("API 598 / ASME B16.34 Test", style = MaterialTheme.typography.titleMedium, color = t.textPrimary, modifier = Modifier.weight(1f))
            StatusBadge(if (res.isPnSeries) "EN PN" else res.materialGroup.asmeTable, BadgeTone.INFO)
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Class / PN",
                    selectedValue = pressureClass,
                    options = ValveEngineeringEngine.PRESSURE_CLASSES,
                    onSelect = { pressureClass = it },
                    modifier = Modifier.weight(1f)
                )
                ErpDropdownField(
                    label = "Nominal Size",
                    selectedValue = nps,
                    options = ValveEngineeringEngine.VALVE_NPS_SPECS.map { "${it.nps} (DN${it.dn})" },
                    onSelect = { lbl -> nps = lbl.substringBefore(" ") },
                    modifier = Modifier.weight(1f)
                )
            }
            ErpDropdownField(
                label = "Body Material Group (ASME B16.34)",
                selectedValue = res.materialGroup.label,
                options = ValveEngineeringEngine.MATERIAL_GROUPS.map { it.label },
                onSelect = { lbl -> matGroupKey = ValveEngineeringEngine.MATERIAL_GROUPS.first { it.label == lbl }.key }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Valve Type",
                    selectedValue = valveCat.label,
                    options = ValveTestCategory.entries.map { it.label },
                    onSelect = { lbl -> valveCatKey = ValveTestCategory.entries.first { it.label == lbl }.key },
                    modifier = Modifier.weight(1.2f)
                )
                ErpDropdownField(
                    label = "Seat Type",
                    selectedValue = seat.label,
                    options = SeatType.entries.map { it.label },
                    onSelect = { lbl -> seatKey = SeatType.entries.first { it.label == lbl }.key },
                    modifier = Modifier.weight(1f)
                )
            }

            FilterChipStrip(
                options = PressureUnit.entries.map { it.key to it.label },
                selectedKey = unitKey,
                onSelect = { unitKey = it },
                testTagPrefix = "eng_p598_unit"
            )

            HorizontalDivider(color = t.border)

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Hydrostatic Shell Test (1.5x CWP)", style = MaterialTheme.typography.labelMedium, color = t.textSecondary)
                    Text(
                        text = "${ValveEngineeringEngine.fmt1(unit.fromBar(res.shellHydroBar))} ${unit.shortLabel}  |  Min Hold: ${res.shellDurationSec} s",
                        style = MaterialTheme.typography.titleLarge.merge(MonoCodeStyle).copy(fontWeight = FontWeight.Bold),
                        color = t.accentPrimary
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = "Hydro Seat (1.1x)",
                    value = "${ValveEngineeringEngine.fmt1(unit.fromBar(res.seatHydroBar))} ${unit.shortLabel}",
                    valueColor = t.successInk,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Air Seat (Low P)",
                    value = "${ValveEngineeringEngine.fmt1(unit.fromBar(res.pneumaticLowBarMin))}-${ValveEngineeringEngine.fmt1(unit.fromBar(res.pneumaticLowBarMax))} ${unit.shortLabel}",
                    valueColor = t.warningInk,
                    modifier = Modifier.weight(1f)
                )
            }

            KeyValueLine("Baseline CWP (-29 C to 38 C)", "${ValveEngineeringEngine.fmt1(unit.fromBar(res.cwpBar))} ${unit.shortLabel}", isMono = true)
            if (res.backseatHydroBar != null && res.backseatDurationSec != null) {
                KeyValueLine("Hydro Backseat (1.1x)", "${ValveEngineeringEngine.fmt1(unit.fromBar(res.backseatHydroBar))} ${unit.shortLabel} | ${res.backseatDurationSec} s", isMono = true)
            }
            KeyValueLine("Table 4 Shell Duration", "${res.shellDurationSec} sec minimum", isMono = true)
            KeyValueLine("Table 4 Closure Duration", "${res.closureDurationSec} sec minimum", isMono = true)
            KeyValueLine("Shell Leakage Limit", res.shellLeakageRule, isMono = false)
            KeyValueLine("Table 6 Closure Limit", res.closureLeakageSummary, isMono = true)

            res.notes.forEach { n ->
                Text(n, style = MaterialTheme.typography.labelSmall, color = t.textMeta)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val txt = ValveEngineeringEngine.buildApi598ShareText(company, res, unit)
                        copyTextToClipboard(context, "API 598 Test", txt) { onFeedback("API 598 test sheet copied.") }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("eng_api598_copy_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) { Text("Copy") }
                Button(
                    onClick = {
                        val rows = mutableListOf(
                            "Standard" to res.standardLabel,
                            "Material Group" to res.materialGroup.label,
                            "Pressure Class" to res.pressureClass,
                            "Nominal Size" to "NPS ${res.npsSpec.nps} (DN${res.npsSpec.dn})",
                            "Valve Type" to valveCat.label,
                            "Seat Type" to seat.label,
                            "CWP Rating" to "${ValveEngineeringEngine.fmt1(unit.fromBar(res.cwpBar))} ${unit.shortLabel}",
                            "Hydro Shell (1.5x)" to "${ValveEngineeringEngine.fmt1(unit.fromBar(res.shellHydroBar))} ${unit.shortLabel} | ${res.shellDurationSec} s min"
                        )
                        if (res.backseatHydroBar != null && res.backseatDurationSec != null) {
                            rows.add("Hydro Backseat (1.1x)" to "${ValveEngineeringEngine.fmt1(unit.fromBar(res.backseatHydroBar))} ${unit.shortLabel} | ${res.backseatDurationSec} s min")
                        }
                        rows.add("Hydro Closure Seat (1.1x)" to "${ValveEngineeringEngine.fmt1(unit.fromBar(res.seatHydroBar))} ${unit.shortLabel} | ${res.closureDurationSec} s min")
                        rows.add("Pneumatic Air Seat" to "${ValveEngineeringEngine.fmt1(unit.fromBar(res.pneumaticLowBarMin))} - ${ValveEngineeringEngine.fmt1(unit.fromBar(res.pneumaticLowBarMax))} ${unit.shortLabel}")
                        rows.add("Shell Leakage Limit" to res.shellLeakageRule)
                        rows.add("Closure Leakage Limit (Table 6)" to res.closureLeakageSummary)
                        val html = ValveEngineeringEngine.buildBrandedReportHtml(
                            company = company,
                            title = "API 598 Hydrostatic & Pneumatic Test Sheet",
                            subtitle = "${res.pressureClass} | NPS ${res.npsSpec.nps} | ${res.materialGroup.shortLabel}",
                            rows = rows
                        )
                        PrintAndExportService.printHtmlDocument(context, "GVPL_API598_${res.pressureClass}", html)
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("eng_api598_pdf_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) { Text("PDF Sheet") }
                OutlinedButton(
                    onClick = {
                        val csvRes = PrintAndExportService.exportCsvAndShare(
                            context,
                            "GVPL_API598_${res.pressureClass.replace("#", "")}",
                            listOf("Standard", "Class", "Group", "NPS", "DN", "CWP bar", "Shell bar", "Seat bar", "Backseat bar", "Shell s", "Closure s", "Table 6 Limit"),
                            listOf(listOf(res.standardLabel, res.pressureClass, res.materialGroup.shortLabel, res.npsSpec.nps, "DN${res.npsSpec.dn}", ValveEngineeringEngine.fmt1(res.cwpBar), ValveEngineeringEngine.fmt1(res.shellHydroBar), ValveEngineeringEngine.fmt1(res.seatHydroBar), res.backseatHydroBar?.let { ValveEngineeringEngine.fmt1(it) } ?: "N/A", res.shellDurationSec.toString(), res.closureDurationSec.toString(), res.closureLeakageSummary))
                        )
                        onFeedback(csvRes.getOrElse { it.message ?: "CSV export failed." })
                    },
                    modifier = Modifier.weight(0.8f).heightIn(min = 48.dp).testTag("eng_api598_csv_btn"),
                    shape = RoundedCornerShape(6.dp)
                ) { Text("CSV") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ValveCostEstimatorCard(
    company: CompanyInfo,
    items: List<ItemRecord>,
    boms: List<BomDefinitionRecord>,
    rmCostText: String,
    onRmCostChange: (String) -> Unit,
    rmSourceLabel: String,
    onClearRmSource: () -> Unit,
    bodyMaterial: String,
    onBodyMaterialChange: (String) -> Unit,
    onCreateSalesQuotation: (SalesDocRecord) -> Unit,
    onFeedback: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    var valveType by remember { mutableStateOf("Forged Gate Valve") }
    var valveSize by remember { mutableStateOf("2\"") }
    var pressureClass by remember { mutableStateOf("800#") }
    var batchQtyText by remember { mutableStateOf("25") }
    var machiningCostText by remember { mutableStateOf("620") }
    var trimTestingCostText by remember { mutableStateOf("380") }
    var overheadPctText by remember { mutableStateOf("12") }
    var pricingPctText by remember { mutableStateOf("18") }
    var pricingMode by remember { mutableStateOf(PricingMode.MARGIN) }
    var gstPctText by remember { mutableStateOf("18") }
    var taxSplit by remember { mutableStateOf(TaxSplitMode.LOCAL) }
    var showPicker by remember { mutableStateOf(false) }

    val res = remember(rmCostText, machiningCostText, trimTestingCostText, overheadPctText, pricingPctText, pricingMode, batchQtyText, gstPctText, taxSplit) {
        ValveEngineeringEngine.calculateValveCosting(
            CostingInput(
                rmCostPerUnit = rmCostText.toDoubleOrNull() ?: Double.NaN,
                machiningCostPerUnit = machiningCostText.toDoubleOrNull() ?: Double.NaN,
                trimTestingCostPerUnit = trimTestingCostText.toDoubleOrNull() ?: Double.NaN,
                overheadPct = overheadPctText.toDoubleOrNull() ?: Double.NaN,
                pricingPct = pricingPctText.toDoubleOrNull() ?: Double.NaN,
                pricingMode = pricingMode,
                qty = batchQtyText.toDoubleOrNull() ?: Double.NaN,
                gstPct = gstPctText.toDoubleOrNull() ?: Double.NaN,
                taxSplitMode = taxSplit
            )
        )
    }

    if (showPicker) {
        ErpRateAndBomPickerDialog(
            title = "Pull Cost from Item Master / Valve BOM",
            items = items,
            boms = boms,
            includeBoms = true,
            onPickItem = { it ->
                if (it.price > 0.0) onRmCostChange(ValveEngineeringEngine.fmt2(it.price))
                valveType = it.itemName
                if (it.materialGrade.isNotBlank()) onBodyMaterialChange(it.materialGrade)
                gstPctText = ValveEngineeringEngine.fmt1(it.gstPercent)
                showPicker = false
                onFeedback("Loaded ${it.itemName} from Item Master.")
            },
            onPickBom = { bom, rollup ->
                onRmCostChange(ValveEngineeringEngine.fmt2(rollup.totalRmCost))
                valveType = bom.parentItemName.ifBlank { bom.parentItemCode }
                val nonRm = (rollup.totalCost - rollup.totalRmCost).coerceAtLeast(0.0)
                if (nonRm > 0.0) trimTestingCostText = ValveEngineeringEngine.fmt2(nonRm)
                showPicker = false
                onFeedback("Loaded BOM rollup (${rollup.componentCount} parts) for ${bom.parentItemName}.")
            },
            onDismiss = { showPicker = false }
        )
    }

    GvplCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Valve Costing & Quote", style = MaterialTheme.typography.titleMedium, color = t.textPrimary, modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = { showPicker = true },
                modifier = Modifier.heightIn(min = 48.dp).testTag("eng_cost_pick_erp_btn"),
                shape = RoundedCornerShape(6.dp)
            ) { Text("Pull ERP / BOM") }
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (rmSourceLabel.isNotBlank()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(rmSourceLabel, BadgeTone.SUCCESS)
                    OutlinedButton(onClick = onClearRmSource, modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear") }
                }
            }
            ErpTextField(value = valveType, onValueChange = { valveType = it }, label = "Valve Description", modifier = Modifier.testTag("eng_cost_valve_desc"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Size",
                    selectedValue = valveSize,
                    options = ValveEngineeringEngine.VALVE_NPS_SPECS.map { it.nps },
                    onSelect = { valveSize = it },
                    modifier = Modifier.weight(0.75f)
                )
                ErpDropdownField(
                    label = "Class / PN",
                    selectedValue = pressureClass,
                    options = ValveEngineeringEngine.PRESSURE_CLASSES,
                    onSelect = { pressureClass = it },
                    modifier = Modifier.weight(0.85f)
                )
                ErpTextField(
                    value = bodyMaterial,
                    onValueChange = onBodyMaterialChange,
                    label = "Material",
                    modifier = Modifier.weight(1.2f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = rmCostText, onValueChange = { onRmCostChange(it); onClearRmSource() }, label = "RM / Forging Cost", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f).testTag("eng_cost_rm"))
                ErpTextField(value = machiningCostText, onValueChange = { machiningCostText = it }, label = "CNC / VMC Cost", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = trimTestingCostText, onValueChange = { trimTestingCostText = it }, label = "Trim + Hydro + Pack", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(value = batchQtyText, onValueChange = { batchQtyText = it }, label = "Qty (Nos)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.8f).testTag("eng_cost_qty"))
            }
            FilterChipStrip(
                options = PricingMode.entries.map { it.key to it.label },
                selectedKey = pricingMode.key,
                onSelect = { pricingMode = PricingMode.fromKey(it) },
                testTagPrefix = "eng_cost_pricing_mode"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = overheadPctText, onValueChange = { overheadPctText = it }, label = "Overhead %", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(value = pricingPctText, onValueChange = { pricingPctText = it }, label = pricingMode.label, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f).testTag("eng_cost_margin"))
                ErpTextField(value = gstPctText, onValueChange = { gstPctText = it }, label = "GST %", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.8f))
            }
            FilterChipStrip(
                options = TaxSplitMode.entries.map { it.key to it.label },
                selectedKey = taxSplit.key,
                onSelect = { taxSplit = TaxSplitMode.fromKey(it) },
                testTagPrefix = "eng_cost_tax_split"
            )

            EngineeringValidationBanner(res.errors, res.warnings)

            if (res.valid) {
                val qty = batchQtyText.toDoubleOrNull() ?: 1.0
                val gstPct = gstPctText.toDoubleOrNull() ?: 18.0
                HorizontalDivider(color = t.border)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricPill("Unit Mfg Cost", ErpFormatters.inr(res.mfgUnitCost), modifier = Modifier.weight(1f))
                    MetricPill("Quoted Unit Price", ErpFormatters.inr(res.sellUnitPrice), valueColor = t.accentPrimary, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricPill("Unit Profit", ErpFormatters.inr(res.unitProfit), valueColor = t.successInk, modifier = Modifier.weight(1f))
                    MetricPill("Batch Total (+GST)", ErpFormatters.inrCompact(res.batchGrandTotal), valueColor = t.textPrimary, modifier = Modifier.weight(1f))
                }
                KeyValueLine("Effective Margin / Markup", "${ValveEngineeringEngine.fmt1(res.effectiveMarginPct)}% margin  |  ${ValveEngineeringEngine.fmt1(res.effectiveMarkupPct)}% markup", isMono = true)
                KeyValueLine("Taxable Value (${ValveEngineeringEngine.fmtQty(qty)} Nos)", ErpFormatters.inr(res.batchSubTotal), isMono = true)
                when (taxSplit) {
                    TaxSplitMode.LOCAL -> KeyValueLine("CGST + SGST", "${ErpFormatters.inr(res.cgstAmount)} + ${ErpFormatters.inr(res.sgstAmount)}", isMono = true)
                    TaxSplitMode.INTERSTATE -> KeyValueLine("IGST (${ValveEngineeringEngine.fmt1(gstPct)}%)", ErpFormatters.inr(res.igstAmount), isMono = true)
                    TaxSplitMode.WITHOUT_GST -> KeyValueLine("GST", "INR 0.00 (Without GST / Export)", isMono = true)
                }
                KeyValueLine("Net Quote Value", ErpFormatters.inr(res.batchGrandTotal), isMono = true)

                Button(
                    onClick = {
                        val line = SalesLineItem(
                            itemName = "$valveType $valveSize $pressureClass ($bodyMaterial)",
                            materialGrade = bodyMaterial,
                            qty = qty,
                            price = res.sellUnitPrice,
                            gstPercent = if (taxSplit == TaxSplitMode.WITHOUT_GST) 0.0 else gstPct,
                            remark = "Est. from Valve Engineering Tools | ${pricingMode.label} $pricingPctText%"
                        )
                        val draft = SalesDocRecord(
                            docType = "QUOTATION",
                            docDate = GvplSalesCatalog.todayIso(),
                            gstType = taxSplit.key,
                            itemsJson = GvplSalesCatalog.serializeSalesLines(listOf(line)),
                            subTotal = res.batchSubTotal,
                            cgstAmount = res.cgstAmount,
                            sgstAmount = res.sgstAmount,
                            igstAmount = res.igstAmount,
                            netAmount = res.batchGrandTotal,
                            remark = "Engineered Quote: $valveType | Size $valveSize | Class $pressureClass | $bodyMaterial | ${pricingMode.label} $pricingPctText% (Eff. Margin ${ValveEngineeringEngine.fmt1(res.effectiveMarginPct)}%)"
                        )
                        onCreateSalesQuotation(draft)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("eng_create_sales_quote_btn"),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
                ) {
                    Icon(GvplIcons.SalesOrder, contentDescription = "Create Sales Quotation", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Create Sales Quotation Draft")
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val txt = ValveEngineeringEngine.buildQuoteShareText(company, valveType, valveSize, pressureClass, bodyMaterial, qty, gstPct, pricingMode, taxSplit, res)
                            copyTextToClipboard(context, "Valve Quote", txt) { onFeedback("Quote summary copied.") }
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("eng_cost_copy_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) { Text("Copy") }
                    OutlinedButton(
                        onClick = {
                            val txt = ValveEngineeringEngine.buildQuoteShareText(company, valveType, valveSize, pressureClass, bodyMaterial, qty, gstPct, pricingMode, taxSplit, res)
                            sharePlainText(context, "GVPL Valve Quote — $valveType $valveSize", txt)
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("eng_share_valve_quote_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) { Text("Share") }
                    OutlinedButton(
                        onClick = {
                            val html = ValveEngineeringEngine.buildBrandedReportHtml(
                                company = company,
                                title = "Valve Cost & Quotation Estimate",
                                subtitle = "$valveType | Size $valveSize | Class $pressureClass | $bodyMaterial",
                                rows = listOf(
                                    "Direct Unit Cost (RM + Mach + Trim)" to ErpFormatters.inr(res.directUnitCost),
                                    "Overhead (${overheadPctText}%)" to ErpFormatters.inr(res.overheadUnitAmount),
                                    "Total Mfg Cost / Unit" to ErpFormatters.inr(res.mfgUnitCost),
                                    "Pricing Basis" to "${pricingMode.label}: $pricingPctText% (Eff. Margin ${ValveEngineeringEngine.fmt1(res.effectiveMarginPct)}% / Markup ${ValveEngineeringEngine.fmt1(res.effectiveMarkupPct)}%)",
                                    "Quoted Unit Price" to ErpFormatters.inr(res.sellUnitPrice),
                                    "Unit Profit" to ErpFormatters.inr(res.unitProfit),
                                    "Order Quantity" to "${ValveEngineeringEngine.fmtQty(qty)} Nos",
                                    "Taxable Subtotal" to ErpFormatters.inr(res.batchSubTotal),
                                    "Tax Split (${taxSplit.label})" to ErpFormatters.inr(res.totalGstAmount),
                                    "Grand Total" to ErpFormatters.inr(res.batchGrandTotal)
                                )
                            )
                            PrintAndExportService.printHtmlDocument(context, "GVPL_Valve_Cost_${valveSize}", html)
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("eng_cost_pdf_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) { Text("PDF Sheet") }
                    OutlinedButton(
                        onClick = {
                            val csvRes = PrintAndExportService.exportCsvAndShare(
                                context,
                                "GVPL_Valve_Cost_Estimate",
                                listOf("Item", "Size", "Class", "Material", "Qty", "Mfg Unit Cost", "Pricing Mode", "Margin %", "Markup %", "Unit Sell Price", "Taxable Total", "GST", "Grand Total"),
                                listOf(listOf(valveType, valveSize, pressureClass, bodyMaterial, ValveEngineeringEngine.fmtQty(qty), ValveEngineeringEngine.fmt2(res.mfgUnitCost), pricingMode.label, ValveEngineeringEngine.fmt1(res.effectiveMarginPct), ValveEngineeringEngine.fmt1(res.effectiveMarkupPct), ValveEngineeringEngine.fmt2(res.sellUnitPrice), ValveEngineeringEngine.fmt2(res.batchSubTotal), ValveEngineeringEngine.fmt2(res.totalGstAmount), ValveEngineeringEngine.fmt2(res.batchGrandTotal)))
                            )
                            onFeedback(csvRes.getOrElse { it.message ?: "CSV export failed." })
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("eng_cost_csv_btn"),
                        shape = RoundedCornerShape(6.dp)
                    ) { Text("CSV") }
                }
            }
        }
    }
}
