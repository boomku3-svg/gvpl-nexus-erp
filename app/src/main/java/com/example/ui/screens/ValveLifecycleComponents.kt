package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.ComplianceGateResult
import com.example.data.ConfigMasterRecord
import com.example.data.QualityDetails
import com.example.data.SalesQapMeta
import com.example.data.SerialAssemblyMeta
import com.example.data.SpecialValveTestKey
import com.example.data.Stage8DispatchMeta
import com.example.data.TpiWitnessMeta
import com.example.data.ValveLifecycleEngine
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme

@Composable
private fun CollapsibleLifecycleSection(
    title: String,
    badge: String = "",
    testTag: String,
    defaultExpanded: Boolean = false,
    content: @Composable () -> Unit
) {
    val t = LocalGvplTheme.current
    var expanded by remember { mutableStateOf(defaultExpanded) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = t.pageBackground,
        border = BorderStroke(1.dp, t.border)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .testTag(testTag)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = GvplIcons.ChevronRight,
                        contentDescription = if (expanded) "Collapse section" else "Expand section",
                        tint = t.textSecondary,
                        modifier = Modifier.size(16.dp).let { m -> if (expanded) m.then(Modifier.graphicsLayer(rotationZ = 90f)) else m }
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = t.textPrimary
                    )
                }
                if (badge.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = t.accentContainer,
                        border = BorderStroke(1.dp, t.accentPrimary.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = badge,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = t.accentPrimary
                        )
                    }
                }
            }
            if (expanded) {
                HorizontalDivider(color = t.border)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun LabeledCheckboxRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val t = LocalGvplTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = t.textPrimary
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalesQapSectionPanel(
    meta: SalesQapMeta,
    onChange: (SalesQapMeta) -> Unit,
    configMasters: List<ConfigMasterRecord>,
    selectedValveName: String = ""
) {
    val t = LocalGvplTheme.current
    var previewValve by remember(selectedValveName) { mutableStateOf(selectedValveName) }
    val activeValve = previewValve.ifBlank { selectedValveName }
    val spec = remember(activeValve) { ValveLifecycleEngine.findSpec(activeValve) }
    val steps = remember(activeValve, configMasters) {
        if (activeValve.isBlank()) emptyList()
        else ValveLifecycleEngine.resolveDynamicProcessSteps(activeValve, configMasters)
    }
    val badge = if (meta.inspectionAgency != "In-House QC") "${meta.inspectionAgency} | ${meta.qapStatus}" else "QAP / Spec"

    CollapsibleLifecycleSection(
        title = "Stage 1: Valve Spec, Agency & QAP / GAD",
        badge = badge,
        testTag = "sales_qap_section_toggle"
    ) {
        ErpDropdownField("Design Standard", meta.designStandard, ValveLifecycleEngine.DESIGN_STANDARDS, { onChange(meta.copy(designStandard = it)) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Pressure Class", meta.pressureClass, ValveLifecycleEngine.PRESSURE_CLASSES_FULL, { onChange(meta.copy(pressureClass = it)) }, Modifier.weight(1f))
            ErpTextField(meta.sizeNbDn, { onChange(meta.copy(sizeNbDn = it)) }, "Size NB / DN", Modifier.weight(1f))
        }
        ErpDropdownField("End Connection", meta.endConnection, ValveLifecycleEngine.END_CONNECTIONS_FULL, { onChange(meta.copy(endConnection = it)) })
        ErpDropdownField("Inspection Agency", meta.inspectionAgency, ValveLifecycleEngine.INSPECTION_AGENCIES, { onChange(meta.copy(inspectionAgency = it)) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("QAP Status", meta.qapStatus, ValveLifecycleEngine.QAP_APPROVAL_STATUSES, { onChange(meta.copy(qapStatus = it)) }, Modifier.weight(1f))
            ErpTextField(meta.qapDocRef, { onChange(meta.copy(qapDocRef = it)) }, "QAP Ref No.", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("GAD Status", meta.gadStatus, ValveLifecycleEngine.QAP_APPROVAL_STATUSES, { onChange(meta.copy(gadStatus = it)) }, Modifier.weight(1f))
            ErpTextField(meta.gadDocRef, { onChange(meta.copy(gadDocRef = it)) }, "GAD Drawing Ref.", Modifier.weight(1f))
        }
        HorizontalDivider(color = t.border)
        ErpDropdownField(
            label = "Preview Routing (85+ Valve Types)",
            selectedValue = previewValve,
            options = listOf("") + ValveLifecycleEngine.CATALOG.map { it.name },
            onSelect = { previewValve = it }
        )
        if (steps.isNotEmpty()) {
            Text(
                text = "${spec?.family ?: "Valve"} (${spec?.code ?: "-"}) - ${steps.size} stages",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = t.textSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                steps.forEachIndexed { i, step ->
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = t.cardSurface,
                        border = BorderStroke(1.dp, t.border)
                    ) {
                        Text(
                            text = "${i + 1}. $step",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InwardMtcComplianceSection(
    details: QualityDetails,
    onChange: (QualityDetails) -> Unit
) {
    val isIbr = ValveLifecycleEngine.isIbrAgency(details.inspectionAgency)
    CollapsibleLifecycleSection(
        title = "Stage 2: Foundry, MTC, Chem/Mech & IBR",
        badge = if (details.mtcVerified) "MTC OK" else "Pending",
        testTag = "inward_mtc_section_toggle"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Component Role", details.componentRole, listOf("") + ValveLifecycleEngine.COMPONENT_ROLES, { onChange(details.copy(componentRole = it)) }, Modifier.weight(1f))
            ErpDropdownField("Material Grade", details.materialGrade, listOf("") + ValveLifecycleEngine.MATERIAL_GRADES_FULL, { onChange(details.copy(materialGrade = it)) }, Modifier.weight(1f))
        }
        ErpTextField(details.foundryName, { onChange(details.copy(foundryName = it)) }, "Foundry / Forging Mill Name")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("MTC Type", details.mtcType, listOf("") + ValveLifecycleEngine.MTC_TYPES, { onChange(details.copy(mtcType = it)) }, Modifier.weight(1f))
            ErpDropdownField("Inspection Agency", details.inspectionAgency.ifBlank { "In-House QC" }, ValveLifecycleEngine.INSPECTION_AGENCIES, { onChange(details.copy(inspectionAgency = it)) }, Modifier.weight(1f))
        }
        LabeledCheckboxRow("EN 10204 MTC Verified", details.mtcVerified, "inward_mtc_verified_checkbox") {
            onChange(details.copy(mtcVerified = it))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(details.tensileMpa, { onChange(details.copy(tensileMpa = it)) }, "Tensile MPa", Modifier.weight(1f))
            ErpTextField(details.yieldMpa, { onChange(details.copy(yieldMpa = it)) }, "Yield MPa", Modifier.weight(1f))
            ErpTextField(details.elongationPct, { onChange(details.copy(elongationPct = it)) }, "Elong. %", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(details.hardnessBhn, { onChange(details.copy(hardnessBhn = it)) }, "Hardness BHN", Modifier.weight(1f))
            ErpTextField(details.charpyJoules, { onChange(details.copy(charpyJoules = it)) }, "Charpy (J)", Modifier.weight(1f))
        }
        ErpTextField(details.chemSpec, { onChange(details.copy(chemSpec = it)) }, "Chemical Summary (C, Si, Mn, Cr, Ni, Mo)")
        ErpTextField(
            details.ibrFormRef,
            { onChange(details.copy(ibrFormRef = it)) },
            if (isIbr) "IBR Form III-C / III-G Ref *" else "IBR Form III-C / III-G Ref (Optional)"
        )
        LabeledCheckboxRow("IBR Inspector Stamp Verified", details.ibrStampVerified, "inward_ibr_stamp_checkbox") {
            onChange(details.copy(ibrStampVerified = it))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HydroNdtLifecycleSection(
    details: QualityDetails,
    itemName: String,
    onChange: (QualityDetails) -> Unit,
    onApplyPressures: (shellBar: Double, seatBar: Double, airBar: Double, holdSec: Int) -> Unit
) {
    val t = LocalGvplTheme.current
    var calcClass by remember { mutableStateOf("150#") }
    var calcGrade by remember(details.materialGrade) { mutableStateOf(details.materialGrade.ifBlank { "WCB" }) }
    var calcSize by remember { mutableStateOf("50") }
    var calcValve by remember(itemName) { mutableStateOf(itemName) }
    val spec = remember(calcValve) { ValveLifecycleEngine.findSpec(calcValve) }
    val specialTests = spec?.specialTests ?: emptyList()
    val isSs = ValveLifecycleEngine.isStainlessOrAlloy(calcGrade)
    val chlorideHigh = isSs && details.waterChloridePpm >= 30.0
    val selectedProcs = remember(details.specialProcesses) {
        details.specialProcesses.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    CollapsibleLifecycleSection(
        title = "Stage 6: API 598 Pressure Calc & Special Tests",
        badge = "API 598",
        testTag = "hydro_api598_section_toggle",
        defaultExpanded = true
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Class", calcClass, ValveLifecycleEngine.PRESSURE_CLASSES_FULL, { calcClass = it }, Modifier.weight(1f))
            ErpDropdownField("Grade", calcGrade, ValveLifecycleEngine.MATERIAL_GRADES_FULL, { calcGrade = it }, Modifier.weight(1f))
            ErpTextField(calcSize, { calcSize = it.filter { c -> c.isDigit() } }, "Size mm", Modifier.weight(0.8f), keyboardType = KeyboardType.Number)
        }
        ErpDropdownField("Valve Type Profile", calcValve, listOf("") + ValveLifecycleEngine.CATALOG.map { it.name }, { calcValve = it })
        Button(
            onClick = {
                val res = ValveLifecycleEngine.calculateTestPressures(
                    pressureClass = calcClass,
                    materialGrade = calcGrade,
                    valveTypeName = calcValve.ifBlank { itemName },
                    sizeMm = calcSize.toDoubleOrNull() ?: 50.0
                )
                onApplyPressures(res.shellHydroBar, res.seatHydroBar, res.airSeatBar, res.minHoldTimeSec)
                onChange(
                    details.copy(
                        materialGrade = calcGrade,
                        backseatBar = res.backseatHydroBar,
                        closureDirection = res.closureDirection.name,
                        testMedium = res.testMedium,
                        leakageRate = res.defaultLeakageRate
                    )
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("auto_calc_api598_button"),
            colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
        ) {
            Text("Auto-Calc API 598 Pressures")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(if (details.backseatBar > 0) details.backseatBar.toString() else "", { onChange(details.copy(backseatBar = it.toDoubleOrNull() ?: 0.0)) }, "Backseat (bar)", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
            ErpDropdownField("Direction", details.closureDirection.ifBlank { "BI_DIRECTIONAL" }, listOf("BI_DIRECTIONAL", "UNI_DIRECTIONAL", "N/A"), { onChange(details.copy(closureDirection = it)) }, Modifier.weight(1f))
        }
        ErpDropdownField("Leakage Rate", details.leakageRate.ifBlank { "API 598 Zero Leakage" }, ValveLifecycleEngine.LEAKAGE_RATE_OPTIONS, { onChange(details.copy(leakageRate = it)) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(details.testMedium, { onChange(details.copy(testMedium = it)) }, "Test Medium", Modifier.weight(1.3f))
            ErpTextField(if (details.waterChloridePpm > 0) details.waterChloridePpm.toString() else "", { onChange(details.copy(waterChloridePpm = it.toDoubleOrNull() ?: 0.0)) }, if (isSs) "Chloride (<30)" else "Chloride ppm", Modifier.weight(0.7f), keyboardType = KeyboardType.Decimal)
        }
        if (chlorideHigh) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Warning: Chloride is ${details.waterChloridePpm} ppm. Must be strictly < 30 ppm for SS/Duplex valves.",
                    modifier = Modifier.padding(8.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = t.dangerInk
                )
            }
        }
        if (specialTests.isNotEmpty()) {
            HorizontalDivider(color = t.border)
            if (SpecialValveTestKey.SAFETY_POP in specialTests) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(if (details.safetySetBar > 0) details.safetySetBar.toString() else "", { onChange(details.copy(safetySetBar = it.toDoubleOrNull() ?: 0.0)) }, "Set bar", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                    ErpTextField(if (details.safetyBlowdownPct > 0) details.safetyBlowdownPct.toString() else "", { onChange(details.copy(safetyBlowdownPct = it.toDoubleOrNull() ?: 0.0)) }, "Blowdown %", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                    ErpTextField(if (details.safetyReseatBar > 0) details.safetyReseatBar.toString() else "", { onChange(details.copy(safetyReseatBar = it.toDoubleOrNull() ?: 0.0)) }, "Reseat bar", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                }
            }
            if (SpecialValveTestKey.CONTROL_CV in specialTests) {
                ErpTextField(details.controlCv, { onChange(details.copy(controlCv = it)) }, "Control Valve Cv")
                LabeledCheckboxRow("Stroke / Hysteresis Calibration OK", details.controlStrokeOk, "ctrl_stroke_checkbox") {
                    onChange(details.copy(controlStrokeOk = it))
                }
            }
            if (SpecialValveTestKey.BELLOW_HELIUM in specialTests) {
                ErpTextField(details.heliumLeakRate, { onChange(details.copy(heliumLeakRate = it)) }, "Helium Leak Rate")
            }
            if (SpecialValveTestKey.CRYOGENIC_COLD_BOX in specialTests) {
                ErpTextField(if (details.cryoTempC != 0.0) details.cryoTempC.toString() else "-196", { onChange(details.copy(cryoTempC = it.toDoubleOrNull() ?: 0.0)) }, "Cryo Temp (C)", keyboardType = KeyboardType.Decimal)
            }
            if (SpecialValveTestKey.FIRE_SAFE in specialTests) {
                ErpTextField(details.fireSafeRef, { onChange(details.copy(fireSafeRef = it)) }, "Fire-Safe Ref (API 607/6FA)")
            }
            if (SpecialValveTestKey.FUGITIVE_EMISSION in specialTests) {
                ErpTextField(details.fugitiveRef, { onChange(details.copy(fugitiveRef = it)) }, "Fugitive Ref (ISO 15848)")
            }
            if (SpecialValveTestKey.TORQUE_TEST in specialTests) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(if (details.openingTorqueNm > 0) details.openingTorqueNm.toString() else "", { onChange(details.copy(openingTorqueNm = it.toDoubleOrNull() ?: 0.0)) }, "Open Torque Nm", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                    ErpTextField(if (details.closingTorqueNm > 0) details.closingTorqueNm.toString() else "", { onChange(details.copy(closingTorqueNm = it.toDoubleOrNull() ?: 0.0)) }, "Close Torque Nm", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                }
            }
            if (SpecialValveTestKey.TRUNNION_BEARING in specialTests) {
                LabeledCheckboxRow("Trunnion Bearing Verified", details.trunnionBearingOk, "trunnion_ok_checkbox") {
                    onChange(details.copy(trunnionBearingOk = it))
                }
            }
        }
    }

    CollapsibleLifecycleSection(
        title = "Stage 3 & 4: NDT Checklist & Special Processes",
        testTag = "ndt_machining_section_toggle"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("VT (MSS SP-55)", details.ndtVtMssSp55, listOf("", "PASS", "FAIL", "N/A"), { onChange(details.copy(ndtVtMssSp55 = it)) }, Modifier.weight(1f))
            ErpTextField(details.ndtRtFilmId, { onChange(details.copy(ndtRtFilmId = it)) }, "RT Film ID", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("UT Result", details.ndtUtResult, listOf("", "PASS", "FAIL", "N/A"), { onChange(details.copy(ndtUtResult = it)) }, Modifier.weight(1f))
            ErpDropdownField("MPI / MT", details.ndtMpiResult, listOf("", "PASS", "FAIL", "N/A"), { onChange(details.copy(ndtMpiResult = it)) }, Modifier.weight(1f))
            ErpDropdownField("LPI / PT", details.ndtLpiResult, listOf("", "PASS", "FAIL", "N/A"), { onChange(details.copy(ndtLpiResult = it)) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(details.ndtPmiPre, { onChange(details.copy(ndtPmiPre = it)) }, "PMI Pre", Modifier.weight(1f))
            ErpTextField(details.ndtPmiPost, { onChange(details.copy(ndtPmiPost = it)) }, "PMI Post", Modifier.weight(1f))
            ErpTextField(details.utWallThicknessMm, { onChange(details.copy(utWallThicknessMm = it)) }, "UT Wall mm", Modifier.weight(1f))
        }
        ErpTextField(details.faceToFaceMm, { onChange(details.copy(faceToFaceMm = it)) }, "Face-to-Face (mm)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(details.calibrationGaugeId, { onChange(details.copy(calibrationGaugeId = it)) }, "Cal. Gauge ID", Modifier.weight(1f))
            ErpTextField(details.calibrationValidTill, { onChange(details.copy(calibrationValidTill = it)) }, "Cal. Valid Till", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Blasting Std", details.blastingStandard, listOf("") + ValveLifecycleEngine.BLASTING_STANDARDS, { onChange(details.copy(blastingStandard = it)) }, Modifier.weight(1f))
            ErpTextField(if (details.paintDftMicrons > 0) details.paintDftMicrons.toString() else "", { onChange(details.copy(paintDftMicrons = it.toDoubleOrNull() ?: 0.0)) }, "Paint DFT (um)", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
        }
        LabeledCheckboxRow("Flange Drilling & Dimensions OK", details.flangeDimOk, "flange_dim_checkbox") {
            onChange(details.copy(flangeDimOk = it))
        }
        Text("Special Processes Completed", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = t.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ValveLifecycleEngine.SPECIAL_PROCESS_OPTIONS.forEach { proc ->
                val selected = proc in selectedProcs
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable {
                            val next = if (selected) selectedProcs - proc else selectedProcs + proc
                            onChange(details.copy(specialProcesses = next.joinToString(", ")))
                        },
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) t.accentContainer else t.cardSurface,
                    border = BorderStroke(1.dp, if (selected) t.accentPrimary else t.border)
                ) {
                    Text(
                        text = proc,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selected) t.accentPrimary else t.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun SerialAssemblySectionPanel(
    meta: SerialAssemblyMeta,
    onChange: (SerialAssemblyMeta) -> Unit
) {
    CollapsibleLifecycleSection(
        title = "Stage 5: Stem Heat, Trim & Actuator Tracking",
        testTag = "serial_asm_section_toggle"
    ) {
        ErpTextField(meta.stemHeatNo, { onChange(meta.copy(stemHeatNo = it)) }, "Stem Heat No.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField("Seat Material", meta.seatMaterial, listOf("") + ValveLifecycleEngine.SEAT_MATERIAL_OPTIONS, { onChange(meta.copy(seatMaterial = it)) }, Modifier.weight(1f))
            ErpDropdownField("Bolting Spec", meta.boltingSpec, listOf("") + ValveLifecycleEngine.BOLTING_OPTIONS, { onChange(meta.copy(boltingSpec = it)) }, Modifier.weight(1f))
        }
        ErpDropdownField("Gasket Spec", meta.gasketSpec, listOf("") + ValveLifecycleEngine.GASKET_OPTIONS, { onChange(meta.copy(gasketSpec = it)) })
        ErpDropdownField("Gland Packing", meta.glandPacking, listOf("") + ValveLifecycleEngine.GLAND_PACKING_OPTIONS, { onChange(meta.copy(glandPacking = it)) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(meta.actuatorMake, { onChange(meta.copy(actuatorMake = it)) }, "Actuator Make", Modifier.weight(1f))
            ErpTextField(meta.actuatorModel, { onChange(meta.copy(actuatorModel = it)) }, "Model", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(meta.gearRatio, { onChange(meta.copy(gearRatio = it)) }, "Gear Ratio", Modifier.weight(1f))
            ErpTextField(meta.limitSwitch, { onChange(meta.copy(limitSwitch = it)) }, "Limit Switch", Modifier.weight(1f))
        }
    }
}

@Composable
fun TpiWitnessHoldPointsSection(
    meta: TpiWitnessMeta,
    onChange: (TpiWitnessMeta) -> Unit
) {
    CollapsibleLifecycleSection(
        title = "Stage 7: Witness Hold Points & IBR Stamping",
        testTag = "tpi_witness_section_toggle",
        defaultExpanded = true
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(meta.callLetterNo, { onChange(meta.copy(callLetterNo = it)) }, "Call Letter No.", Modifier.weight(1f))
            ErpTextField(meta.callDate, { onChange(meta.copy(callDate = it)) }, "Call Date (YYYY-MM-DD)", Modifier.weight(1f))
        }
        ValveLifecycleEngine.TPI_HOLD_POINT_LABELS.forEachIndexed { idx, label ->
            ErpDropdownField(
                label = label,
                selectedValue = meta.holdPoints.getOrElse(idx) { "PENDING" },
                options = ValveLifecycleEngine.HOLD_POINT_STATUSES,
                onSelect = { chosen ->
                    val next = meta.holdPoints.toMutableList()
                    while (next.size < 4) next.add("PENDING")
                    next[idx] = chosen
                    onChange(meta.copy(holdPoints = next))
                }
            )
        }
        LabeledCheckboxRow("IBR Form III-C Signed", meta.ibrForm3cSigned, "tpi_ibr_form3c_checkbox") {
            onChange(meta.copy(ibrForm3cSigned = it))
        }
        LabeledCheckboxRow("IBR Body Hard-Punch Verified", meta.ibrHardPunchVerified, "tpi_ibr_punch_checkbox") {
            onChange(meta.copy(ibrHardPunchVerified = it))
        }
    }
}

@Composable
fun Stage8PaintNameplateSection(
    meta: Stage8DispatchMeta,
    onChange: (Stage8DispatchMeta) -> Unit,
    onPreviewNameplate: (() -> Unit)? = null
) {
    CollapsibleLifecycleSection(
        title = "Stage 8: Paint DFT, RAL & SS Nameplate Check",
        badge = if (meta.dftMicrons > 0.0) "${meta.dftMicrons} um" else "Pending",
        testTag = "stage8_paint_section_toggle"
    ) {
        ErpDropdownField("Blasting Standard", meta.blastingStandard, ValveLifecycleEngine.BLASTING_STANDARDS, { onChange(meta.copy(blastingStandard = it)) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(meta.primerCoat, { onChange(meta.copy(primerCoat = it)) }, "Primer", Modifier.weight(1f))
            ErpTextField(meta.intermediateCoat, { onChange(meta.copy(intermediateCoat = it)) }, "Intermediate", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(meta.finishCoat, { onChange(meta.copy(finishCoat = it)) }, "Finish Coat", Modifier.weight(1f))
            ErpTextField(if (meta.dftMicrons > 0.0) meta.dftMicrons.toString() else "", { onChange(meta.copy(dftMicrons = it.toDoubleOrNull() ?: 0.0)) }, "DFT (microns)", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
        }
        ErpTextField(meta.ralCode, { onChange(meta.copy(ralCode = it)) }, "RAL Color Code")
        LabeledCheckboxRow("Paint Adhesion Verified", meta.adhesionOk, "stage8_adhesion_checkbox") { onChange(meta.copy(adhesionOk = it)) }
        LabeledCheckboxRow("SS Nameplate Verified", meta.nameplateVerified, "stage8_nameplate_checkbox") { onChange(meta.copy(nameplateVerified = it)) }
        LabeledCheckboxRow("Flow Direction Arrow Verified", meta.flowArrowVerified, "stage8_arrow_checkbox") { onChange(meta.copy(flowArrowVerified = it)) }
        LabeledCheckboxRow("API / CE / IBR Monogram OK", meta.monogramVerified, "stage8_monogram_checkbox") { onChange(meta.copy(monogramVerified = it)) }
        if (onPreviewNameplate != null) {
            OutlinedButton(
                onClick = onPreviewNameplate,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("stage8_preview_nameplate_button")
            ) {
                Text("Preview / Share SS Nameplate")
            }
        }
    }
}

@Composable
fun ComplianceGateDialog(
    title: String,
    gate: ComplianceGateResult,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onConfirmOverride: (String) -> Unit
) {
    val t = LocalGvplTheme.current
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = t.dangerInk
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isAdmin) "Compliance blockers found. Enter a mandatory override reason to proceed (logged to Audit Trail)." else "Blocked by mandatory compliance gate. Contact an Administrator to resolve or override.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = t.dangerBg,
                    border = BorderStroke(1.dp, t.dangerBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        gate.blockers.forEach { blocker ->
                            Text("- $blocker", style = MaterialTheme.typography.bodySmall, color = t.dangerInk)
                        }
                    }
                }
                if (isAdmin) {
                    ErpTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = "Admin Override Reason *",
                        singleLine = false,
                        minLines = 2
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("gate_cancel_button")) {
                Text("Cancel")
            }
        },
        confirmButton = {
            if (isAdmin) {
                Button(
                    onClick = { onConfirmOverride(reason.trim()) },
                    enabled = reason.trim().isNotEmpty(),
                    modifier = Modifier.testTag("gate_override_confirm_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = t.warningInk)
                ) {
                    Text("Override & Proceed")
                }
            }
        }
    )
}

@Composable
fun TextPreviewShareDialog(
    title: String,
    bodyText: String,
    onDismiss: () -> Unit,
    onShare: () -> Unit
) {
    val t = LocalGvplTheme.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)) },
        text = {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.pageBackground,
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = bodyText,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textPrimary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("preview_close_button")) {
                Text("Close")
            }
        },
        confirmButton = {
            Button(
                onClick = onShare,
                modifier = Modifier.testTag("preview_share_button"),
                colors = ButtonDefaults.buttonColors(containerColor = t.accentPrimary)
            ) {
                Text("Share / Print")
            }
        }
    )
}
