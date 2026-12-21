package com.example.data

data class WorkspaceIntegritySnapshot(
    val configMasters: List<ConfigMasterRecord> = emptyList(),
    val items: List<ItemRecord> = emptyList(),
    val parties: List<PartyRecord> = emptyList(),
    val employees: List<EmployeeRecord> = emptyList(),
    val purchaseDocs: List<PurchaseDocRecord> = emptyList(),
    val storeTxns: List<StoreTxnRecord> = emptyList(),
    val prcOrders: List<PrcRecord> = emptyList(),
    val processLogs: List<ProcessLogRecord> = emptyList(),
    val outsourceChallans: List<OutsourceChallanRecord> = emptyList(),
    val qcRecords: List<QcRecord> = emptyList(),
    val dispatchRecords: List<DispatchRecord> = emptyList(),
    val shiftAttendance: List<ShiftAttendanceRecord> = emptyList(),
    val machineDowntime: List<MachineDowntimeRecord> = emptyList(),
    val salesDocs: List<SalesDocRecord> = emptyList(),
    val ibrMtcs: List<IbrMtcRecord> = emptyList(),
    val ibrLogs: List<IbrLogRecord> = emptyList(),
    val ibrMoves: List<IbrMoveRecord> = emptyList()
)

object ReferentialIntegrity {

    private fun norm(v: String?): String = v.orEmpty().trim().lowercase()

    private fun eq(a: String?, b: String?): Boolean {
        val na = norm(a)
        val nb = norm(b)
        return na.isNotEmpty() && nb.isNotEmpty() && na == nb
    }

    private fun parsePipeLines(raw: String?): List<String> =
        raw.orEmpty().split('\n', ';').map { it.trim() }.filter { it.isNotEmpty() }

    fun findLinkedRecordsForMaster(
        collectionName: String,
        recordId: String,
        snapshot: WorkspaceIntegritySnapshot
    ): Pair<String, List<LinkedRecordRef>> {
        val links = mutableListOf<LinkedRecordRef>()
        fun push(ref: LinkedRecordRef) {
            if (links.none { it.collectionName == ref.collectionName && it.recordId == ref.recordId }) {
                links.add(ref)
            }
        }

        when (collectionName) {
            "config_masters" -> {
                val cfg = snapshot.configMasters.firstOrNull { it.id == recordId }
                    ?: return "Configuration Master" to emptyList()
                val name = cfg.name
                val code = cfg.code
                val mt = cfg.masterType
                val label = "${mt.replace('_', ' ')}: $name"

                if (mt == "MATERIAL_GRADE") {
                    snapshot.items.forEach { it ->
                        if (eq(it.materialGrade, name) || (code.isNotBlank() && eq(it.materialGrade, code))) {
                            push(LinkedRecordRef("Item Master", "items", it.id, it.itemCode.ifBlank { it.itemName }, "${it.itemName} uses Material Grade \"${it.materialGrade}\"", ErpDestination.ITEM_MASTER, it.itemType))
                        }
                    }
                    snapshot.purchaseDocs.forEach { po ->
                        val lines = GvplPurchaseCatalog.parsePurchaseLineItems(po)
                        if (lines.any { eq(it.materialGrade, name) || (code.isNotBlank() && eq(it.materialGrade, code)) }) {
                            push(LinkedRecordRef("Purchase", "purchase_orders", po.id, po.docNo, "${po.docType} ${po.docNo} specifies \"$name\"", ErpDestination.PURCHASE))
                        }
                    }
                    snapshot.outsourceChallans.forEach { oc ->
                        if (eq(oc.materialGrade, name) || (code.isNotBlank() && eq(oc.materialGrade, code))) {
                            push(LinkedRecordRef("Outsource", "outsource_challans", oc.id, oc.challanNo, "Challan ${oc.challanNo} references \"${oc.materialGrade}\"", ErpDestination.OUTSOURCE))
                        }
                    }
                }

                if (mt == "ITEM_CATEGORY" || mt == "SCRAP_GROUP") {
                    snapshot.items.forEach { it ->
                        if (eq(it.category, name) || BomSerializer.parseGroups(it.groupName).any { eq(it, name) }) {
                            push(LinkedRecordRef("Item Master", "items", it.id, it.itemCode.ifBlank { it.itemName }, "${it.itemName} belongs to \"$name\"", ErpDestination.ITEM_MASTER, it.itemType))
                        }
                    }
                    snapshot.storeTxns.forEach { st ->
                        if (eq(st.itemCategory, name)) {
                            push(LinkedRecordRef("Store", "store_transactions", st.id, st.docNo, "Store ${st.txnType} ${st.docNo} uses \"$name\"", ErpDestination.STORE))
                        }
                    }
                }

                if (mt == "HSN") {
                    snapshot.items.forEach { it ->
                        if (eq(it.hsnCode, code) || eq(it.hsnCode, name)) {
                            push(LinkedRecordRef("Item Master", "items", it.id, it.itemCode.ifBlank { it.itemName }, "${it.itemName} uses HSN \"${it.hsnCode}\"", ErpDestination.ITEM_MASTER, it.itemType))
                        }
                    }
                    snapshot.outsourceChallans.forEach { oc ->
                        if (eq(oc.hsnCode, code) || eq(oc.hsnCode, name)) {
                            push(LinkedRecordRef("Outsource", "outsource_challans", oc.id, oc.challanNo, "Challan ${oc.challanNo} uses HSN \"${oc.hsnCode}\"", ErpDestination.OUTSOURCE))
                        }
                    }
                }

                if (mt == "PROCESS_STAGE") {
                    snapshot.prcOrders.forEach { p ->
                        if (eq(p.currentStage, name)) {
                            push(LinkedRecordRef("Production (PRC)", "prcs", p.id, p.prcNo, "${p.prcNo} is at stage \"$name\"", ErpDestination.PRODUCTION, "SOP_DESK"))
                        }
                    }
                    snapshot.processLogs.forEach { l ->
                        if (eq(l.stageName, name) || eq(l.nextStage, name) || eq(l.processFrom, name)) {
                            push(LinkedRecordRef("Production Log", "process_logs", l.id, l.prcNo, "Log for ${l.prcNo} uses \"$name\"", ErpDestination.PRODUCTION, "PRODUCTION_LOG"))
                        }
                    }
                    snapshot.outsourceChallans.forEach { oc ->
                        if (eq(oc.processName, name) || eq(oc.nextProcess, name)) {
                            push(LinkedRecordRef("Outsource", "outsource_challans", oc.id, oc.challanNo, "Challan ${oc.challanNo} process \"${oc.processName}\"", ErpDestination.OUTSOURCE))
                        }
                    }
                    snapshot.parties.forEach { pty ->
                        if (pty.vendorProcesses.isNotBlank() && norm(pty.vendorProcesses).contains(norm(name))) {
                            push(LinkedRecordRef("Account Master", "parties", pty.id, pty.companyName, "Vendor ${pty.companyName} offers \"$name\"", ErpDestination.ACCOUNT_MASTER, pty.partyType))
                        }
                    }
                }

                if (mt == "MACHINE") {
                    snapshot.processLogs.forEach { l ->
                        if (eq(l.machineName, name) || (code.isNotBlank() && eq(l.machineName, code))) {
                            push(LinkedRecordRef("Production Log", "process_logs", l.id, l.prcNo, "Log ${l.prcNo} ran on \"${l.machineName}\"", ErpDestination.PRODUCTION, "PRODUCTION_LOG"))
                        }
                    }
                    snapshot.machineDowntime.forEach { d ->
                        if (eq(d.machineName, name) || (code.isNotBlank() && eq(d.machineName, code))) {
                            push(LinkedRecordRef("Machine Downtime", "machine_downtime", d.id, d.logNo, "Downtime ${d.logNo} on \"${d.machineName}\"", ErpDestination.OPERATIONS_LOG))
                        }
                    }
                    snapshot.shiftAttendance.forEach { s ->
                        if (eq(s.machineName, name) || (code.isNotBlank() && eq(s.machineName, code))) {
                            push(LinkedRecordRef("Shift Attendance", "shift_attendance", s.id, "${s.employeeName} (${s.attendanceDate})", "Assigned to \"${s.machineName}\"", ErpDestination.OPERATIONS_LOG))
                        }
                    }
                }

                if (mt in listOf("DEPARTMENT", "DESIGNATION", "SHIFT", "USER_CATEGORY")) {
                    snapshot.employees.forEach { emp ->
                        val hit = (mt == "DEPARTMENT" && eq(emp.department, name)) ||
                            (mt == "DESIGNATION" && eq(emp.designation, name)) ||
                            (mt == "SHIFT" && eq(emp.shift, name)) ||
                            (mt == "USER_CATEGORY" && eq(emp.category, name))
                        if (hit) {
                            push(LinkedRecordRef("User Master", "employees", emp.id, "${emp.empCode} ${emp.name}", "Employee ${emp.name} uses \"$name\"", ErpDestination.USER_MASTER))
                        }
                    }
                    if (mt == "SHIFT") {
                        snapshot.processLogs.forEach { l ->
                            if (eq(l.shiftName, name)) {
                                push(LinkedRecordRef("Production Log", "process_logs", l.id, l.prcNo, "Log on ${l.logDate} used shift \"$name\"", ErpDestination.PRODUCTION))
                            }
                        }
                    }
                }

                if (mt == "TRANSPORT") {
                    snapshot.outsourceChallans.forEach { oc ->
                        if (eq(oc.transportName, name)) {
                            push(LinkedRecordRef("Outsource", "outsource_challans", oc.id, oc.challanNo, "Challan ${oc.challanNo} via \"$name\"", ErpDestination.OUTSOURCE))
                        }
                    }
                    snapshot.dispatchRecords.forEach { dsp ->
                        if (eq(dsp.transportName, name)) {
                            val isSales = GvplSalesCatalog.effectiveDispatchType(dsp) in listOf("PACKING", "DELIVERY_CHALLAN")
                            push(LinkedRecordRef(if (isSales) "Sales Challan" else "Packing & Dispatch", "dispatches", dsp.id, dsp.dispatchNo, "Dispatch ${dsp.dispatchNo} uses \"$name\"", if (isSales) ErpDestination.SALES else ErpDestination.PACKING_DISPATCH))
                        }
                    }
                }

                if (mt == "TERMS") {
                    snapshot.purchaseDocs.forEach { po ->
                        if (po.termsText.isNotBlank() && norm(po.termsText).contains(norm(name))) {
                            push(LinkedRecordRef("Purchase", "purchase_orders", po.id, po.docNo, "${po.docType} ${po.docNo} includes Terms \"$name\"", ErpDestination.PURCHASE))
                        }
                    }
                    snapshot.salesDocs.forEach { sd ->
                        if (sd.termsAndConditions.isNotBlank() && norm(sd.termsAndConditions).contains(norm(name))) {
                            push(LinkedRecordRef("Sales ${sd.docType}", "sales_docs", sd.id, sd.docNo, "${sd.docType} ${sd.docNo} includes Terms \"$name\"", ErpDestination.SALES))
                        }
                    }
                }

                if (mt in listOf("REJECTION_REASON", "IDLE_REASON", "REWORK_REASON", "NON_FEASIBILITY_REASON")) {
                    snapshot.processLogs.forEach { l ->
                        if (eq(l.reasonCode, code) || eq(l.reasonText, name)) {
                            push(LinkedRecordRef("Production Log", "process_logs", l.id, l.prcNo, "Log ${l.prcNo} uses reason \"${l.reasonCode.ifBlank { l.reasonText }}\"", ErpDestination.PRODUCTION, "PRODUCTION_LOG"))
                        }
                    }
                }

                if (mt == "TEST_TYPE") {
                    snapshot.qcRecords.forEach { q ->
                        if (eq(q.testMethod, name) || eq(q.testCategory, name)) {
                            push(LinkedRecordRef("Quality & NDT", "qc_records", q.id, q.reportNo, "QC Report ${q.reportNo} uses \"${q.testMethod}\"", ErpDestination.QUALITY_NDT))
                        }
                    }
                }

                if (mt == "MACHINE") {
                    snapshot.machineDowntime.forEach { d ->
                        if (eq(d.machineName, name) || eq(d.machineName, code)) {
                            push(LinkedRecordRef("Maintenance", "machine_downtime", d.id, d.logNo, "Maintenance ${d.logNo} on machine \"$name\"", ErpDestination.MAINTENANCE))
                        }
                    }
                }

                if (mt == "MAINTENANCE_ACTIVITY") {
                    snapshot.machineDowntime.forEach { d ->
                        if (eq(d.activityName, name)) {
                            push(LinkedRecordRef("Maintenance Plan", "machine_downtime", d.id, d.logNo, "PM Plan ${d.logNo} uses activity \"$name\"", ErpDestination.MAINTENANCE))
                        }
                    }
                }

                if (mt == "IDLE_REASON") {
                    snapshot.machineDowntime.forEach { d ->
                        if (eq(d.idleReason, name)) {
                            push(LinkedRecordRef("Machine Breakdown", "machine_downtime", d.id, d.logNo, "Breakdown ${d.logNo} uses idle reason \"$name\"", ErpDestination.MAINTENANCE))
                        }
                    }
                }

                if (mt == "GROUP") {
                    snapshot.configMasters.forEach { other ->
                        if (other.id != cfg.id && other.masterType == "GROUP" && eq(other.parentGroup, name)) {
                            push(LinkedRecordRef("Group Master", "config_masters", other.id, other.code.ifBlank { other.name }, "Child group \"${other.name}\" uses parent \"$name\"", ErpDestination.CONFIGURATION, "GROUP"))
                        }
                    }
                }

                if (mt == "TAX") {
                    snapshot.configMasters.forEach { other ->
                        if (other.id != cfg.id && other.masterType == "TAX_CLASS") {
                            val refs = other.taxNames.split(",").map { it.trim() }.filter { it.isNotBlank() }
                            if (refs.any { eq(it, name) }) {
                                push(LinkedRecordRef("Tax Class", "config_masters", other.id, other.code.ifBlank { other.name }, "Tax Class \"${other.name}\" links Tax \"$name\"", ErpDestination.CONFIGURATION, "TAX_CLASS"))
                            }
                        }
                    }
                }

                if (mt == "EXPENSE") {
                    snapshot.configMasters.forEach { other ->
                        if (other.id != cfg.id && other.masterType == "TAX_CLASS") {
                            val refs = other.expenseNames.split(",").map { it.trim() }.filter { it.isNotBlank() }
                            if (refs.any { eq(it, name) }) {
                                push(LinkedRecordRef("Tax Class", "config_masters", other.id, other.code.ifBlank { other.name }, "Tax Class \"${other.name}\" links Expense \"$name\"", ErpDestination.CONFIGURATION, "TAX_CLASS"))
                            }
                        }
                    }
                }

                return label to links
            }

            "items" -> {
                val it = snapshot.items.firstOrNull { it.id == recordId }
                    ?: return "Item" to emptyList()
                val name = it.itemName
                val label = "${it.itemType.replace('_', ' ')}: $name"

                snapshot.items.forEach { other ->
                    if (other.id == it.id) return@forEach
                    val inSummary = parsePipeLines(other.bomSummary).any { line ->
                        eq(line.split("::").firstOrNull(), name)
                    }
                    if (inSummary || BomSerializer.parseGroups(other.groupName).any { eq(it, name) }) {
                        push(LinkedRecordRef("Item Master (BOM/Group)", "items", other.id, other.itemCode.ifBlank { other.itemName }, "\"${other.itemName}\" references this item in Group/BOM", ErpDestination.ITEM_MASTER, other.itemType))
                    }
                }
                snapshot.purchaseDocs.forEach { po ->
                    val lines = GvplPurchaseCatalog.parsePurchaseLineItems(po)
                    if (eq(po.itemName, name) || lines.any { eq(it.itemName, name) }) {
                        push(LinkedRecordRef("Purchase", "purchase_orders", po.id, po.docNo, "${po.docType} ${po.docNo} orders \"$name\"", ErpDestination.PURCHASE))
                    }
                }
                snapshot.storeTxns.forEach { st ->
                    if (st.txnType == "STORE_LOCATION") return@forEach
                    val lines = StoreCatalog.parseStoreLineItems(st)
                    if (eq(st.itemName, name) || lines.any { eq(it.itemName, name) }) {
                        push(LinkedRecordRef("Store", "store_transactions", st.id, st.docNo, "Store ${st.txnType} ${st.docNo} (${st.qty} ${st.uom.ifBlank { it.uom }})", ErpDestination.STORE))
                    }
                }
                snapshot.prcOrders.forEach { p ->
                    if (eq(p.productName, name)) {
                        push(LinkedRecordRef("Production (PRC)", "prcs", p.id, p.prcNo, "PRC ${p.prcNo} builds \"$name\" (Qty ${p.qty})", ErpDestination.PRODUCTION, "SOP_DESK"))
                    }
                }
                snapshot.outsourceChallans.forEach { oc ->
                    if (eq(oc.productName, name)) {
                        push(LinkedRecordRef("Outsource", "outsource_challans", oc.id, oc.challanNo, "Outsource Challan ${oc.challanNo} for \"$name\"", ErpDestination.OUTSOURCE))
                    }
                }
                snapshot.qcRecords.forEach { q ->
                    if (eq(q.productName, name)) {
                        push(LinkedRecordRef("Quality & NDT", "qc_records", q.id, q.reportNo, "QC Report ${q.reportNo} inspects \"$name\"", ErpDestination.QUALITY_NDT))
                    }
                }
                snapshot.dispatchRecords.forEach { dsp ->
                    val dcLines = GvplSalesCatalog.parseSalesLines(dsp.itemsJson)
                    if (eq(dsp.packingMaterial, name) || eq(dsp.productName, name) || dcLines.any { eq(it.itemName, name) }) {
                        val isSales = GvplSalesCatalog.effectiveDispatchType(dsp) in listOf("PACKING", "DELIVERY_CHALLAN")
                        push(LinkedRecordRef(if (isSales) "Sales Packing/DC" else "Packing & Dispatch", "dispatches", dsp.id, dsp.dispatchNo, "${dsp.dispatchNo} uses \"$name\"", if (isSales) ErpDestination.SALES else ErpDestination.PACKING_DISPATCH))
                    }
                }
                snapshot.salesDocs.forEach { sd ->
                    val sLines = GvplSalesCatalog.parseSalesLines(sd.itemsJson)
                    if (sLines.any { eq(it.itemName, name) }) {
                        push(LinkedRecordRef("Sales ${sd.docType}", "sales_docs", sd.id, sd.docNo, "Sales ${sd.docType} ${sd.docNo} includes \"$name\"", ErpDestination.SALES))
                    }
                }
                return label to links
            }

            "parties" -> {
                val pty = snapshot.parties.firstOrNull { it.id == recordId }
                    ?: return "Account Party" to emptyList()
                val name = pty.companyName
                snapshot.items.forEach { it ->
                    if (eq(it.customerName, name)) {
                        push(LinkedRecordRef("Item Master", "items", it.id, it.itemCode.ifBlank { it.itemName }, "Item \"${it.itemName}\" linked to customer \"$name\"", ErpDestination.ITEM_MASTER, it.itemType))
                    }
                }
                snapshot.purchaseDocs.forEach { po ->
                    if (eq(po.partyName, name)) {
                        push(LinkedRecordRef("Purchase", "purchase_orders", po.id, po.docNo, "${po.docType} ${po.docNo} issued to \"$name\"", ErpDestination.PURCHASE))
                    }
                }
                snapshot.storeTxns.forEach { st ->
                    if (eq(st.partyName, name)) {
                        push(LinkedRecordRef("Store", "store_transactions", st.id, st.docNo, "Store ${st.txnType} ${st.docNo} with \"$name\"", ErpDestination.STORE))
                    }
                }
                snapshot.prcOrders.forEach { p ->
                    if (eq(p.customerName, name)) {
                        push(LinkedRecordRef("Production (PRC)", "prcs", p.id, p.prcNo, "PRC ${p.prcNo} for \"$name\"", ErpDestination.PRODUCTION, "SOP_DESK"))
                    }
                }
                snapshot.outsourceChallans.forEach { oc ->
                    if (eq(oc.vendorName, name)) {
                        push(LinkedRecordRef("Outsource", "outsource_challans", oc.id, oc.challanNo, "Outsource Challan ${oc.challanNo} with \"$name\"", ErpDestination.OUTSOURCE))
                    }
                }
                snapshot.dispatchRecords.forEach { dsp ->
                    if (eq(dsp.customerName, name)) {
                        val isSales = GvplSalesCatalog.effectiveDispatchType(dsp) in listOf("PACKING", "DELIVERY_CHALLAN")
                        push(LinkedRecordRef(if (isSales) "Sales Challan" else "Packing & Dispatch", "dispatches", dsp.id, dsp.dispatchNo, "Dispatch ${dsp.dispatchNo} to \"$name\"", if (isSales) ErpDestination.SALES else ErpDestination.PACKING_DISPATCH))
                    }
                }
                snapshot.salesDocs.forEach { sd ->
                    if (eq(sd.customerName, name)) {
                        push(LinkedRecordRef("Sales ${sd.docType}", "sales_docs", sd.id, sd.docNo, "Sales ${sd.docType} ${sd.docNo} for \"$name\"", ErpDestination.SALES))
                    }
                }
                return "${pty.partyType}: $name" to links
            }

            "employees" -> {
                val emp = snapshot.employees.firstOrNull { it.id == recordId }
                    ?: return "Employee" to emptyList()
                snapshot.processLogs.forEach { l ->
                    if (eq(l.operatorName, emp.name)) {
                        push(LinkedRecordRef("Production Log", "process_logs", l.id, l.prcNo, "Log ${l.prcNo} operated by ${emp.name}", ErpDestination.PRODUCTION))
                    }
                }
                snapshot.qcRecords.forEach { q ->
                    if (eq(q.inspectorName, emp.name)) {
                        push(LinkedRecordRef("Quality & NDT", "qc_records", q.id, q.reportNo, "QC Report ${q.reportNo} inspected by ${emp.name}", ErpDestination.QUALITY_NDT))
                    }
                }
                snapshot.shiftAttendance.forEach { s ->
                    if (eq(s.empCode, emp.empCode) || eq(s.employeeName, emp.name)) {
                        push(LinkedRecordRef("Shift Attendance", "shift_attendance", s.id, s.attendanceDate, "Attendance on ${s.attendanceDate} (${s.status})", ErpDestination.OPERATIONS_LOG))
                    }
                }
                snapshot.machineDowntime.forEach { d ->
                    if (eq(d.reportedBy, emp.name) || eq(d.assignedTo, emp.name)) {
                        push(LinkedRecordRef("Maintenance", "machine_downtime", d.id, d.logNo, "Maintenance ${d.logNo} (${d.machineName}) involves ${emp.name}", ErpDestination.MAINTENANCE))
                    }
                }
                return "Employee: ${emp.empCode} ${emp.name}" to links
            }

            "prcs" -> {
                val prc = snapshot.prcOrders.firstOrNull { it.id == recordId }
                    ?: return "PRC" to emptyList()
                snapshot.processLogs.forEach { l ->
                    if (l.prcId == prc.id || eq(l.prcNo, prc.prcNo)) {
                        push(LinkedRecordRef("Production Log", "process_logs", l.id, l.prcNo, "${l.stageName} (${l.acceptedQty} OK)", ErpDestination.PRODUCTION, "PRODUCTION_LOG"))
                    }
                }
                snapshot.outsourceChallans.forEach { oc ->
                    if (eq(oc.prcNo, prc.prcNo)) {
                        push(LinkedRecordRef("Outsource", "outsource_challans", oc.id, oc.challanNo, "Jobwork Challan ${oc.challanNo} (${oc.processName})", ErpDestination.OUTSOURCE))
                    }
                }
                snapshot.qcRecords.forEach { q ->
                    if (eq(q.prcNo, prc.prcNo)) {
                        push(LinkedRecordRef("Quality & NDT", "qc_records", q.id, q.reportNo, "QC Report ${q.reportNo} (${q.result})", ErpDestination.QUALITY_NDT))
                    }
                }
                snapshot.dispatchRecords.forEach { d ->
                    if (eq(d.prcNo, prc.prcNo)) {
                        push(LinkedRecordRef("Packing & Dispatch", "dispatches", d.id, d.dispatchNo, "Dispatch ${d.dispatchNo} (${d.status})", ErpDestination.PACKING_DISPATCH))
                    }
                }
                snapshot.machineDowntime.forEach { d ->
                    if (eq(d.prcNo, prc.prcNo)) {
                        push(LinkedRecordRef("Maintenance", "machine_downtime", d.id, d.logNo, "Breakdown ${d.logNo} on ${d.machineName} linked to ${prc.prcNo}", ErpDestination.MAINTENANCE))
                    }
                }
                return "PRC: ${prc.prcNo}" to links
            }

            "purchase_orders" -> {
                val po = snapshot.purchaseDocs.firstOrNull { it.id == recordId }
                    ?: return "Purchase Document" to emptyList()
                snapshot.purchaseDocs.forEach { other ->
                    if (other.id != po.id && (eq(other.indentRefNo, po.docNo) || eq(other.refNo, po.docNo))) {
                        push(LinkedRecordRef("Purchase", "purchase_orders", other.id, other.docNo, "${other.docType} ${other.docNo} references ${po.docNo}", ErpDestination.PURCHASE))
                    }
                }
                snapshot.storeTxns.forEach { st ->
                    if (eq(st.poNo, po.docNo)) {
                        push(LinkedRecordRef("Store GRN", "store_transactions", st.id, st.docNo, "GRN ${st.docNo} against ${po.docNo}", ErpDestination.STORE, "GRN"))
                    }
                }
                return "${po.docType}: ${po.docNo}" to links
            }

            "store_transactions" -> {
                val st = snapshot.storeTxns.firstOrNull { it.id == recordId }
                    ?: return "Store Transaction" to emptyList()
                if (st.txnType == "STORE_LOCATION") {
                    snapshot.storeTxns.forEach { other ->
                        if (other.txnType != "STORE_LOCATION" && (eq(other.location, st.location) || (st.rack.isNotBlank() && eq(other.rack, st.rack)))) {
                            push(LinkedRecordRef("Store Transactions", "store_transactions", other.id, other.docNo, "${other.txnType} ${other.docNo} stored at ${other.location}/${other.rack}", ErpDestination.STORE))
                        }
                    }
                    return "Store Location: ${st.location} (${st.rack})" to links
                }
                return "Store Transaction: ${st.docNo}" to links
            }

            "ibr_mtcs" -> {
                val mtc = snapshot.ibrMtcs.firstOrNull { it.id == recordId }
                    ?: return "IBR MTC" to emptyList()
                snapshot.ibrLogs.filter { it.mtcId == mtc.id }.forEach { log ->
                    push(LinkedRecordRef("IBR Consumption Log", "ibr_logs", log.id, log.mtcNo, "Consumed ${IbrEngine.fmtQty(log.qty)} sets for ${log.clientName} (${log.status})", ErpDestination.QUALITY_NDT, "IBR"))
                }
                snapshot.ibrMoves.filter { it.mtcId == mtc.id && !it.returned }.forEach { mv ->
                    push(LinkedRecordRef("IBR Physical Custody", "ibr_moves", mv.id, mv.recNo.ifBlank { mv.mtcNo }, "Original MTC held by ${mv.clientName} since ${mv.dispatchDate}", ErpDestination.QUALITY_NDT, "IBR"))
                }
                return "IBR MTC: ${mtc.no}" to links
            }
        }
        return "Record" to links
    }
}
