package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CapaRecord
import com.example.data.Phase3Engines
import com.example.services.ShareAndLabelService
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun Capa8DSectionScreen(viewModel: ErpViewModel) {
    val context = LocalContext.current
    val extras = LocalGvplTheme.current
    val capas by viewModel.capaRecords.collectAsStateWithLifecycle()
    val company by viewModel.companyInfo.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val canWrite = remember(session) { viewModel.canCurrentUserWrite("Quality & NDT") }
    val canDelete = remember(session) { viewModel.canCurrentUserDelete("Quality & NDT") }

    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<CapaRecord?>(null) }
    var showCreate by remember { mutableStateOf(false) }

    val filtered = remember(capas, search) {
        capas.filter {
            search.isBlank() ||
                it.capaNo.contains(search, true) ||
                it.customerName.contains(search, true) ||
                it.valveSerialNo.contains(search, true) ||
                it.prcNo.contains(search, true) ||
                it.defectCategory.contains(search, true)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("capa_8d_section"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Customer Complaints, RMA & ISO/API 8D CAPA", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Open: ${capas.count { it.status != "CLOSED" }} | Closed: ${capas.count { it.status == "CLOSED" }} | Full 5-Why Root Cause, Photo Proof & 8D PDF",
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textMeta
                        )
                    }
                    if (canWrite) {
                        Button(onClick = { showCreate = true }, modifier = Modifier.testTag("new_capa_btn")) {
                            Icon(Icons.Default.Add, contentDescription = "Log CAPA", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New 8D")
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search CAPA no, customer, valve serial, PRC, defect...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (filtered.isEmpty()) {
            item {
                Text(
                    "No Customer Complaints, RMA returns, or 8D CAPA records logged yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extras.textMeta,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            }
        }

        items(filtered, key = { it.id }) { capa ->
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ReportProblem, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${capa.capaNo} — ${capa.recordType}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                color = when (capa.severity) {
                                    "CRITICAL" -> extras.dangerBg
                                    "MAJOR" -> extras.warningBg
                                    else -> extras.successBg
                                },
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(capa.severity, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(6.dp)) {
                                Text(capa.status, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text("${capa.customerName} | ${capa.productName} (Qty ${capa.returnQty.toInt()})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Serial: ${capa.valveSerialNo.ifBlank { "-" }} | PRC: ${capa.prcNo.ifBlank { "-" }} | Heat: ${capa.heatNo.ifBlank { "-" }} | Defect: ${capa.defectCategory}",
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.textMeta
                    )
                    if (capa.rootCause5Why.isNotBlank()) {
                        Text("5-Why Root Cause: ${capa.rootCause5Why}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (capa.photoProofDataUrl.isNotBlank()) {
                        Surface(color = extras.successBg, shape = RoundedCornerShape(6.dp)) {
                            Text("Photo Evidence Attached", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { ShareAndLabelService.printCapa8DPdf(context, company, capa) }) {
                            Icon(Icons.Default.Print, contentDescription = "Print 8D CAPA PDF", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("8D PDF")
                        }
                        if (canWrite) {
                            IconButton(onClick = { editing = capa }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit CAPA")
                            }
                        }
                        if (canDelete) {
                            IconButton(onClick = { viewModel.deleteCapaRecord(capa) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete CAPA", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate || editing != null) {
        Capa8DFormDialog(
            initial = editing,
            onDismiss = {
                showCreate = false
                editing = null
            },
            onSave = { rec ->
                viewModel.saveCapaRecord(rec)
                showCreate = false
                editing = null
            }
        )
    }
}

@Composable
private fun Capa8DFormDialog(
    initial: CapaRecord?,
    onDismiss: () -> Unit,
    onSave: (CapaRecord) -> Unit
) {
    val context = LocalContext.current
    val today = remember { SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date()) }
    var recordType by remember { mutableStateOf(initial?.recordType ?: "COMPLAINT") }
    var customerName by remember { mutableStateOf(initial?.customerName ?: "") }
    var productName by remember { mutableStateOf(initial?.productName ?: "") }
    var valveSerialNo by remember { mutableStateOf(initial?.valveSerialNo ?: "") }
    var prcNo by remember { mutableStateOf(initial?.prcNo ?: "") }
    var heatNo by remember { mutableStateOf(initial?.heatNo ?: "") }
    var returnQty by remember { mutableStateOf((initial?.returnQty ?: 1.0).toInt().toString()) }
    var defectCategory by remember { mutableStateOf(initial?.defectCategory ?: "Seat Leakage") }
    var severity by remember { mutableStateOf(initial?.severity ?: "MAJOR") }
    var status by remember { mutableStateOf(initial?.status ?: "OPEN") }
    var containment by remember { mutableStateOf(initial?.containmentAction ?: "") }
    var rootCause by remember { mutableStateOf(initial?.rootCause5Why ?: "") }
    var corrective by remember { mutableStateOf(initial?.correctiveAction ?: "") }
    var preventive by remember { mutableStateOf(initial?.preventiveAction ?: "") }
    var ownerName by remember { mutableStateOf(initial?.ownerName ?: "QA Head") }
    var targetDate by remember { mutableStateOf(initial?.targetDate ?: today) }
    var photoDataUrl by remember { mutableStateOf(initial?.photoProofDataUrl ?: "") }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            Phase3Engines.compressImageUriToBase64DataUrl(context, uri, 520, 70)?.let { photoDataUrl = it }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Log Complaint / RMA / 8D CAPA" else "Update ${initial.capaNo}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("COMPLAINT", "RMA_RETURN", "INTERNAL_NCR").forEach { rt ->
                        FilterChip(selected = recordType == rt, onClick = { recordType = rt }, label = { Text(rt.replace("_", " ")) })
                    }
                }
                OutlinedTextField(value = customerName, onValueChange = { customerName = it }, label = { Text("Customer / Account Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = productName, onValueChange = { productName = it }, label = { Text("Valve / Product Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = valveSerialNo, onValueChange = { valveSerialNo = it.uppercase() }, label = { Text("Valve Serial No") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = prcNo, onValueChange = { prcNo = it.uppercase() }, label = { Text("PRC No") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = heatNo, onValueChange = { heatNo = it.uppercase() }, label = { Text("Heat No") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = returnQty, onValueChange = { returnQty = it }, label = { Text("Affected Qty") }, singleLine = true, modifier = Modifier.weight(0.7f))
                }
                OutlinedTextField(value = defectCategory, onValueChange = { defectCategory = it }, label = { Text("Defect Category (e.g., Seat Leak, Porosity)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("CRITICAL", "MAJOR", "MINOR").forEach { sev ->
                        FilterChip(selected = severity == sev, onClick = { severity = sev }, label = { Text(sev) })
                    }
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("OPEN", "INVESTIGATING", "VERIFIED", "CLOSED").forEach { st ->
                        FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st) })
                    }
                }
                OutlinedTextField(value = containment, onValueChange = { containment = it }, label = { Text("D3: Immediate Containment Action") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = rootCause, onValueChange = { rootCause = it }, label = { Text("D4: 5-Why Root Cause Analysis") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = corrective, onValueChange = { corrective = it }, label = { Text("D5/D6: Corrective Action") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = preventive, onValueChange = { preventive = it }, label = { Text("D7: Preventive Action (FMEA/SOP)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = ownerName, onValueChange = { ownerName = it }, label = { Text("CAPA Owner") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = targetDate, onValueChange = { targetDate = it }, label = { Text("Target Date") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedButton(
                    onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = "Attach Defect Photo Proof", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (photoDataUrl.isNotBlank()) "Photo Evidence Attached (Tap to Replace)" else "Attach Defect / Gauge Photo Proof")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = customerName.isNotBlank() && productName.isNotBlank(),
                onClick = {
                    val base = initial ?: CapaRecord()
                    onSave(
                        base.copy(
                            recordType = recordType,
                            complaintDate = base.complaintDate.ifBlank { today },
                            customerName = customerName.trim(),
                            productName = productName.trim(),
                            valveSerialNo = valveSerialNo.trim(),
                            prcNo = prcNo.trim(),
                            heatNo = heatNo.trim(),
                            returnQty = returnQty.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 1.0,
                            defectCategory = defectCategory.trim(),
                            severity = severity,
                            containmentAction = containment.trim(),
                            rootCause5Why = rootCause.trim(),
                            correctiveAction = corrective.trim(),
                            preventiveAction = preventive.trim(),
                            ownerName = ownerName.trim(),
                            targetDate = targetDate.trim(),
                            status = status,
                            photoProofDataUrl = photoDataUrl
                        )
                    )
                }
            ) { Text("Save CAPA 8D") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
