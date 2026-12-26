package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FinancialYearHelper
import com.example.data.MrpAndBomTreeEngine
import com.example.data.MrpDemandLine
import com.example.data.MrpExceptionItem
import com.example.data.MrpRunSnapshot
import com.example.services.EnterprisePrintDossiers
import com.example.ui.components.BadgeTone
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpTextField
import com.example.ui.components.GvplCard
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.GvplRoyalBlue
import com.example.ui.theme.LocalGvplTheme
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.ErpViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun EnterpriseOrderWiseMrpCard(
    viewModel: ErpViewModel,
    canWrite: Boolean
) {
    val context = LocalContext.current
    val t = LocalGvplTheme.current
    val bomDefinitions by viewModel.bomDefinitions.collectAsStateWithLifecycle()
    val allSalesDocs by viewModel.allSalesDocs.collectAsStateWithLifecycle()
    val itemsList by viewModel.items.collectAsStateWithLifecycle()
    val allPurchaseDocs by viewModel.allPurchaseDocs.collectAsStateWithLifecycle()
    val allStoreTxns by viewModel.allStoreTxns.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val selectedFy by viewModel.selectedFinancialYear.collectAsStateWithLifecycle()

    val savedRunPairs = remember(bomDefinitions) {
        bomDefinitions
            .filter { MrpAndBomTreeEngine.isMrpRunBomDoc(it) }
            .mapNotNull { doc -> MrpAndBomTreeEngine.parseMrpRunFromBomRecord(doc)?.let { doc.id to it } }
    }

    var selectedRunId by remember { mutableStateOf("") }
    var unitName by remember { mutableStateOf("Unit-1") }
    var cutOffDate by remember {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 30) }
        mutableStateOf(SimpleDateFormat("dd-MM-yyyy", Locale.US).format(cal.time))
    }
    var demandLines by remember { mutableStateOf<List<MrpDemandLine>>(emptyList()) }
    var exceptions by remember { mutableStateOf<List<MrpExceptionItem>>(emptyList()) }
    var exceptionsChecked by remember { mutableStateOf(false) }
    var activeRun by remember { mutableStateOf<MrpRunSnapshot?>(null) }
    var segTab by remember { mutableStateOf("PO") }

    val nextMrpNo = remember(bomDefinitions, selectedFy) {
        val fy = selectedFy.ifBlank { FinancialYearHelper.computeIndianFy() }
        val existingNos = bomDefinitions.filter { MrpAndBomTreeEngine.isMrpRunBomDoc(it) }.map { it.drawingNo }
        FinancialYearHelper.nextFyScopedDocNo("MRP", fy, existingNos, 3)
    }

    val displayedRun = remember(selectedRunId, savedRunPairs, activeRun) {
        if (selectedRunId.isNotBlank()) {
            savedRunPairs.firstOrNull { it.first == selectedRunId }?.second ?: activeRun
        } else activeRun
    }

    GvplCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Order-Wise Backward MRP Run",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "4-Step Backward Scheduling from SO Delivery Dates (Load Demand -> Check Exceptions -> Run MRP -> Release).",
                        style = MaterialTheme.typography.bodySmall,
                        color = t.textSecondary
                    )
                }
                if (displayedRun != null) {
                    OutlinedButton(
                        onClick = {
                            EnterprisePrintDossiers.printMrpActionPlanDossier(context, displayedRun, company)
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(GvplIcons.PrintDoc, contentDescription = "Print MRP Action Plan", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Print Plan")
                    }
                }
            }

            if (savedRunPairs.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedRunId.isBlank(),
                        onClick = { selectedRunId = "" },
                        label = { Text("New ($nextMrpNo)") }
                    )
                    savedRunPairs.take(8).forEach { (docId, snap) ->
                        FilterChip(
                            selected = selectedRunId == docId,
                            onClick = { selectedRunId = docId },
                            label = { Text("${snap.mrpNo} (${snap.approvalState})") }
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpDropdownField(
                    label = "Unit",
                    selectedValue = unitName,
                    options = listOf("Unit-1", "Unit-2"),
                    onSelect = { unitName = it },
                    modifier = Modifier.weight(1f)
                )
                ErpTextField(
                    value = cutOffDate,
                    onValueChange = { cutOffDate = it },
                    label = "Cut-Off Date",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val loaded = MrpAndBomTreeEngine.loadMrpDemandLines(allSalesDocs, cutOffDate)
                        selectedRunId = ""
                        activeRun = null
                        demandLines = loaded
                        exceptions = emptyList()
                        exceptionsChecked = false
                        viewModel.showMessage(
                            if (loaded.isEmpty()) "No approved/pending SO demand found up to $cutOffDate."
                            else "Loaded ${loaded.size} Sales Order demand line(s)."
                        )
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GvplRoyalBlue)
                ) { Text("1. Load Demand") }

                Button(
                    onClick = {
                        val found = MrpAndBomTreeEngine.checkMrpExceptions(demandLines, itemsList, bomDefinitions)
                        exceptions = found
                        exceptionsChecked = true
                        val errs = found.count { it.severity == "ERROR" }
                        viewModel.showMessage(
                            if (errs > 0) "Found $errs blocking BOM/Item error(s)."
                            else "Exception check completed (${found.size} advisory notes)."
                        )
                    },
                    enabled = demandLines.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WarmAmber)
                ) { Text("2. Check Exceptions") }

                Button(
                    onClick = {
                        val checkedList = if (!exceptionsChecked) {
                            MrpAndBomTreeEngine.checkMrpExceptions(demandLines, itemsList, bomDefinitions).also {
                                exceptions = it
                                exceptionsChecked = true
                            }
                        } else exceptions
                        if (checkedList.any { it.severity == "ERROR" }) {
                            viewModel.showMessage("Resolve blocking BOM/Item errors before executing MRP.")
                            return@Button
                        }
                        val todayDmy = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Calendar.getInstance().time)
                        val snap = MrpAndBomTreeEngine.executeBackwardMrpRun(
                            mrpNo = nextMrpNo,
                            unitName = unitName,
                            runDate = todayDmy,
                            cutOffDate = cutOffDate,
                            demandLines = demandLines,
                            items = itemsList,
                            bomDefinitions = bomDefinitions,
                            purchaseDocs = allPurchaseDocs,
                            storeTxns = allStoreTxns
                        )
                        selectedRunId = ""
                        activeRun = snap
                        viewModel.showMessage("Backward MRP ${snap.mrpNo} executed (${snap.plannedLines.size} lines).")
                    },
                    enabled = demandLines.any { it.selected },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                ) { Text("3. Run MRP") }
            }

            if (demandLines.isNotEmpty() && selectedRunId.isBlank()) {
                HorizontalDivider()
                Text(
                    "SO Demand Lines (${demandLines.count { it.selected }}/${demandLines.size} selected)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                demandLines.take(8).forEachIndexed { idx, dl ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Checkbox(
                                checked = dl.selected,
                                onCheckedChange = { ck ->
                                    demandLines = demandLines.toMutableList().also { it[idx] = dl.copy(selected = ck) }
                                }
                            )
                            Column {
                                Text("${dl.soNo} • ${dl.itemName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text("Due: ${dl.deliveryDate}${if (dl.isIbrOrder) " • IBR" else ""}", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                            }
                        }
                        Text("${ErpFormatters.qty(dl.qty)} NOS", style = MonoCodeStyle)
                    }
                }
            }

            if (exceptionsChecked) {
                Surface(
                    color = if (exceptions.any { it.severity == "ERROR" }) t.dangerBg else if (exceptions.isEmpty()) t.successBg else t.warningBg,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (exceptions.isEmpty()) {
                            Text("All SO items and multi-level BOMs verified cleanly.", color = t.successInk, style = MaterialTheme.typography.bodySmall)
                        } else {
                            exceptions.take(6).forEach { ex ->
                                Text("[${ex.severity}] ${ex.soNo}: ${ex.message}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            if (displayedRun != null) {
                HorizontalDivider()
                val poLines = displayedRun.plannedLines.filter { it.segregation == "PO" }
                val mfgLines = displayedRun.plannedLines.filter { it.segregation == "MFG" }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = segTab == "PO", onClick = { segTab = "PO" }, label = { Text("PO (${poLines.size})") })
                        FilterChip(selected = segTab == "MFG", onClick = { segTab = "MFG" }, label = { Text("MFG (${mfgLines.size})") })
                    }
                    StatusBadge(
                        label = displayedRun.approvalState,
                        tone = if (displayedRun.released) BadgeTone.SUCCESS else BadgeTone.INFO
                    )
                }

                val visible = if (segTab == "PO") poLines else mfgLines
                visible.take(10).forEach { ln ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(ln.itemName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text(
                                    "Short: ${ErpFormatters.qty(ln.netShortageQty)} ${ln.uom}",
                                    style = MonoCodeStyle,
                                    color = if (ln.netShortageQty > 0.0) t.dangerInk else t.successInk
                                )
                            }
                            Text(
                                "SO: ${ln.salesOrderRef.ifBlank { "-" }} | ${ln.executionType} | Start ${ln.plannedStartDate} -> Due ${ln.requiredDate}",
                                style = MaterialTheme.typography.bodySmall,
                                color = t.textSecondary
                            )
                            if (ln.releasedDocNo.isNotBlank()) {
                                Text("Released: ${ln.releasedDocNo}", style = MonoCodeStyle, color = t.accentPrimary)
                            }
                        }
                    }
                }

                if (canWrite) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                viewModel.saveMrpRun(displayedRun, selectedRunId.ifBlank { null }) { savedId ->
                                    selectedRunId = savedId
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text("Save Run") }
                        Button(
                            onClick = {
                                viewModel.releaseMrpRun(displayedRun, selectedRunId.ifBlank { null })
                            },
                            enabled = !displayedRun.released,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ForestGreen)
                        ) { Text(if (displayedRun.released) "Released" else "4. Release MRP") }
                    }
                }
            }
        }
    }
}
