import React, { useMemo, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  CalendarClock,
  CheckCircle2,
  ClipboardCheck,
  Download,
  Edit2,
  FileBarChart2,
  Package,
  Plus,
  Printer,
  RefreshCw,
  RotateCcw,
  Search,
  Trash2,
  Wrench,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, InlineFormError, KpiCard, Modal, StatusBadge } from '../components/UiPrimitives';
import { todayIsoDate } from '../lib/csv';
import { computeMachineOee } from '../lib/phase3Engines';
import {
  MAINTENANCE_FREQUENCIES,
  buildMachineReportSummaries,
  computeAutoDuePmRows,
  computeNextDueDate,
  computeSparesTotalCost,
  effectiveRecordType,
  effectiveWorkflowStage,
  nextMaintenanceDocNo,
  nowDisplayDateTime,
  parseActivityFrequencies,
  parseMaintenanceSpares,
  serializeMaintenanceSpares,
  todayDmy,
  type ComputedDuePmRow,
  type MaintenanceSpareItem,
} from '../lib/maintenanceHelpers';
import {
  MAINT_EPS,
  buildMaintenanceRbacCapabilities,
  validateBreakdownSave,
  validateMaintenanceSparesBatch,
  validateManualPmPlan,
  validatePmStageTransition,
  validateQuickIssueSpare,
  validateSchedulePmRows,
} from '../lib/maintenanceValidation';
import { nextStoreDocNo } from '../data/storeCatalog';
import { nextPurchaseDocNo, serializePurchaseLineItems } from '../data/purchaseCatalog';
import { openOfficialBreakdownSlipPrint, openOfficialMaintenancePrint } from '../lib/gvplPrintBrand';
import { syncGaugeMaintenancePlan } from '../lib/gaugeMaintenanceSync';
import {
  AddManualPmModal,
  BreakdownFormModal,
  HandoverCompleteModal,
  PreventiveActivityModal,
  ResolveBreakdownModal,
  SchedulePmModal,
} from './MaintenanceSuiteModals';
import {
  FIRESTORE_COLLECTIONS,
  type ConfigMasterRecord,
  type MachineDowntimeRecord,
} from '../types/erp';

type MaintTab = 'BREAKDOWN' | 'ACTIVITIES' | 'PLAN' | 'PROD_REQUEST' | 'REPORTS' | 'OEE';

function exportRowsToCsv(filename: string, headers: string[], rows: (string | number)[][]) {
  const escCsv = (v: string | number) => {
    const s = String(v ?? '');
    return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const csv = [headers.map(escCsv).join(','), ...rows.map((r) => r.map(escCsv).join(','))].join('\n');
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${filename}_${todayIsoDate()}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

export const MaintenanceSuiteView: React.FC = () => {
  const {
    companyInfo,
    financialYear,
    currentMember,
    isAdmin,
    machineDowntime,
    allMachineDowntime,
    allQcRecords,
    processLogs,
    configMasters,
    items,
    allStoreTxns,
    allPurchaseDocs,
    saveRecord,
    deleteRecord,
    reverseWorkflowRecord,
    syncItemOperationalCounters,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    showSampleAndDefaultLoaders,
    notify,
  } = useErp();

  const rbac = useMemo(
    () =>
      buildMaintenanceRbacCapabilities({
        isAdmin,
        canWrite: canWriteModule('Maintenance'),
        canModify: canModifyModule('Maintenance'),
        canDelete: canDeleteModule('Maintenance'),
      }),
    [isAdmin, canWriteModule, canModifyModule, canDeleteModule]
  );
  const canWrite = rbac.canWriteMaintenance;
  const canModify = rbac.canModifyMaintenance;
  const canDelete = rbac.canDeleteMaintenance;
  const canWriteStore = isAdmin || canWriteModule('Store');
  const canWritePurchase = isAdmin || canWriteModule('Purchase');

  const [activeTab, setActiveTab] = useState<MaintTab>('BREAKDOWN');
  const [search, setSearch] = useState('');

  // Sub-tabs matching GVPL video walkthrough
  const [bdSubTab, setBdSubTab] = useState<'OPEN' | 'COMPLETED'>('OPEN');
  const [planSubTab, setPlanSubTab] = useState<'DUE' | 'PLANNED' | 'COMPLETED'>('DUE');
  const [frequencyFilter, setFrequencyFilter] = useState<string>('All Frequency');
  const [selectedDueIds, setSelectedDueIds] = useState<Set<string>>(new Set());
  const [prodReqSubTab, setProdReqSubTab] = useState<'PLAN_REQUEST' | 'HANDOVER' | 'ACCEPTANCE'>('PLAN_REQUEST');
  const [reportSubTab, setReportSubTab] = useState<'MACHINE' | 'LOG_BOOK' | 'BREAKDOWN_REG'>('MACHINE');

  // Modals
  const [showBdModal, setShowBdModal] = useState(false);
  const [editingBd, setEditingBd] = useState<MachineDowntimeRecord | null>(null);
  const [resolvingBd, setResolvingBd] = useState<MachineDowntimeRecord | null>(null);
  const [issuingSpareFor, setIssuingSpareFor] = useState<MachineDowntimeRecord | null>(null);
  const [spareItemName, setSpareItemName] = useState('');
  const [spareQty, setSpareQty] = useState('1');
  const [quickSpareError, setQuickSpareError] = useState<string | null>(null);
  const [showActModal, setShowActModal] = useState(false);
  const [editingAct, setEditingAct] = useState<ConfigMasterRecord | null>(null);
  const [schedulingRows, setSchedulingRows] = useState<ComputedDuePmRow[] | null>(null);
  const [showManualPlan, setShowManualPlan] = useState(false);
  const [handoverTarget, setHandoverTarget] = useState<MachineDowntimeRecord | null>(null);

  const oeeRows = useMemo(
    () => computeMachineOee(configMasters, machineDowntime, processLogs),
    [configMasters, machineDowntime, processLogs]
  );

  const handleQuickIssueSpare = async () => {
    if (!issuingSpareFor) return;
    setQuickSpareError(null);
    const qty = Number(spareQty);
    const matched = items.find((i) => i.itemName === spareItemName) || null;
    const check = validateQuickIssueSpare({
      record: issuingSpareFor,
      item: matched,
      qty,
      canModifyMaintenance: canModify,
      canWriteStore,
    });
    if (!check.valid || !matched) {
      const msg = check.errors[0] || 'Select a valid Store item and positive quantity.';
      setQuickSpareError(msg);
      notify(msg, 'error');
      return;
    }

    const docNo = nextStoreDocNo(allStoreTxns, 'TOOL_ISSUE', financialYear);
    const existingSpares = parseMaintenanceSpares(issuingSpareFor.sparesJson);
    const unitRate = Number(matched.price || 0);
    const newSpare: MaintenanceSpareItem = {
      itemName: matched.itemName,
      itemCode: matched.itemCode || '',
      qty,
      uom: matched.uom || 'NOS',
      source: 'STORE_ISSUE',
      unitCost: unitRate,
      synced: true,
      syncedDocNo: docNo,
    };
    const mergedSpares = [...existingSpares, newSpare];
    const totalCost = computeSparesTotalCost(mergedSpares, items);
    const todayIso = todayIsoDate();
    const refDocNo = issuingSpareFor.logNo || 'MNT';
    const txnPayload = {
      txnType: 'TOOL_ISSUE',
      docNo,
      txnDate: todayIso,
      partyName: issuingSpareFor.machineName,
      prcNo: refDocNo,
      itemName: matched.itemName,
      itemCategory: matched.category || 'Maintenance Spares',
      uom: matched.uom || 'NOS',
      location: 'Main Store',
      rack: 'SPARES',
      heatBatchNo: '',
      qty,
      returnQty: 0,
      acceptedQty: qty,
      rejectedQty: 0,
      stockBefore: Number(matched.stockQty || 0),
      price: unitRate,
      returnable: false,
      finalStore: false,
      issuedTo: issuingSpareFor.assignedTo || currentMember?.displayName || 'Maintenance',
      status: 'ISSUED',
      remark: `Maintenance spare issued for ${issuingSpareFor.machineName} (${refDocNo})`,
    };
    await saveRecord(
      FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
      null,
      txnPayload,
      'Maintenance Store Issue',
      docNo
    );
    const updatedStoreTxns = [
      ...allStoreTxns,
      { id: `tmp_${docNo}`, ...txnPayload } as unknown as (typeof allStoreTxns)[number],
    ];
    await saveRecord(
      FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
      issuingSpareFor.id,
      {
        ...issuingSpareFor,
        sparesJson: serializeMaintenanceSpares(mergedSpares),
        spareCostTotal: totalCost,
      },
      'Machine Breakdown Spare',
      issuingSpareFor.logNo
    );
    await syncItemOperationalCounters({
      storeTxns: updatedStoreTxns,
      reconcileStockItemNames: [matched.itemName],
    });
    notify(
      `Issued ${qty} ${matched.uom || 'NOS'} of ${matched.itemName} (${docNo}) to ${issuingSpareFor.machineName} & deducted Store stock.`,
      'success'
    );
    setIssuingSpareFor(null);
    setSpareQty('1');
    setQuickSpareError(null);
  };

  const machines = useMemo(
    () => configMasters.filter((c) => c.masterType === 'MACHINE').sort((a, b) => a.name.localeCompare(b.name)),
    [configMasters]
  );
  const activities = useMemo(
    () =>
      configMasters
        .filter((c) => c.masterType === 'MAINTENANCE_ACTIVITY')
        .sort((a, b) => a.name.localeCompare(b.name)),
    [configMasters]
  );

  const maintPool = useMemo(
    () => (allMachineDowntime.length > 0 ? allMachineDowntime : machineDowntime),
    [allMachineDowntime, machineDowntime]
  );

  const breakdowns = useMemo(
    () => machineDowntime.filter((r) => effectiveRecordType(r) === 'BREAKDOWN'),
    [machineDowntime]
  );
  const pmPlans = useMemo(
    () => maintPool.filter((r) => effectiveRecordType(r) === 'PM_PLAN'),
    [maintPool]
  );

  const openBreakdowns = useMemo(() => breakdowns.filter((b) => b.status !== 'RESOLVED'), [breakdowns]);
  const completedBreakdowns = useMemo(() => breakdowns.filter((b) => b.status === 'RESOLVED'), [breakdowns]);

  const duePmRows = useMemo(
    () => computeAutoDuePmRows(machines, activities, maintPool, frequencyFilter),
    [machines, activities, maintPool, frequencyFilter]
  );
  const overduePmCount = useMemo(() => duePmRows.filter((r) => r.isOverdue).length, [duePmRows]);
  const dueTodayPmCount = useMemo(() => duePmRows.filter((r) => r.isDueToday).length, [duePmRows]);

  const plannedPmRecords = useMemo(
    () =>
      pmPlans.filter((r) => {
        const st = effectiveWorkflowStage(r);
        return (
          ['PLANNED', 'PLAN_REQUEST', 'HANDOVER', 'ACCEPTANCE'].includes(st) &&
          (frequencyFilter === 'All Frequency' || (r.frequency || '').toLowerCase() === frequencyFilter.toLowerCase())
        );
      }),
    [pmPlans, frequencyFilter]
  );
  const completedPmRecords = useMemo(
    () =>
      pmPlans.filter(
        (r) =>
          effectiveWorkflowStage(r) === 'COMPLETED' &&
          (frequencyFilter === 'All Frequency' || (r.frequency || '').toLowerCase() === frequencyFilter.toLowerCase())
      ),
    [pmPlans, frequencyFilter]
  );

  const planRequestRecords = useMemo(
    () => pmPlans.filter((r) => ['PLAN_REQUEST', 'PLANNED'].includes(effectiveWorkflowStage(r))),
    [pmPlans]
  );
  const handoverRecords = useMemo(
    () => pmPlans.filter((r) => effectiveWorkflowStage(r) === 'HANDOVER'),
    [pmPlans]
  );
  const acceptanceRecords = useMemo(
    () => pmPlans.filter((r) => effectiveWorkflowStage(r) === 'ACCEPTANCE'),
    [pmPlans]
  );

  const machineSummaries = useMemo(
    () => buildMachineReportSummaries(machines, activities, maintPool),
    [machines, activities, maintPool]
  );

  const fyShort = (financialYear || '2026-27').slice(-5);

  const saveMaintenanceDoc = async (payload: Omit<MachineDowntimeRecord, 'id'>, existingId: string | null) => {
    const isPm = payload.recordType === 'PM_PLAN';
    if (!isPm) {
      const check = validateBreakdownSave({
        record: { id: existingId || '', ...payload },
        existingRecords: maintPool,
        editingId: existingId,
      });
      if (!check.valid) {
        notify(check.errors[0], 'error');
        throw new Error(check.errors[0]);
      }
    } else {
      const existingRec = existingId ? maintPool.find((m) => m.id === existingId) || null : null;
      const nextStage = effectiveWorkflowStage({ id: existingId || '', ...payload });
      if (!existingRec && nextStage === 'DUE') {
        const pmCheck = validateManualPmPlan({
          machineName: payload.machineName,
          activityName: payload.activityName || '',
          frequency: payload.frequency || 'Monthly',
          lastMaintenanceDate: payload.lastMaintenanceDate || '',
          dueDate: payload.dueDate || '',
          existingRecords: maintPool,
          editingId: existingId,
        });
        if (!pmCheck.valid) {
          notify(pmCheck.errors[0], 'error');
          throw new Error(pmCheck.errors[0]);
        }
      } else if (existingRec) {
        const prevStage = effectiveWorkflowStage(existingRec);
        if (nextStage !== prevStage && (nextStage === 'HANDOVER' || nextStage === 'ACCEPTANCE' || nextStage === 'COMPLETED')) {
          const stageCheck = validatePmStageTransition(
            {
              ...existingRec,
              actionTaken: payload.actionTaken || existingRec.actionTaken,
              downtimeMinutes: payload.downtimeMinutes > 0 ? payload.downtimeMinutes : existingRec.downtimeMinutes,
            },
            nextStage
          );
          if (!stageCheck.valid) {
            notify(stageCheck.errors[0], 'error');
            throw new Error(stageCheck.errors[0]);
          }
        }
      }
    }

    const parsedSpares = parseMaintenanceSpares(payload.sparesJson);
    const spareCostTotal = parsedSpares.length > 0 ? computeSparesTotalCost(parsedSpares, items) : Number(payload.spareCostTotal || 0);
    const docNo = payload.logNo || nextMaintenanceDocNo(isPm ? 'PM' : 'BD', fyShort, maintPool);
    await saveRecord(
      FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
      existingId,
      { ...payload, logNo: docNo, spareCostTotal },
      isPm ? 'Maintenance Plan' : 'Machine Breakdown',
      docNo
    );
    if (isPm) {
      const nextRec = { ...payload, id: existingId || '', logNo: docNo } as MachineDowntimeRecord;
      if (effectiveWorkflowStage(nextRec) === 'COMPLETED' || payload.status === 'RESOLVED') {
        try {
          await syncGaugeMaintenancePlan({
            source: 'MAINTENANCE',
            maintenanceRecord: nextRec,
            allQcRecords,
            machineDowntime: maintPool,
            financialYear,
            actorName: currentMember?.displayName || 'GVPL Maintenance',
            saveRecord,
            notify,
          });
        } catch {
          // Keep primary PM completion successful if user lacks Quality write permission
        }
      }
    }
  };

  const syncSparesToStoreAndPurchase = async (rec: MachineDowntimeRecord, spares: MaintenanceSpareItem[]) => {
    const validSpares = spares.filter((s) => s.itemName.trim().length > 0 && Number(s.qty || 0) > 0);
    if (!validSpares.length) return;
    const spCheck = validateMaintenanceSparesBatch({
      spares: validSpares,
      items,
      canWriteStore,
      canWritePurchase,
      existingStoreTxns: allStoreTxns,
      existingPurchaseDocs: allPurchaseDocs,
      refDocNo: rec.logNo,
    });
    if (!spCheck.valid) {
      notify(spCheck.errors[0], 'error');
      throw new Error(spCheck.errors[0]);
    }

    const todayIso = todayIsoDate();
    const workingStoreTxns = [...allStoreTxns];
    const workingPurchaseDocs = [...allPurchaseDocs];
    const stockDeltas: Record<string, number> = {};
    const updatedSpares: MaintenanceSpareItem[] = validSpares.map((s) => ({ ...s }));
    let syncedChanges = 0;

    for (let idx = 0; idx < validSpares.length; idx++) {
      const sp = validSpares[idx];
      if (sp.synced || (sp.syncedDocNo && sp.syncedDocNo.trim().length > 0)) continue;
      const matched = items.find((i) => i.itemName.toLowerCase() === sp.itemName.trim().toLowerCase());
      const unitRate = Number(sp.unitCost || 0) > 0 ? Number(sp.unitCost || 0) : Number(matched?.price || 0);
      if (sp.source === 'STORE_ISSUE') {
        const docNo = nextStoreDocNo(workingStoreTxns, 'TOOL_ISSUE', financialYear);
        const txnPayload = {
          txnType: 'TOOL_ISSUE',
          docNo,
          txnDate: todayIso,
          partyName: rec.machineName,
          prcNo: rec.logNo,
          itemName: sp.itemName,
          itemCategory: matched?.category || 'Maintenance Spares',
          uom: sp.uom || matched?.uom || 'NOS',
          location: 'Main Store',
          rack: 'SPARES',
          heatBatchNo: '',
          qty: sp.qty,
          returnQty: 0,
          acceptedQty: sp.qty,
          rejectedQty: 0,
          stockBefore: matched?.stockQty || 0,
          price: unitRate,
          returnable: false,
          finalStore: false,
          issuedTo: rec.assignedTo || currentMember?.displayName || 'Maintenance',
          status: 'ISSUED',
          remark: `Maintenance spare issued for ${rec.machineName} (${rec.logNo})`,
        };
        await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          null,
          txnPayload,
          'Maintenance Store Issue',
          docNo
        );
        workingStoreTxns.push({ id: `tmp_${docNo}`, ...txnPayload } as unknown as (typeof workingStoreTxns)[number]);
        if (matched && sp.qty > 0) {
          stockDeltas[matched.itemName] = (stockDeltas[matched.itemName] || 0) - sp.qty;
        }
        updatedSpares[idx] = { ...sp, unitCost: unitRate, synced: true, syncedDocNo: docNo };
        syncedChanges++;
      } else if (sp.source === 'PURCHASE_INDENT') {
        const indNo = nextPurchaseDocNo(workingPurchaseDocs, 'INDENT', financialYear);
        const gst = Number(matched?.gstPercent ?? 18);
        const rate = Number(matched?.price ?? 0);
        const sub = rate * sp.qty;
        const uom = sp.uom || matched?.uom || 'NOS';
        const indPayload = {
          docType: 'INDENT' as const,
          docNo: indNo,
          docDate: todayIso,
          deliveryDate: todayIso,
          partyName: 'Maintenance Dept',
          refNo: rec.logNo,
          refDate: todayIso,
          itemName: sp.itemName,
          uom,
          orderQty: sp.qty,
          receiveQty: 0,
          pendingQty: sp.qty,
          rate,
          discount: 0,
          cgstPercent: gst / 2,
          sgstPercent: gst / 2,
          igstPercent: 0,
          subTotal: sub,
          netAmount: sub * (1 + gst / 100),
          status: 'PENDING',
          lineItemsText: serializePurchaseLineItems([
            {
              id: `mnt_${Date.now()}_${workingPurchaseDocs.length}`,
              itemCode: matched?.itemCode || '',
              itemName: sp.itemName,
              itemType: matched?.itemType || 'CONSUMABLE',
              materialGrade: matched?.materialGrade || '',
              hsnCode: matched?.hsnCode || '',
              uom,
              qty: sp.qty,
              receiveQty: 0,
              rate,
              discountPercent: 0,
              gstPercent: gst,
              deliveryDate: todayIso,
              shortClosed: false,
              remark: `Maintenance Spare for ${rec.machineName} (${rec.logNo})`,
            },
          ]),
          remark: `Maintenance Spare Requirement for ${rec.machineName} (${rec.logNo})`,
        };
        await saveRecord(
          FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
          null,
          indPayload,
          'Maintenance Purchase Indent',
          indNo
        );
        workingPurchaseDocs.push({ id: `tmp_${indNo}`, ...indPayload } as unknown as (typeof workingPurchaseDocs)[number]);
        updatedSpares[idx] = { ...sp, unitCost: unitRate, synced: true, syncedDocNo: indNo };
        syncedChanges++;
      } else {
        updatedSpares[idx] = { ...sp, unitCost: unitRate };
      }
    }

    if (syncedChanges > 0) {
      const totalCost = computeSparesTotalCost(updatedSpares, items);
      if (rec.id) {
        const { id: _ignoreId, ...restRec } = rec;
        await saveRecord(
          FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
          rec.id,
          {
            ...restRec,
            sparesJson: serializeMaintenanceSpares(updatedSpares),
            spareCostTotal: totalCost,
          },
          effectiveRecordType(rec) === 'PM_PLAN' ? 'Maintenance Plan' : 'Machine Breakdown',
          rec.logNo
        );
      }
    }

    const reconciledNames = Object.keys(stockDeltas);
    if (reconciledNames.length > 0 || workingPurchaseDocs.length !== allPurchaseDocs.length) {
      await syncItemOperationalCounters({
        storeTxns: workingStoreTxns,
        purchaseDocs: workingPurchaseDocs,
        reconcileStockItemNames: reconciledNames,
      });
    }
  };

  const handleBulkScheduleConfirm = async (
    scheduleDate: string,
    assignedTo: string,
    vendorName: string,
    remark: string
  ) => {
    if (!schedulingRows?.length) return;
    const schedCheck = validateSchedulePmRows({
      rows: schedulingRows,
      scheduleDate,
      existingRecords: maintPool,
    });
    if (!schedCheck.valid) {
      notify(schedCheck.errors[0], 'error');
      throw new Error(schedCheck.errors[0]);
    }
    const working = [...maintPool];
    let savedCount = 0;
    for (const row of schedulingRows) {
      const existing = row.existingRecordId
        ? maintPool.find((m) => m.id === row.existingRecordId) || null
        : null;
      const logNo = existing?.logNo || nextMaintenanceDocNo('PM', fyShort, working);
      const payload: Omit<MachineDowntimeRecord, 'id'> = {
        logNo,
        logDate: existing?.logDate || todayIsoDate(),
        machineName: row.machineName,
        department: existing?.department || 'Production',
        category: 'PREVENTIVE',
        startTime: existing?.startTime || '',
        endTime: existing?.endTime || '',
        downtimeMinutes: existing?.downtimeMinutes || 0,
        reportedBy: existing?.reportedBy || currentMember?.displayName || 'Maintenance',
        rootCause: existing?.rootCause || '',
        actionTaken: existing?.actionTaken || '',
        status: 'IN_REPAIR',
        recordType: 'PM_PLAN',
        prcNo: '',
        idleReason: '',
        activityName: row.activityName,
        frequency: row.frequency,
        lastMaintenanceDate: row.lastMaintenanceDate,
        dueDate: row.dueDate,
        scheduleDate,
        workflowStage: 'PLAN_REQUEST',
        assignedTo,
        vendorName,
        sparesJson: existing?.sparesJson || '',
        remark,
        linkedGaugeCode: existing?.linkedGaugeCode || '',
        memberUids: existing?.memberUids || [],
        createdBy: existing?.createdBy || currentMember?.uid || '',
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
        existing?.id || null,
        payload,
        'Schedule PM Plan',
        logNo
      );
      working.push({ id: existing?.id || logNo, ...payload });
      savedCount++;
    }
    setSelectedDueIds(new Set());
    notify(`Scheduled ${savedCount} PM plan(s) for ${scheduleDate} -> sent to Production Request`, 'success');
  };

  const seedStandardActivities = async () => {
    if (!rbac.canLoadMaintenanceDefaults) {
      notify('Access Denied: Only Workspace Administrators can load default Preventive Activities.', 'error');
      return;
    }
    const existingNames = new Set(activities.map((a) => a.name.trim().toLowerCase()));
    const presets = [
      { name: 'Lubrication Oil', freq: 'Daily', details: 'Check & top up spindle and guideway lubrication oil level' },
      { name: 'Machine Spindle', freq: 'Quarterly', details: 'Inspect spindle runout, bearing noise, drawbar clamping force' },
      { name: 'Hydraulic Pressure & Filter', freq: 'Monthly', details: 'Check hydraulic pressure, oil temp, and return filter' },
      { name: 'Electrical Panel & Earthing', freq: 'Half Yearly', details: 'Clean cabinet filters, tighten terminals, check earth continuity' },
      { name: 'Full Overhaul & Calibration', freq: 'Yearly', details: 'Geometric accuracy check, backlash calibration, safety interlocks' },
    ];
    let added = 0;
    for (let i = 0; i < presets.length; i++) {
      const p = presets[i];
      if (!existingNames.has(p.name.toLowerCase())) {
        await saveRecord(
          FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
          null,
          {
            masterType: 'MAINTENANCE_ACTIVITY',
            code: `ACT-${101 + i}`,
            name: p.name,
            subtitle: p.freq,
            category: p.freq,
            status: 'ACTIVE',
            numericA: 0,
            numericB: 0,
            numericC: 0,
            flagA: false,
            flagB: false,
            colorCode: '',
            refCode: '',
            details: p.details,
            entryType: '',
            calcType: '',
            calcOn: '',
            amountEffect: '',
            position: '',
            ledgerName: '',
            parentGroup: '',
            nature: '',
            effectIn: '',
            taxNames: '',
            expenseNames: '',
            symbol: '',
          },
          'Preventive Activity',
          p.name
        );
        added++;
      }
    }
    notify(added ? `Loaded ${added} GVPL standard Preventive Activities` : 'Standard activities already present', 'success');
  };

  const q = search.trim().toLowerCase();

  const filteredBreakdowns = useMemo(() => {
    const src = bdSubTab === 'OPEN' ? openBreakdowns : completedBreakdowns;
    if (!q) return src;
    return src.filter((r) =>
      [r.logNo, r.machineName, r.prcNo, r.idleReason, r.category, r.remark, r.assignedTo]
        .join(' ')
        .toLowerCase()
        .includes(q)
    );
  }, [bdSubTab, openBreakdowns, completedBreakdowns, q]);

  const filteredActivities = useMemo(() => {
    if (!q) return activities;
    return activities.filter((a) =>
      [a.name, a.code, a.category, a.subtitle, a.details, a.refCode].join(' ').toLowerCase().includes(q)
    );
  }, [activities, q]);

  const filteredDueRows = useMemo(() => {
    if (!q) return duePmRows;
    return duePmRows.filter((r) =>
      [r.machineName, r.machineCode, r.activityName, r.frequency, r.dueDate].join(' ').toLowerCase().includes(q)
    );
  }, [duePmRows, q]);

  const filteredPlanHistory = useMemo(() => {
    const src = planSubTab === 'PLANNED' ? plannedPmRecords : completedPmRecords;
    if (!q) return src;
    return src.filter((r) =>
      [r.logNo, r.machineName, r.activityName, r.frequency, r.scheduleDate, r.assignedTo]
        .join(' ')
        .toLowerCase()
        .includes(q)
    );
  }, [planSubTab, plannedPmRecords, completedPmRecords, q]);

  const filteredProdReq = useMemo(() => {
    const src =
      prodReqSubTab === 'PLAN_REQUEST'
        ? planRequestRecords
        : prodReqSubTab === 'HANDOVER'
          ? handoverRecords
          : acceptanceRecords;
    if (!q) return src;
    return src.filter((r) =>
      [r.logNo, r.machineName, r.activityName, r.frequency, r.scheduleDate, r.assignedTo]
        .join(' ')
        .toLowerCase()
        .includes(q)
    );
  }, [prodReqSubTab, planRequestRecords, handoverRecords, acceptanceRecords, q]);

  const toggleSelectAllDue = () => {
    if (selectedDueIds.size === filteredDueRows.length && filteredDueRows.length > 0) {
      setSelectedDueIds(new Set());
    } else {
      setSelectedDueIds(new Set(filteredDueRows.map((r) => r.id)));
    }
  };

  const toggleDueRow = (id: string) => {
    setSelectedDueIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const reportDataset = useMemo(() => {
    if (reportSubTab === 'MACHINE') {
      return {
        title: 'Machine Report',
        headers: ['#', 'Code', 'Machine', 'Process', 'PM Req', 'Open BD', 'Total BD', 'Downtime (m)', 'PM Done', 'PM Due', 'Next Due'],
        rows: machineSummaries.map((m, i) => [
          String(i + 1),
          m.machineCode,
          m.machineName,
          m.processStage,
          m.pmRequired ? 'Yes' : 'No',
          String(m.openBreakdowns),
          String(m.totalBreakdowns),
          String(m.totalDowntimeMinutes),
          String(m.completedPmCount),
          String(m.duePmCount),
          m.nextDueDate,
        ]),
      };
    }
    if (reportSubTab === 'LOG_BOOK') {
      return {
        title: 'Maintenance Log Book',
        headers: ['#', 'Ref No', 'Type', 'Date', 'Machine', 'Activity / Reason', 'Downtime (m)', 'Technician', 'Status'],
        rows: machineDowntime.map((r, i) => {
          const isPm = effectiveRecordType(r) === 'PM_PLAN';
          return [
            String(i + 1),
            r.logNo,
            isPm ? 'PM' : 'Breakdown',
            r.logDate,
            r.machineName,
            isPm ? r.activityName || '-' : r.idleReason || r.category,
            String(r.downtimeMinutes || 0),
            r.assignedTo || r.reportedBy || '-',
            isPm ? effectiveWorkflowStage(r) : r.status,
          ];
        }),
      };
    }
    return {
      title: 'Breakdown Maintenance Register',
      headers: ['#', 'Ref No', 'Breakdown Time', 'End Time', 'PRC No.', 'Machine', 'Idle Reason', 'Downtime (m)', 'Action Taken', 'Status'],
      rows: breakdowns.map((r, i) => [
        String(i + 1),
        r.logNo,
        r.startTime || r.logDate,
        r.endTime || '-',
        r.prcNo || '-',
        r.machineName,
        r.idleReason || r.category,
        String(r.downtimeMinutes || 0),
        r.actionTaken || r.remark || '-',
        r.status,
      ]),
    };
  }, [reportSubTab, machineSummaries, machineDowntime, breakdowns]);

  return (
    <div className="space-y-4">
      {/* Live KPI Row */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <KpiCard
          title="Open Breakdowns"
          value={openBreakdowns.length}
          subtitle={`${openBreakdowns.reduce((s, r) => s + (r.downtimeMinutes || 0), 0)} min downtime logged`}
          icon={<AlertTriangle className="w-4 h-4" />}
          onClick={() => {
            setActiveTab('BREAKDOWN');
            setBdSubTab('OPEN');
          }}
        />
        <KpiCard
          title="Due Preventive PM"
          value={duePmRows.length}
          subtitle={`${overduePmCount} overdue • ${dueTodayPmCount} due today`}
          icon={<CalendarClock className="w-4 h-4" />}
          onClick={() => {
            setActiveTab('PLAN');
            setPlanSubTab('DUE');
          }}
        />
        <KpiCard
          title="Production Requests"
          value={planRequestRecords.length + handoverRecords.length + acceptanceRecords.length}
          subtitle={`${planRequestRecords.length} plan • ${handoverRecords.length} handover • ${acceptanceRecords.length} accept`}
          icon={<ClipboardCheck className="w-4 h-4" />}
          onClick={() => setActiveTab('PROD_REQUEST')}
        />
        <KpiCard
          title="PM-Enabled Machines"
          value={`${machines.filter((m) => m.flagA).length} / ${machines.length}`}
          subtitle={`${activities.length} preventive activities active`}
          icon={<Wrench className="w-4 h-4" />}
          onClick={() => setActiveTab('ACTIVITIES')}
        />
      </div>

      {/* Top 5-Module Navigation Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-2.5">
        <div className="flex flex-wrap gap-1.5">
          {(
            [
              { id: 'BREAKDOWN', label: 'Machine Breakdown' },
              { id: 'ACTIVITIES', label: 'Preventive Activities' },
              { id: 'PLAN', label: 'Maintenance Plan' },
              { id: 'PROD_REQUEST', label: 'Production Request' },
              { id: 'REPORTS', label: 'Reports & Printouts' },
              { id: 'OEE', label: 'Machine OEE %' },
            ] as { id: MaintTab; label: string }[]
          ).map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => {
                setActiveTab(tab.id);
                setSelectedDueIds(new Set());
              }}
              className={`px-3.5 py-2 rounded-md text-xs font-semibold transition ${
                activeTab === tab.id
                  ? 'bg-[var(--gvpl-accent)] text-white shadow-sm'
                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="relative min-w-[220px] flex-1 max-w-xs">
          <Search className="w-3.5 h-3.5 absolute left-3 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)]" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search machine, activity, PRC, reason..."
            className="w-full pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
          />
        </div>
      </div>

      {/* ==================== 1. MACHINE BREAKDOWN ==================== */}
      {activeTab === 'BREAKDOWN' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setBdSubTab('OPEN')}
                className={`px-3 py-1.5 rounded-md text-xs font-semibold border ${
                  bdSubTab === 'OPEN'
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                    : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                }`}
              >
                Maintenance ({openBreakdowns.length})
              </button>
              <button
                type="button"
                onClick={() => setBdSubTab('COMPLETED')}
                className={`px-3 py-1.5 rounded-md text-xs font-semibold border ${
                  bdSubTab === 'COMPLETED'
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                    : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                }`}
              >
                Completed ({completedBreakdowns.length})
              </button>
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() =>
                  exportRowsToCsv(
                    'gvpl_machine_breakdown',
                    ['#', 'Ref No', 'Breakdown Time', 'End Time', 'PRC No.', 'Machine', 'Idle Reason', 'Downtime (m)', 'Remark'],
                    filteredBreakdowns.map((r, i) => [
                      i + 1,
                      r.logNo,
                      r.startTime,
                      r.endTime,
                      r.prcNo || '-',
                      r.machineName,
                      r.idleReason || r.category,
                      r.downtimeMinutes || 0,
                      r.remark || '',
                    ])
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-medium border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-card)]"
              >
                <Download className="w-3.5 h-3.5" /> CSV
              </button>
              {canWrite && (
                <button
                  type="button"
                  onClick={() => {
                    setEditingBd(null);
                    setShowBdModal(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-95"
                >
                  <Plus className="w-3.5 h-3.5" /> Add Machine Breakdown
                </button>
              )}
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)]/60 text-[var(--gvpl-text-sec)] border-b border-[var(--gvpl-border)]">
                <tr>
                  <th className="px-3 py-2.5 text-left">Action</th>
                  <th className="px-3 py-2.5 text-left">#</th>
                  <th className="px-3 py-2.5 text-left">Breakdown Time</th>
                  <th className="px-3 py-2.5 text-left">End Time</th>
                  <th className="px-3 py-2.5 text-left">PRC No.</th>
                  <th className="px-3 py-2.5 text-left">Machine</th>
                  <th className="px-3 py-2.5 text-left">Idle Reason</th>
                  <th className="px-3 py-2.5 text-right">Downtime</th>
                  <th className="px-3 py-2.5 text-left">Remark</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {filteredBreakdowns.length === 0 ? (
                  <tr>
                    <td colSpan={9} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                      No breakdown records in this tab.
                    </td>
                  </tr>
                ) : (
                  filteredBreakdowns.map((rec, idx) => {
                    const sparesCount = parseMaintenanceSpares(rec.sparesJson).length;
                    return (
                      <tr key={rec.id} className="hover:bg-[var(--gvpl-header)]/40">
                        <td className="px-3 py-2">
                          <AdaptiveRowActions
                            actions={[
                              {
                                id: 'complete-bd',
                                label: 'Complete & Log Spares',
                                shortLabel: 'Complete',
                                icon: <CheckCircle2 className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white hover:bg-emerald-700',
                                hidden: !(rec.status !== 'RESOLVED' && canModify),
                                onClick: () => setResolvingBd(rec),
                              },
                              {
                                id: 'reverse-bd',
                                label: 'Reverse Stage (Reopen Breakdown)',
                                shortLabel: 'Reverse Stage',
                                icon: <RotateCcw className="w-3 h-3" />,
                                group: 'reverse',
                                tone: 'warning',
                                hidden: !(canModify && rec.status === 'RESOLVED'),
                                onClick: () =>
                                  void reverseWorkflowRecord(
                                    FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
                                    rec.id,
                                    'Machine Breakdown',
                                    rec.logNo || rec.machineName
                                  ),
                              },
                              {
                                id: 'spare-bd',
                                label: 'Issue Spare from Store (Auto-Deduct Stock)',
                                shortLabel: 'Spare',
                                icon: <Package className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-500/15 text-indigo-600 hover:bg-indigo-500/25',
                                hidden: !canModify,
                                onClick: () => {
                                  setIssuingSpareFor(rec);
                                  setSpareItemName(items[0]?.itemName || '');
                                  setSpareQty('1');
                                },
                              },
                              {
                                id: 'edit-bd',
                                label: 'Edit Breakdown',
                                icon: <Edit2 className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                                hidden: !canModify,
                                onClick: () => {
                                  setEditingBd(rec);
                                  setShowBdModal(true);
                                },
                              },
                              {
                                id: 'print-bd',
                                label: 'Print Official Breakdown Slip',
                                icon: <Printer className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-blue-500/15 text-blue-600 hover:bg-blue-500/25',
                                onClick: () => openOfficialBreakdownSlipPrint(rec, companyInfo),
                              },
                              {
                                id: 'del-bd',
                                label: 'Delete Breakdown',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded bg-rose-500/15 text-rose-600 hover:bg-rose-500/25',
                                hidden: !canDelete,
                                onClick: () =>
                                  deleteRecord(FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME, rec.id, 'Machine Breakdown', rec.logNo),
                              },
                            ]}
                          />
                        </td>
                        <td className="px-3 py-2 font-mono">{idx + 1}</td>
                        <td className="px-3 py-2 font-mono whitespace-nowrap">{rec.startTime || rec.logDate}</td>
                        <td className="px-3 py-2 font-mono whitespace-nowrap">{rec.endTime || '-'}</td>
                        <td className="px-3 py-2 font-mono">{rec.prcNo || '-'}</td>
                        <td className="px-3 py-2 font-semibold">{rec.machineName}</td>
                        <td className="px-3 py-2">{rec.idleReason || rec.category}</td>
                        <td className="px-3 py-2 text-right font-mono">{rec.downtimeMinutes ? `${rec.downtimeMinutes} min` : '-'}</td>
                        <td className="px-3 py-2 max-w-[220px] truncate">
                          {rec.actionTaken || rec.remark || '-'}
                          {sparesCount > 0 && (
                            <span className="ml-1.5 text-[10px] font-semibold text-[var(--gvpl-accent)]">
                              [{sparesCount} spare{sparesCount > 1 ? 's' : ''}
                              {Number(rec.spareCostTotal || 0) > 0
                                ? ` • INR ${Number(rec.spareCostTotal).toLocaleString('en-IN', { maximumFractionDigits: 0 })}`
                                : ''}
                              ]
                            </span>
                          )}
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* ==================== 2. PREVENTIVE ACTIVITIES ==================== */}
      {activeTab === 'ACTIVITIES' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div>
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Machine Activities</h3>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Master checklists & recurring frequencies applied automatically to PM-enabled Machineries
              </p>
            </div>
            <div className="flex items-center gap-2">
              {rbac.canLoadMaintenanceDefaults && showSampleAndDefaultLoaders && activities.length === 0 && (
                <button
                  type="button"
                  onClick={seedStandardActivities}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)]"
                >
                  <RefreshCw className="w-3.5 h-3.5" /> Load Standard GVPL Activities
                </button>
              )}
              {canWrite && (
                <button
                  type="button"
                  onClick={() => {
                    setEditingAct(null);
                    setShowActModal(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
                >
                  <Plus className="w-3.5 h-3.5" /> Add Activities
                </button>
              )}
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)]/60 text-[var(--gvpl-text-sec)] border-b border-[var(--gvpl-border)]">
                <tr>
                  <th className="px-3 py-2.5 text-left w-28">Action</th>
                  <th className="px-3 py-2.5 text-left w-12">#</th>
                  <th className="px-3 py-2.5 text-left">Activities</th>
                  <th className="px-3 py-2.5 text-left">Frequency</th>
                  <th className="px-3 py-2.5 text-left">Default Spare</th>
                  <th className="px-3 py-2.5 text-left">Checklist Notes</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {filteredActivities.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                      No preventive activities defined yet. Click "+ Add Activities" or "Load Standard GVPL Activities".
                    </td>
                  </tr>
                ) : (
                  filteredActivities.map((act, idx) => (
                    <tr key={act.id} className="hover:bg-[var(--gvpl-header)]/40">
                      <td className="px-3 py-2">
                        <AdaptiveRowActions
                          actions={[
                            {
                              id: 'edit-act',
                              label: 'Edit Activity',
                              icon: <Edit2 className="w-3.5 h-3.5" />,
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                              hidden: !canModify,
                              onClick: () => {
                                setEditingAct(act);
                                setShowActModal(true);
                              },
                            },
                            {
                              id: 'del-act',
                              label: 'Delete Activity',
                              icon: <Trash2 className="w-3.5 h-3.5" />,
                              group: 'delete',
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-rose-500/15 text-rose-600 hover:bg-rose-500/25',
                              hidden: !canDelete,
                              onClick: () =>
                                deleteRecord(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, act.id, 'Preventive Activity', act.name),
                            },
                          ]}
                        />
                      </td>
                      <td className="px-3 py-2 font-mono">{idx + 1}</td>
                      <td className="px-3 py-2 font-semibold">{act.name}</td>
                      <td className="px-3 py-2">
                        <div className="flex flex-wrap gap-1">
                          {parseActivityFrequencies(act).map((f) => (
                            <StatusBadge key={f} label={f} />
                          ))}
                        </div>
                      </td>
                      <td className="px-3 py-2">{act.refCode || '-'}</td>
                      <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">{act.details || '-'}</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* ==================== 3. MAINTENANCE PLAN ==================== */}
      {activeTab === 'PLAN' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div className="flex flex-wrap items-center gap-2">
              {(
                [
                  { id: 'DUE', label: `Due Maintenance (${duePmRows.length})` },
                  { id: 'PLANNED', label: `Planned (${plannedPmRecords.length})` },
                  { id: 'COMPLETED', label: `Completed (${completedPmRecords.length})` },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => {
                    setPlanSubTab(t.id);
                    setSelectedDueIds(new Set());
                  }}
                  className={`px-3 py-1.5 rounded-md text-xs font-semibold border ${
                    planSubTab === t.id
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {planSubTab === 'DUE' && selectedDueIds.size > 0 && canWrite && (
                <button
                  type="button"
                  onClick={() => {
                    const chosen = filteredDueRows.filter((r) => selectedDueIds.has(r.id));
                    if (chosen.length) setSchedulingRows(chosen);
                  }}
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md text-xs font-semibold bg-blue-600 text-white hover:bg-blue-700"
                >
                  <CalendarClock className="w-3.5 h-3.5" /> Bulk Schedule ({selectedDueIds.size})
                </button>
              )}

              <select
                value={frequencyFilter}
                onChange={(e) => {
                  setFrequencyFilter(e.target.value);
                  setSelectedDueIds(new Set());
                }}
                className="px-3 py-1.5 rounded-md text-xs font-medium border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
              >
                <option value="All Frequency">All Frequency</option>
                {MAINTENANCE_FREQUENCIES.map((f) => (
                  <option key={f} value={f}>
                    {f}
                  </option>
                ))}
              </select>

              {canWrite && (
                <button
                  type="button"
                  onClick={() => setShowManualPlan(true)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
                >
                  <Plus className="w-3.5 h-3.5" /> Add Plan
                </button>
              )}
            </div>
          </div>

          {planSubTab === 'DUE' ? (
            <div className="overflow-x-auto">
              <table className="w-full text-xs">
                <thead className="bg-[var(--gvpl-header)]/60 text-[var(--gvpl-text-sec)] border-b border-[var(--gvpl-border)]">
                  <tr>
                    <th className="px-3 py-2.5 text-center w-10">
                      <input
                        type="checkbox"
                        checked={filteredDueRows.length > 0 && selectedDueIds.size === filteredDueRows.length}
                        onChange={toggleSelectAllDue}
                        aria-label="Select all due rows"
                      />
                    </th>
                    <th className="px-3 py-2.5 text-left">Action</th>
                    <th className="px-3 py-2.5 text-left">#</th>
                    <th className="px-3 py-2.5 text-left">Machine</th>
                    <th className="px-3 py-2.5 text-left">Activity</th>
                    <th className="px-3 py-2.5 text-left">Frequency</th>
                    <th className="px-3 py-2.5 text-left">Last Maintenance Date</th>
                    <th className="px-3 py-2.5 text-left">Due Date</th>
                    <th className="px-3 py-2.5 text-left">Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {filteredDueRows.length === 0 ? (
                    <tr>
                      <td colSpan={9} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                        No due preventive maintenance items match this filter.
                      </td>
                    </tr>
                  ) : (
                    filteredDueRows.map((row, idx) => (
                      <tr key={row.id} className="hover:bg-[var(--gvpl-header)]/40">
                        <td className="px-3 py-2 text-center">
                          <input
                            type="checkbox"
                            checked={selectedDueIds.has(row.id)}
                            onChange={() => toggleDueRow(row.id)}
                            aria-label={`Select ${row.machineName} ${row.activityName}`}
                          />
                        </td>
                        <td className="px-3 py-2">
                          {canWrite && (
                            <button
                              type="button"
                              onClick={() => setSchedulingRows([row])}
                              className="px-2.5 py-1 rounded text-[11px] font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-95"
                            >
                              Schedule
                            </button>
                          )}
                        </td>
                        <td className="px-3 py-2 font-mono">{idx + 1}</td>
                        <td className="px-3 py-2 font-semibold">
                          {row.machineName}
                          {row.machineCode && <span className="ml-1 text-[var(--gvpl-text-meta)] font-mono">({row.machineCode})</span>}
                        </td>
                        <td className="px-3 py-2">{row.activityName}</td>
                        <td className="px-3 py-2">{row.frequency}</td>
                        <td className="px-3 py-2 font-mono">{row.lastMaintenanceDate}</td>
                        <td className={`px-3 py-2 font-mono font-bold ${row.isOverdue ? 'text-rose-600' : row.isDueToday ? 'text-amber-600' : ''}`}>
                          {row.dueDate}
                        </td>
                        <td className="px-3 py-2">
                          <StatusBadge
                            label={row.isOverdue ? 'OVERDUE' : row.isDueToday ? 'DUE TODAY' : 'UPCOMING'}
                            className={
                              row.isOverdue
                                ? 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
                                : row.isDueToday
                                  ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300'
                                  : undefined
                            }
                          />
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-xs">
                <thead className="bg-[var(--gvpl-header)]/60 text-[var(--gvpl-text-sec)] border-b border-[var(--gvpl-border)]">
                  <tr>
                    <th className="px-3 py-2.5 text-left">Action</th>
                    <th className="px-3 py-2.5 text-left">#</th>
                    <th className="px-3 py-2.5 text-left">Ref No</th>
                    <th className="px-3 py-2.5 text-left">Machine</th>
                    <th className="px-3 py-2.5 text-left">Activity</th>
                    <th className="px-3 py-2.5 text-left">Frequency</th>
                    <th className="px-3 py-2.5 text-left">Last Maint. Date</th>
                    <th className="px-3 py-2.5 text-left">Due Date</th>
                    <th className="px-3 py-2.5 text-left">Schedule Date</th>
                    <th className="px-3 py-2.5 text-left">Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {filteredPlanHistory.length === 0 ? (
                    <tr>
                      <td colSpan={10} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                        No records in this tab.
                      </td>
                    </tr>
                  ) : (
                    filteredPlanHistory.map((rec, idx) => {
                      const st = effectiveWorkflowStage(rec);
                      return (
                        <tr key={rec.id} className="hover:bg-[var(--gvpl-header)]/40">
                          <td className="px-3 py-2">
                            <AdaptiveRowActions
                              actions={[
                                {
                                  id: 'print-pm',
                                  label: 'Print PM Work Sheet',
                                  icon: <Printer className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded bg-blue-500/15 text-blue-600 hover:bg-blue-500/25',
                                  onClick: () => openOfficialBreakdownSlipPrint(rec, companyInfo),
                                },
                                {
                                  id: 'prod-req-pm',
                                  label: 'Open in Production Request',
                                  shortLabel: 'Production Request',
                                  inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)]',
                                  hidden: st === 'COMPLETED',
                                  onClick: () => {
                                    setActiveTab('PROD_REQUEST');
                                    setProdReqSubTab(st === 'HANDOVER' ? 'HANDOVER' : st === 'ACCEPTANCE' ? 'ACCEPTANCE' : 'PLAN_REQUEST');
                                  },
                                },
                              ]}
                            />
                          </td>
                          <td className="px-3 py-2 font-mono">{idx + 1}</td>
                          <td className="px-3 py-2 font-mono">{rec.logNo}</td>
                          <td className="px-3 py-2 font-semibold">{rec.machineName}</td>
                          <td className="px-3 py-2">{rec.activityName}</td>
                          <td className="px-3 py-2">{rec.frequency}</td>
                          <td className="px-3 py-2 font-mono">{rec.lastMaintenanceDate || '-'}</td>
                          <td className="px-3 py-2 font-mono">{rec.dueDate || '-'}</td>
                          <td className="px-3 py-2 font-mono">{rec.scheduleDate || '-'}</td>
                          <td className="px-3 py-2">
                            <StatusBadge label={st} />
                          </td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* ==================== 4. PRODUCTION REQUEST (3-STAGE HANDOVER) ==================== */}
      {activeTab === 'PROD_REQUEST' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div className="flex flex-wrap items-center gap-2">
              {(
                [
                  { id: 'PLAN_REQUEST', label: `Plan Request (${planRequestRecords.length})` },
                  { id: 'HANDOVER', label: `Handover Request (${handoverRecords.length})` },
                  { id: 'ACCEPTANCE', label: `Acceptance (${acceptanceRecords.length})` },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setProdReqSubTab(t.id)}
                  className={`px-3 py-1.5 rounded-md text-xs font-semibold border ${
                    prodReqSubTab === t.id
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>
            <span className="text-xs text-[var(--gvpl-text-sec)]">
              Shop-floor loop: Plan Request -&gt; Handover Machine -&gt; Complete PM -&gt; Production Acceptance
            </span>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)]/60 text-[var(--gvpl-text-sec)] border-b border-[var(--gvpl-border)]">
                <tr>
                  <th className="px-3 py-2.5 text-left">Action</th>
                  <th className="px-3 py-2.5 text-left">#</th>
                  <th className="px-3 py-2.5 text-left">Machine</th>
                  <th className="px-3 py-2.5 text-left">Activity</th>
                  <th className="px-3 py-2.5 text-left">Frequency</th>
                  <th className="px-3 py-2.5 text-left">Last Maintenance Date</th>
                  {prodReqSubTab !== 'ACCEPTANCE' && <th className="px-3 py-2.5 text-left">Due Date</th>}
                  {prodReqSubTab !== 'ACCEPTANCE' && <th className="px-3 py-2.5 text-left">Schedule Date</th>}
                  <th className="px-3 py-2.5 text-left">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {filteredProdReq.length === 0 ? (
                  <tr>
                    <td colSpan={prodReqSubTab === 'ACCEPTANCE' ? 7 : 9} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                      No pending items in this handover stage.
                    </td>
                  </tr>
                ) : (
                  filteredProdReq.map((rec, idx) => (
                    <tr key={rec.id} className="hover:bg-[var(--gvpl-header)]/40">
                      <td className="px-3 py-2">
                        <AdaptiveRowActions
                          actions={[
                            {
                              id: 'approve-handover',
                              label: 'Approve & Handover',
                              shortLabel: 'Approve & Handover',
                              inlineClassName: 'px-2.5 py-1 rounded text-[11px] font-semibold bg-blue-600 text-white hover:bg-blue-700',
                              hidden: !(canModify && prodReqSubTab === 'PLAN_REQUEST'),
                              onClick: () =>
                                void saveMaintenanceDoc(
                                  {
                                    ...rec,
                                    workflowStage: 'HANDOVER',
                                    status: 'IN_REPAIR',
                                    startTime: rec.startTime || nowDisplayDateTime(),
                                  },
                                  rec.id
                                ).catch(() => {}),
                            },
                            {
                              id: 'complete-handover',
                              label: 'Complete Work & Spares',
                              shortLabel: 'Complete Work & Spares',
                              inlineClassName: 'px-2.5 py-1 rounded text-[11px] font-semibold bg-amber-600 text-white hover:bg-amber-700',
                              hidden: !(canModify && prodReqSubTab === 'HANDOVER'),
                              onClick: () => setHandoverTarget(rec),
                            },
                            {
                              id: 'accept-close',
                              label: 'Accept Machine & Close',
                              shortLabel: 'Accept Machine & Close',
                              inlineClassName: 'px-2.5 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white hover:bg-emerald-700',
                              hidden: !(canModify && prodReqSubTab === 'ACCEPTANCE'),
                              onClick: () => {
                                const doneDmy = todayDmy();
                                const nextDue = computeNextDueDate(doneDmy, rec.frequency || 'Monthly');
                                void saveMaintenanceDoc(
                                  {
                                    ...rec,
                                    workflowStage: 'COMPLETED',
                                    status: 'RESOLVED',
                                    lastMaintenanceDate: doneDmy,
                                    dueDate: nextDue,
                                  },
                                  rec.id
                                ).catch(() => {});
                              },
                            },
                            {
                              id: 'print-ws',
                              label: 'Print Work Sheet',
                              icon: <Printer className="w-3.5 h-3.5" />,
                              iconOnlyInline: true,
                              inlineClassName: 'p-1.5 rounded bg-slate-500/15 text-[var(--gvpl-text-sec)]',
                              onClick: () => openOfficialBreakdownSlipPrint(rec, companyInfo),
                            },
                          ]}
                        />
                      </td>
                      <td className="px-3 py-2 font-mono">{idx + 1}</td>
                      <td className="px-3 py-2 font-semibold">{rec.machineName}</td>
                      <td className="px-3 py-2">{rec.activityName}</td>
                      <td className="px-3 py-2">{rec.frequency}</td>
                      <td className="px-3 py-2 font-mono">{rec.lastMaintenanceDate || '-'}</td>
                      {prodReqSubTab !== 'ACCEPTANCE' && <td className="px-3 py-2 font-mono">{rec.dueDate || '-'}</td>}
                      {prodReqSubTab !== 'ACCEPTANCE' && <td className="px-3 py-2 font-mono font-semibold text-[var(--gvpl-accent)]">{rec.scheduleDate || '-'}</td>}
                      <td className="px-3 py-2">
                        <StatusBadge
                          label={
                            prodReqSubTab === 'PLAN_REQUEST'
                              ? 'PENDING'
                              : prodReqSubTab === 'HANDOVER'
                                ? 'IN_PROGRESS'
                                : 'READY'
                          }
                        />
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* ==================== 5. MAINTENANCE REPORTS & PRINTOUTS ==================== */}
      {activeTab === 'REPORTS' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div className="flex flex-wrap items-center gap-2">
              {(
                [
                  { id: 'MACHINE', label: 'Machine Report' },
                  { id: 'LOG_BOOK', label: 'Maintenance Log Book' },
                  { id: 'BREAKDOWN_REG', label: 'Breakdown Maintenance Register' },
                ] as const
              ).map((r) => (
                <button
                  key={r.id}
                  type="button"
                  onClick={() => setReportSubTab(r.id)}
                  className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border ${
                    reportSubTab === r.id
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                  }`}
                >
                  <FileBarChart2 className="w-3.5 h-3.5" /> {r.label}
                </button>
              ))}
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() =>
                  exportRowsToCsv(
                    `gvpl_${reportDataset.title.toLowerCase().replace(/\s+/g, '_')}`,
                    reportDataset.headers,
                    reportDataset.rows
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)]"
              >
                <Download className="w-3.5 h-3.5" /> Export CSV
              </button>
              <button
                type="button"
                onClick={() =>
                  openOfficialMaintenancePrint(
                    reportDataset.title,
                    `FY ${financialYear} • Ghanshyam Valves Pvt. Ltd.`,
                    reportDataset.headers,
                    reportDataset.rows,
                    companyInfo
                  )
                }
                className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Printer className="w-3.5 h-3.5" /> Official GVPL Print / PDF
              </button>
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)]/60 text-[var(--gvpl-text-sec)] border-b border-[var(--gvpl-border)]">
                <tr>
                  {reportDataset.headers.map((h) => (
                    <th key={h} className="px-3 py-2.5 text-left whitespace-nowrap">
                      {h}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {reportDataset.rows.length === 0 ? (
                  <tr>
                    <td colSpan={reportDataset.headers.length} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                      No entries found for this report.
                    </td>
                  </tr>
                ) : (
                  reportDataset.rows.map((cols, rIdx) => (
                    <tr key={rIdx} className="hover:bg-[var(--gvpl-header)]/40">
                      {cols.map((val, cIdx) => (
                        <td key={cIdx} className={`px-3 py-2 ${cIdx === 0 ? 'font-mono' : ''}`}>
                          {val}
                        </td>
                      ))}
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* ==================== 6. MACHINE OEE % ANALYTICS ==================== */}
      {activeTab === 'OEE' && (() => {
        const qLow = search.trim().toLowerCase();
        const filteredOee = oeeRows.filter(
          (r) => !qLow || r.machineName.toLowerCase().includes(qLow) || r.department.toLowerCase().includes(qLow)
        );
        const avgOee = oeeRows.length > 0 ? oeeRows.reduce((s, r) => s + r.oeePct, 0) / oeeRows.length : 0;
        const totalDown = oeeRows.reduce((s, r) => s + r.downtimeMin, 0);
        const totalSpares = oeeRows.reduce((s, r) => s + r.spareCostTotal, 0);
        const totalBds = oeeRows.reduce((s, r) => s + r.breakdownCount, 0);
        return (
          <div className="space-y-4">
            <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
              <KpiCard
                title="Plant Avg OEE %"
                value={`${avgOee.toFixed(1)}%`}
                subtitle={`${oeeRows.length} machines monitored`}
                icon={<Activity className="w-4 h-4" />}
              />
              <KpiCard
                title="Total Downtime"
                value={`${totalDown} min`}
                subtitle={`${totalBds} breakdowns recorded`}
                icon={<AlertTriangle className="w-4 h-4" />}
              />
              <KpiCard
                title="Spare Parts Cost"
                value={`INR ${totalSpares.toLocaleString('en-IN', { maximumFractionDigits: 0 })}`}
                subtitle="Auto-deducted from Store"
                icon={<Package className="w-4 h-4" />}
              />
              <KpiCard
                title="World-Class Target"
                value="85.0%"
                subtitle="Availability x Perf x Quality"
                icon={<FileBarChart2 className="w-4 h-4" />}
              />
            </div>

            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
              <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
                <div>
                  <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Machine-Wise OEE % Scorecard</h3>
                  <p className="text-xs text-[var(--gvpl-text-sec)]">
                    Computed from 26-day shift plan (12,480 min), Machine Breakdowns, Process Logs, and Store Spares
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() =>
                    exportRowsToCsv(
                      'gvpl_machine_oee_analytics',
                      ['Machine', 'Department', 'Availability %', 'Performance %', 'Quality %', 'OEE %', 'Downtime Min', 'Breakdowns', 'Produced', 'Rejected', 'Spare Cost INR'],
                      filteredOee.map((r) => [
                        r.machineName,
                        r.department,
                        r.availabilityPct.toFixed(1),
                        r.performancePct.toFixed(1),
                        r.qualityPct.toFixed(1),
                        r.oeePct.toFixed(1),
                        r.downtimeMin,
                        r.breakdownCount,
                        r.producedQty,
                        r.rejectedQty,
                        r.spareCostTotal.toFixed(2),
                      ])
                    )
                  }
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)]"
                >
                  <Download className="w-3.5 h-3.5" /> Export OEE CSV
                </button>
              </div>

              <div className="overflow-x-auto">
                <table className="w-full text-xs">
                  <thead className="bg-[var(--gvpl-header)]/60 text-[var(--gvpl-text-sec)] border-b border-[var(--gvpl-border)]">
                    <tr>
                      <th className="px-3 py-2.5 text-left">Machine</th>
                      <th className="px-3 py-2.5 text-left">Dept</th>
                      <th className="px-3 py-2.5 text-right">Availability</th>
                      <th className="px-3 py-2.5 text-right">Performance</th>
                      <th className="px-3 py-2.5 text-right">Quality</th>
                      <th className="px-3 py-2.5 text-center">OEE %</th>
                      <th className="px-3 py-2.5 text-right">Downtime / BDs</th>
                      <th className="px-3 py-2.5 text-right">Prod / Rej</th>
                      <th className="px-3 py-2.5 text-right">Spare Cost</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[var(--gvpl-border)]">
                    {filteredOee.length === 0 ? (
                      <tr>
                        <td colSpan={9} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                          No machines found. Add machines in Configuration or log shop-floor production.
                        </td>
                      </tr>
                    ) : (
                      filteredOee.map((r) => (
                        <tr key={r.machineName} className="hover:bg-[var(--gvpl-header)]/40">
                          <td className="px-3 py-2 font-semibold">{r.machineName}</td>
                          <td className="px-3 py-2">{r.department}</td>
                          <td className="px-3 py-2 text-right font-mono">{r.availabilityPct.toFixed(1)}%</td>
                          <td className="px-3 py-2 text-right font-mono">{r.performancePct.toFixed(1)}%</td>
                          <td className="px-3 py-2 text-right font-mono">{r.qualityPct.toFixed(1)}%</td>
                          <td className="px-3 py-2 text-center">
                            <StatusBadge
                              label={`${r.oeePct.toFixed(1)}%`}
                              className={
                                r.oeePct >= 80
                                  ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                                  : r.oeePct >= 65
                                  ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300'
                                  : 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
                              }
                            />
                          </td>
                          <td className="px-3 py-2 text-right font-mono">
                            {r.downtimeMin} min ({r.breakdownCount})
                          </td>
                          <td className="px-3 py-2 text-right font-mono">
                            {r.producedQty} / {r.rejectedQty}
                          </td>
                          <td className="px-3 py-2 text-right font-mono font-semibold">
                            INR {r.spareCostTotal.toLocaleString('en-IN', { maximumFractionDigits: 0 })}
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        );
      })()}

      {/* ==================== MODALS ==================== */}
      <Modal
        open={Boolean(issuingSpareFor)}
        onClose={() => {
          setIssuingSpareFor(null);
          setQuickSpareError(null);
        }}
        title={`Issue Store Spare — ${issuingSpareFor?.machineName || ''}`}
      >
        {(() => {
          const selectedMatched = items.find((it) => it.itemName === spareItemName) || null;
          const availQty = Number(selectedMatched?.stockQty || 0);
          const reqQty = Number(spareQty) || 0;
          const insufficient = Boolean(selectedMatched && reqQty > availQty + MAINT_EPS);
          return (
            <div className="space-y-3 text-xs">
              <InlineFormError message={quickSpareError} />
              <p className="text-[var(--gvpl-text-sec)]">
                Automatically deducts Store inventory, records a TOOL_ISSUE ledger entry, and adds spare cost to{' '}
                <strong className="font-mono">{issuingSpareFor?.logNo}</strong>.
              </p>
              <div className="space-y-1">
                <label className="font-semibold text-[var(--gvpl-text)]">Store Spare Item</label>
                <select
                  value={spareItemName}
                  onChange={(e) => {
                    setQuickSpareError(null);
                    setSpareItemName(e.target.value);
                  }}
                  className="w-full px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
                >
                  <option value="">-- Select Store Item --</option>
                  {items.map((it) => (
                    <option key={it.id} value={it.itemName}>
                      {it.itemName} (Stock: {it.stockQty} {it.uom} | INR {it.price})
                    </option>
                  ))}
                </select>
                {selectedMatched && (
                  <p className={`text-[11px] font-medium ${insufficient ? 'text-rose-600' : 'text-emerald-600'}`}>
                    Available Store Stock: {availQty} {selectedMatched.uom || 'NOS'} • Std Rate: INR{' '}
                    {Number(selectedMatched.price || 0).toLocaleString('en-IN', { maximumFractionDigits: 2 })}
                    {insufficient ? ' (Insufficient stock)' : ''}
                  </p>
                )}
              </div>
              <div className="space-y-1">
                <label className="font-semibold text-[var(--gvpl-text)]">Issue Quantity</label>
                <input
                  type="number"
                  min="0.01"
                  step="any"
                  value={spareQty}
                  onChange={(e) => {
                    setQuickSpareError(null);
                    setSpareQty(e.target.value);
                  }}
                  className="w-full px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] font-mono"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => {
                    setIssuingSpareFor(null);
                    setQuickSpareError(null);
                  }}
                  className="px-3 py-1.5 rounded-md border border-[var(--gvpl-border)]"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={() => void handleQuickIssueSpare()}
                  disabled={!selectedMatched || reqQty <= 0 || insufficient || !canWriteStore}
                  className="px-4 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white font-semibold disabled:opacity-40"
                >
                  Issue &amp; Deduct Store Stock
                </button>
              </div>
            </div>
          );
        })()}
      </Modal>

      <BreakdownFormModal
        open={showBdModal}
        initial={editingBd}
        onClose={() => {
          setShowBdModal(false);
          setEditingBd(null);
        }}
        onSaveRecord={saveMaintenanceDoc}
      />

      <ResolveBreakdownModal
        record={resolvingBd}
        onClose={() => setResolvingBd(null)}
        onResolve={async (updated, spares) => {
          const { id, ...rest } = updated;
          await saveMaintenanceDoc(rest, id);
          await syncSparesToStoreAndPurchase(updated, spares);
        }}
      />

      <PreventiveActivityModal
        open={showActModal}
        initial={editingAct}
        onClose={() => {
          setShowActModal(false);
          setEditingAct(null);
        }}
      />

      <SchedulePmModal
        rows={schedulingRows}
        onClose={() => setSchedulingRows(null)}
        onConfirmSchedule={handleBulkScheduleConfirm}
      />

      <AddManualPmModal
        open={showManualPlan}
        onClose={() => setShowManualPlan(false)}
        onSavePlan={(payload) => saveMaintenanceDoc(payload, null)}
      />

      <HandoverCompleteModal
        record={handoverTarget}
        onClose={() => setHandoverTarget(null)}
        onComplete={async (updated, spares) => {
          const { id, ...rest } = updated;
          await saveMaintenanceDoc(rest, id);
          await syncSparesToStoreAndPurchase(updated, spares);
        }}
      />
    </div>
  );
};
