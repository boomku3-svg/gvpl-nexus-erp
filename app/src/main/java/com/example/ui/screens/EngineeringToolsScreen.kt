package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.example.ui.icons.GvplIcons
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpTextField
import com.example.ui.components.FilterChipStrip
import com.example.ui.components.GvplCard
import com.example.ui.components.KeyValueLine
import com.example.ui.components.MetricPill
import com.example.ui.components.StatusBadge
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import java.text.DecimalFormat
import kotlin.math.PI

private data class AlloySpec(val label: String, val densityGcm3: Double, val specNote: String)

private val VALVE_ALLOYS = listOf(
    AlloySpec("ASTM A105 / WCB (Carbon Steel)", 7.85, "Forged / Cast Carbon Steel"),
    AlloySpec("ASTM A182 F304 / CF8 (SS304)", 7.93, "Austenitic Stainless 304"),
    AlloySpec("ASTM A182 F316 / CF8M (SS316)", 8.00, "Corrosion-Resistant SS316"),
    AlloySpec("ASTM A182 F11 / F22 (Alloy Steel)", 7.86, "High-Temp Cr-Mo Alloy"),
    AlloySpec("ASTM A182 F51 (Duplex 2205)", 7.80, "Duplex Stainless Steel"),
    AlloySpec("ASTM B148 / Bronze (Gunmetal)", 8.80, "Marine / Non-Ferrous Trim")
)

private val PRESSURE_CLASSES = listOf("150#", "300#", "600#", "800#", "1500#", "2500#")
private val MATERIAL_GROUPS = listOf("A105 / WCB (Grp 1.1)", "SS316 / CF8M (Grp 2.2)", "F11 / WC6 (Grp 1.9)")
private val VALVE_NPS_SIZES = listOf("1/2\"", "3/4\"", "1\"", "1-1/2\"", "2\"", "3\"", "4\"", "6\"", "8\"", "10\"", "12\"", "16\"", "20\"", "24\"")

@Composable
fun EngineeringToolsScreen() {
    val t = LocalGvplTheme.current
    var activeTab by remember { mutableStateOf("WEIGHT") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBackground),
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
                            text = "Alloy raw-material weight & cost, API 598 / ASME B16.34 test pressures, and unit/GST converters",
                            style = MaterialTheme.typography.bodySmall,
                            color = t.textSecondary
                        )
                    }
                    StatusBadge(label = "API 598", tone = BadgeTone.INFO)
                }
            }
        }

        item {
            FilterChipStrip(
                options = listOf(
                    "WEIGHT" to "Alloy Weight & Cost",
                    "PRESSURE" to "API 598 Test Pressure",
                    "COSTING" to "Valve Costing & Quote",
                    "CONVERTER" to "Unit & GST Converter"
                ),
                selectedKey = activeTab,
                onSelect = { activeTab = it },
                testTagPrefix = "eng_tab"
            )
        }

        when (activeTab) {
            "WEIGHT" -> item { AlloyWeightCalculatorCard() }
            "PRESSURE" -> item { Api598PressureLookupCard() }
            "COSTING" -> item { ValveCostEstimatorCard() }
            "CONVERTER" -> {
                item { IndustrialUnitConverterCard() }
                item { GstCalculatorCard() }
            }
        }
    }
}

@Composable
private fun AlloyWeightCalculatorCard() {
    val t = LocalGvplTheme.current
    val dec3 = remember { DecimalFormat("#,##0.000") }
    var shape by remember { mutableStateOf("Round Bar") }
    var alloyName by remember { mutableStateOf(VALVE_ALLOYS.first().label) }
    var dimA by remember { mutableStateOf("75") } // OD / Width / AF mm
    var dimB by remember { mutableStateOf("35") } // ID / Thickness mm
    var lengthMm by remember { mutableStateOf("1000") }
    var qtyText by remember { mutableStateOf("10") }
    var ratePerKgText by remember { mutableStateOf("135") }

    val alloy = VALVE_ALLOYS.firstOrNull { it.label == alloyName } ?: VALVE_ALLOYS.first()
    val a = dimA.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val b = dimB.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val len = lengthMm.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val qty = qtyText.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val rate = ratePerKgText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

    // Volume in mm^3 -> cm^3 (/1000) * density (g/cm^3) / 1000 = kg
    val volumeMm3 = when (shape) {
        "Round Bar" -> (PI / 4.0) * a * a * len
        "Hollow Pipe / Billet" -> {
            val id = b.coerceAtMost(a)
            (PI / 4.0) * (a * a - id * id) * len
        }
        "Hex Bar" -> 0.8660254 * a * a * len
        "Plate / Flat" -> a * b * len
        "Flange Ring" -> {
            val id = b.coerceAtMost(a)
            (PI / 4.0) * (a * a - id * id) * len
        }
        else -> 0.0
    }
    val unitWeightKg = (volumeMm3 / 1_000_000.0) * alloy.densityGcm3
    val totalWeightKg = unitWeightKg * qty
    val totalMetricTons = totalWeightKg / 1000.0
    val totalCost = totalWeightKg * rate

    GvplCard {
        Text("Raw Material Weight & Cost Estimator", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ErpDropdownField(
                label = "Section / Forging Shape",
                selectedValue = shape,
                options = listOf("Round Bar", "Hollow Pipe / Billet", "Hex Bar", "Plate / Flat", "Flange Ring"),
                onSelect = { shape = it }
            )
            ErpDropdownField(
                label = "Valve Material Grade",
                selectedValue = alloyName,
                options = VALVE_ALLOYS.map { it.label },
                onSelect = { alloyName = it }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val labelA = when (shape) {
                    "Round Bar" -> "Diameter OD (mm)"
                    "Hollow Pipe / Billet", "Flange Ring" -> "Outer Dia OD (mm)"
                    "Hex Bar" -> "Across Flats AF (mm)"
                    else -> "Width (mm)"
                }
                ErpTextField(
                    value = dimA,
                    onValueChange = { dimA = it },
                    label = labelA,
                    modifier = Modifier.weight(1f)
                )
                if (shape != "Round Bar" && shape != "Hex Bar") {
                    val labelB = if (shape == "Plate / Flat") "Thickness (mm)" else "Inner Bore ID (mm)"
                    ErpTextField(
                        value = dimB,
                        onValueChange = { dimB = it },
                        label = labelB,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = lengthMm,
                    onValueChange = { lengthMm = it },
                    label = if (shape == "Flange Ring") "Thickness (mm)" else "Length (mm)",
                    modifier = Modifier.weight(1f)
                )
                ErpTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = "Quantity (Nos)",
                    modifier = Modifier.weight(1f)
                )
            }
            ErpTextField(
                value = ratePerKgText,
                onValueChange = { ratePerKgText = it },
                label = "Material Rate per Kg"
            )

            HorizontalDivider(color = t.border)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = "Unit Weight",
                    value = "${dec3.format(unitWeightKg)} kg",
                    valueColor = t.accentPrimary,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Total Weight",
                    value = "${dec3.format(totalWeightKg)} kg",
                    valueColor = t.textPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = "Metric Tons",
                    value = "${dec3.format(totalMetricTons)} MT",
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Estimated RM Cost",
                    value = ErpFormatters.inr(totalCost),
                    valueColor = t.successInk,
                    modifier = Modifier.weight(1f)
                )
            }
            KeyValueLine("Alloy Density", "${alloy.densityGcm3} g/cm3 (${alloy.specNote})", isMono = true)
        }
    }
}

@Composable
private fun Api598PressureLookupCard() {
    val t = LocalGvplTheme.current
    val dec1 = remember { DecimalFormat("#,##0.0") }

    var pressureClass by remember { mutableStateOf("800#") }
    var matGroup by remember { mutableStateOf(MATERIAL_GROUPS.first()) }
    var npsSize by remember { mutableStateOf("2\"") }

    // Standard ASME B16.34 CWP (bar at 38 deg C) by Class & Material Group
    val cwpBar = when (matGroup) {
        MATERIAL_GROUPS[0] -> when (pressureClass) {
            "150#" -> 19.6
            "300#" -> 51.1
            "600#" -> 102.1
            "800#" -> 136.2
            "1500#" -> 255.3
            "2500#" -> 425.5
            else -> 136.2
        }
        MATERIAL_GROUPS[1] -> when (pressureClass) {
            "150#" -> 19.0
            "300#" -> 49.6
            "600#" -> 99.3
            "800#" -> 132.4
            "1500#" -> 248.2
            "2500#" -> 413.7
            else -> 132.4
        }
        else -> when (pressureClass) {
            "150#" -> 19.8
            "300#" -> 51.7
            "600#" -> 103.4
            "800#" -> 137.9
            "1500#" -> 258.6
            "2500#" -> 430.9
            else -> 137.9
        }
    }

    val shellBar = cwpBar * 1.5
    val seatBar = cwpBar * 1.1
    val pneumaticBar = 6.0
    val barToPsi = 14.5038

    val sizeIndex = VALVE_NPS_SIZES.indexOf(npsSize).coerceAtLeast(0)
    val shellHoldSec = when {
        sizeIndex <= 4 -> 15 // <= 2"
        sizeIndex <= 8 -> 60 // 2.5" to 8"
        else -> 120 // >= 10"
    }
    val seatHoldSec = when {
        sizeIndex <= 4 -> 15
        sizeIndex <= 8 -> 60
        else -> 120
    }

    GvplCard {
        Text("API 598 / ASME B16.34 Pressure Test Calculator", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "ASME Class",
                    selectedValue = pressureClass,
                    options = PRESSURE_CLASSES,
                    onSelect = { pressureClass = it },
                    modifier = Modifier.weight(1f)
                )
                ErpDropdownField(
                    label = "Nominal Size (NPS)",
                    selectedValue = npsSize,
                    options = VALVE_NPS_SIZES,
                    onSelect = { npsSize = it },
                    modifier = Modifier.weight(1f)
                )
            }
            ErpDropdownField(
                label = "Body Material Group",
                selectedValue = matGroup,
                options = MATERIAL_GROUPS,
                onSelect = { matGroup = it }
            )

            HorizontalDivider(color = t.border)

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Hydrostatic Shell Test (1.5x CWP)",
                        style = MaterialTheme.typography.labelMedium,
                        color = t.textSecondary
                    )
                    Text(
                        text = "${dec1.format(shellBar)} bar  |  ${dec1.format(shellBar * barToPsi)} psi",
                        style = MaterialTheme.typography.titleLarge.merge(MonoCodeStyle).copy(fontWeight = FontWeight.Bold),
                        color = t.accentPrimary
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = "Hydro Seat (1.1x)",
                    value = "${dec1.format(seatBar)} bar",
                    valueColor = t.successInk,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Pneumatic Air Seat",
                    value = "${dec1.format(pneumaticBar)} bar (87 psi)",
                    valueColor = t.warningInk,
                    modifier = Modifier.weight(1f)
                )
            }

            KeyValueLine("Cold Working Pressure (CWP)", "${dec1.format(cwpBar)} bar (${dec1.format(cwpBar * barToPsi)} psi)", isMono = true)
            KeyValueLine("High-Pressure Seat (PSI)", "${dec1.format(seatBar * barToPsi)} psi", isMono = true)
            KeyValueLine("API 598 Shell Hold Time", "$shellHoldSec sec minimum", isMono = true)
            KeyValueLine("API 598 Closure Hold Time", "$seatHoldSec sec minimum", isMono = true)
            KeyValueLine("Zero-Leakage Shell Requirement", "No visible weeping or pressure drop", isMono = false)
        }
    }
}

@Composable
private fun IndustrialUnitConverterCard() {
    val t = LocalGvplTheme.current
    val dec3 = remember { DecimalFormat("#,##0.###") }
    var category by remember { mutableStateOf("Pressure") }
    var inputVal by remember { mutableStateOf("100") }

    val v = inputVal.toDoubleOrNull() ?: 0.0

    GvplCard {
        Text("Industrial Unit Converter", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Quantity",
                    selectedValue = category,
                    options = listOf("Pressure", "Length", "Weight", "Temperature", "Torque"),
                    onSelect = { category = it },
                    modifier = Modifier.weight(1f)
                )
                ErpTextField(
                    value = inputVal,
                    onValueChange = { inputVal = it },
                    label = "Input Value",
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = t.border)
            when (category) {
                "Pressure" -> {
                    KeyValueLine("$v bar -> PSI", "${dec3.format(v * 14.5038)} psi", isMono = true)
                    KeyValueLine("$v bar -> MPa", "${dec3.format(v * 0.1)} MPa", isMono = true)
                    KeyValueLine("$v bar -> kg/cm2", "${dec3.format(v * 1.01972)} kg/cm2", isMono = true)
                    KeyValueLine("$v psi -> bar", "${dec3.format(v / 14.5038)} bar", isMono = true)
                }
                "Length" -> {
                    KeyValueLine("$v mm -> Inches", "${dec3.format(v / 25.4)} in", isMono = true)
                    KeyValueLine("$v inches -> mm", "${dec3.format(v * 25.4)} mm", isMono = true)
                    KeyValueLine("$v mm -> Feet", "${dec3.format(v / 304.8)} ft", isMono = true)
                }
                "Weight" -> {
                    KeyValueLine("$v kg -> Pounds (lb)", "${dec3.format(v * 2.20462)} lb", isMono = true)
                    KeyValueLine("$v lb -> Kilograms", "${dec3.format(v / 2.20462)} kg", isMono = true)
                    KeyValueLine("$v kg -> Metric Ton", "${dec3.format(v / 1000.0)} MT", isMono = true)
                }
                "Temperature" -> {
                    KeyValueLine("$v deg C -> Fahrenheit", "${dec3.format((v * 9.0 / 5.0) + 32.0)} deg F", isMono = true)
                    KeyValueLine("$v deg F -> Celsius", "${dec3.format((v - 32.0) * 5.0 / 9.0)} deg C", isMono = true)
                }
                "Torque" -> {
                    KeyValueLine("$v N-m -> ft-lb", "${dec3.format(v * 0.737562)} ft-lb", isMono = true)
                    KeyValueLine("$v ft-lb -> N-m", "${dec3.format(v * 1.35582)} N-m", isMono = true)
                }
            }
        }
    }
}

@Composable
private fun GstCalculatorCard() {
    val t = LocalGvplTheme.current
    var amountText by remember { mutableStateOf("100000") }
    var gstPct by remember { mutableStateOf("18") }
    var mode by remember { mutableStateOf("Exclusive (Add GST)") }

    val amount = amountText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val rate = gstPct.toDoubleOrNull() ?: 18.0

    val baseAmt = if (mode.startsWith("Exclusive")) amount else amount / (1.0 + rate / 100.0)
    val gstAmt = if (mode.startsWith("Exclusive")) baseAmt * (rate / 100.0) else amount - baseAmt
    val grandTotal = baseAmt + gstAmt
    val halfGst = gstAmt / 2.0

    GvplCard {
        Text("GST Commercial Invoice Calculator", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = "Amount",
                    modifier = Modifier.weight(1f)
                )
                ErpDropdownField(
                    label = "GST Slab",
                    selectedValue = "$gstPct%",
                    options = listOf("5%", "12%", "18%", "28%"),
                    onSelect = { gstPct = it.removeSuffix("%") },
                    modifier = Modifier.weight(0.7f)
                )
            }
            ErpDropdownField(
                label = "Calculation Mode",
                selectedValue = mode,
                options = listOf("Exclusive (Add GST)", "Inclusive (Extract GST)"),
                onSelect = { mode = it }
            )
            HorizontalDivider(color = t.border)
            KeyValueLine("Taxable Value", ErpFormatters.inr(baseAmt), isMono = true)
            KeyValueLine("CGST (${rate / 2}%) + SGST (${rate / 2}%)", "${ErpFormatters.inr(halfGst)} + ${ErpFormatters.inr(halfGst)}", isMono = true)
            KeyValueLine("IGST ($rate%)", ErpFormatters.inr(gstAmt), isMono = true)
            KeyValueLine("Invoice Grand Total", ErpFormatters.inr(grandTotal), isMono = true)
        }
    }
}

@Composable
private fun ValveCostEstimatorCard() {
    val t = LocalGvplTheme.current
    val context = LocalContext.current

    var valveType by remember { mutableStateOf("Forged Gate Valve") }
    var valveSize by remember { mutableStateOf("2\"") }
    var pressureClass by remember { mutableStateOf("800#") }
    var bodyMaterial by remember { mutableStateOf("ASTM A105") }
    var batchQtyText by remember { mutableStateOf("25") }
    var rmCostText by remember { mutableStateOf("1450") }
    var machiningCostText by remember { mutableStateOf("620") }
    var trimTestingCostText by remember { mutableStateOf("380") }
    var overheadPctText by remember { mutableStateOf("12") }
    var marginPctText by remember { mutableStateOf("18") }
    var gstPctText by remember { mutableStateOf("18") }

    val qty = batchQtyText.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val rm = rmCostText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val mach = machiningCostText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val trimTest = trimTestingCostText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val overheadPct = overheadPctText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val marginPct = marginPctText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val gstPct = gstPctText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 18.0

    val directCost = rm + mach + trimTest
    val mfgUnitCost = directCost * (1.0 + overheadPct / 100.0)
    val sellUnitPrice = mfgUnitCost * (1.0 + marginPct / 100.0)
    val unitProfit = sellUnitPrice - mfgUnitCost
    val batchSubTotal = sellUnitPrice * qty
    val batchGst = batchSubTotal * (gstPct / 100.0)
    val batchGrandTotal = batchSubTotal + batchGst

    GvplCard {
        Text("Valve Manufacturing Cost & Quote Estimator", style = MaterialTheme.typography.titleMedium, color = t.textPrimary)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Valve Type",
                    selectedValue = valveType,
                    options = listOf("Forged Gate Valve", "Forged Globe Valve", "Forged Check Valve", "Cast Steel Gate", "Cast Steel Ball", "Cast Steel Globe"),
                    onSelect = { valveType = it },
                    modifier = Modifier.weight(1.3f)
                )
                ErpDropdownField(
                    label = "Size",
                    selectedValue = valveSize,
                    options = VALVE_NPS_SIZES,
                    onSelect = { valveSize = it },
                    modifier = Modifier.weight(0.7f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Class",
                    selectedValue = pressureClass,
                    options = PRESSURE_CLASSES,
                    onSelect = { pressureClass = it },
                    modifier = Modifier.weight(0.8f)
                )
                ErpDropdownField(
                    label = "Body Material",
                    selectedValue = bodyMaterial,
                    options = listOf("ASTM A105", "ASTM A182 F316", "ASTM A182 F304", "ASTM A182 F11", "ASTM A216 WCB", "ASTM A351 CF8M"),
                    onSelect = { bodyMaterial = it },
                    modifier = Modifier.weight(1.2f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = rmCostText, onValueChange = { rmCostText = it }, label = "RM / Forging Cost", modifier = Modifier.weight(1f))
                ErpTextField(value = machiningCostText, onValueChange = { machiningCostText = it }, label = "CNC / VMC Cost", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = trimTestingCostText, onValueChange = { trimTestingCostText = it }, label = "Trim + Hydro + Pack", modifier = Modifier.weight(1f))
                ErpTextField(value = batchQtyText, onValueChange = { batchQtyText = it }, label = "Order Qty (Nos)", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(value = overheadPctText, onValueChange = { overheadPctText = it }, label = "Overhead %", modifier = Modifier.weight(1f))
                ErpTextField(value = marginPctText, onValueChange = { marginPctText = it }, label = "Margin %", modifier = Modifier.weight(1f))
                ErpTextField(value = gstPctText, onValueChange = { gstPctText = it }, label = "GST %", modifier = Modifier.weight(0.8f))
            }

            HorizontalDivider(color = t.border)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = "Unit Mfg Cost",
                    value = ErpFormatters.inr(mfgUnitCost),
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Quoted Unit Price",
                    value = ErpFormatters.inr(sellUnitPrice),
                    valueColor = t.accentPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricPill(
                    label = "Unit Profit",
                    value = ErpFormatters.inr(unitProfit),
                    valueColor = t.successInk,
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    label = "Batch Total (+GST)",
                    value = ErpFormatters.inrCompact(batchGrandTotal),
                    valueColor = t.textPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            KeyValueLine("Batch Taxable Value (${qty.toInt()} Nos)", ErpFormatters.inr(batchSubTotal), isMono = true)
            KeyValueLine("GST ($gstPct%)", ErpFormatters.inr(batchGst), isMono = true)
            KeyValueLine("Net Quote Value", ErpFormatters.inr(batchGrandTotal), isMono = true)

            Button(
                onClick = {
                    val quoteText = buildString {
                        appendLine("*Ghanshyam Valves Pvt Ltd — Quick Valve Quotation*")
                        appendLine("Item: $valveType | Size: $valveSize | Class: $pressureClass | Material: $bodyMaterial")
                        appendLine("Quantity: ${qty.toInt()} Nos")
                        appendLine("Unit Rate: ${ErpFormatters.inr(sellUnitPrice)} (Ex-Works Rajkot)")
                        appendLine("Taxable Value: ${ErpFormatters.inr(batchSubTotal)}")
                        appendLine("GST ($gstPct%): ${ErpFormatters.inr(batchGst)}")
                        appendLine("Grand Total: ${ErpFormatters.inr(batchGrandTotal)}")
                    }
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "GVPL Valve Quote — $valveType $valveSize $pressureClass")
                        putExtra(Intent.EXTRA_TEXT, quoteText)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share Valve Quotation"))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("eng_share_valve_quote_btn"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
            ) {
                Icon(GvplIcons.ExportCsv, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share Valve Quotation")
            }
        }
    }
}

