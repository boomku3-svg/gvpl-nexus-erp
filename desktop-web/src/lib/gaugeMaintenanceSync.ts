import { FIRESTORE_COLLECTIONS, type MachineDowntimeRecord, type QcRecord } from '../types/erp';
import {
  computeNextDueDate,
  effectiveQcModule,
  parseQualityDetails,
  serializeQualityDetails,
} from './qualityHelpers';
import {
  effectiveRecordType,
  effectiveWorkflowStage,
  nextMaintenanceDocNo,
} from './maintenanceHelpers';
import { todayIsoDate } from './csv';

function monthsToPmFrequency(months: number): string {
  const m = Number.isFinite(months) && months > 0 ? months : 12;
  if (m <= 1) return 'Monthly';
  if (m <= 3) return 'Quarterly';
  if (m <= 6) return 'Half Yearly';
  return 'Yearly';
}

export function extractGaugeCodeFromPlan(plan: MachineDowntimeRecord): string {
  const explicit = (plan.linkedGaugeCode || '').trim();
  if (explicit) return explicit;
  const act = (plan.activityName || '').trim();
  if (act.toLowerCase().startsWith('gauge calibration:')) {
    return act.slice('gauge calibration:'.length).trim();
  }
  return '';
}

export function findMatchingOpenGaugePlan(
  machineDowntime: MachineDowntimeRecord[],
  gaugeCode: string
): MachineDowntimeRecord | undefined {
  const codeLower = gaugeCode.trim().toLowerCase();
  if (!codeLower) return undefined;
  return machineDowntime.find((m) => {
    if (effectiveRecordType(m) !== 'PM_PLAN') return false;
    const stage = effectiveWorkflowStage(m);
    if (stage === 'COMPLETED' || m.status === 'RESOLVED') return false;
    const linked = extractGaugeCodeFromPlan(m).toLowerCase();
    return Boolean(linked) && linked === codeLower;
  });
}

export async function syncGaugeMaintenancePlan(params: {
  source: 'GAUGE' | 'MAINTENANCE';
  gaugeRecord?: Partial<QcRecord>;
  maintenanceRecord?: Partial<MachineDowntimeRecord>;
  allQcRecords: QcRecord[];
  machineDowntime: MachineDowntimeRecord[];
  financialYear: string;
  actorName?: string;
  saveRecord: <T extends Record<string, unknown>>(
    collectionName: string,
    id: string | null,
    payload: T,
    moduleLabel: string,
    docRefLabel: string
  ) => Promise<string>;
  notify?: (msg: string, tone?: 'info' | 'success' | 'error') => void;
}): Promise<void> {
  const {
    source,
    gaugeRecord,
    maintenanceRecord,
    allQcRecords,
    machineDowntime,
    financialYear,
    actorName = 'GVPL QC Engineer',
    saveRecord,
    notify,
  } = params;
  const fyShort = (financialYear || '2026-27').slice(-5);
  const todayIso = todayIsoDate();

  if (source === 'GAUGE' && gaugeRecord) {
    const det = parseQualityDetails(gaugeRecord.detailsJson);
    const gaugeCode = (det.gaugeCode || gaugeRecord.refDocNo || '').trim();
    const dueDate = (det.dueDate || '').trim();
    const subStatus = (gaugeRecord.subStatus || '').trim().toUpperCase();
    if (!gaugeCode || !dueDate || subStatus === 'REJECTED' || subStatus === 'NON_USE') {
      return;
    }

    const codeLower = gaugeCode.toLowerCase();
    const openPlan = findMatchingOpenGaugePlan(machineDowntime, gaugeCode);

    const targetMachineName = `${gaugeCode} - ${(gaugeRecord.productName || gaugeCode).trim()}`.slice(0, 100);
    const targetFreq = monthsToPmFrequency(det.frequencyMonths || 12);
    const targetCalDate = (det.calDate || gaugeRecord.inspectionDate || todayIso).trim();

    if (openPlan) {
      if (
        (openPlan.dueDate || '').trim() === dueDate &&
        (openPlan.lastMaintenanceDate || '').trim() === targetCalDate &&
        (openPlan.frequency || '').trim() === targetFreq &&
        (openPlan.machineName || '').trim() === targetMachineName &&
        (openPlan.linkedGaugeCode || '').trim().toLowerCase() === codeLower
      ) {
        return;
      }
      await saveRecord(
        FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
        openPlan.id,
        {
          ...openPlan,
          machineName: targetMachineName,
          frequency: targetFreq,
          lastMaintenanceDate: targetCalDate,
          dueDate,
          linkedGaugeCode: gaugeCode,
        },
        'Gauge Maintenance Sync',
        openPlan.logNo
      );
      notify?.(`Synced Maintenance Plan ${openPlan.logNo} due date (${dueDate}) for gauge ${gaugeCode}.`, 'info');
    } else {
      const logNo = nextMaintenanceDocNo('PM', fyShort, machineDowntime);
      await saveRecord(
        FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
        null,
        {
          logNo,
          logDate: todayIso,
          machineName: targetMachineName,
          department: 'Quality',
          category: 'PREVENTIVE',
          startTime: '',
          endTime: '',
          downtimeMinutes: 0,
          reportedBy: actorName,
          rootCause: '',
          actionTaken: '',
          status: 'OPEN',
          recordType: 'PM_PLAN',
          prcNo: '',
          idleReason: '',
          activityName: `Gauge Calibration: ${gaugeCode}`.slice(0, 160),
          frequency: targetFreq,
          lastMaintenanceDate: targetCalDate,
          dueDate,
          scheduleDate: '',
          workflowStage: 'PLANNED',
          assignedTo: '',
          vendorName: '',
          sparesJson: '',
          spareCostTotal: 0,
          remark: `Auto-synced from Gauge Master (${gaugeCode})`,
          linkedGaugeCode: gaugeCode,
        },
        'Gauge Maintenance Sync',
        logNo
      );
      notify?.(`Created Maintenance Plan ${logNo} for gauge ${gaugeCode} (Due ${dueDate}).`, 'success');
    }
    return;
  }

  if (source === 'MAINTENANCE' && maintenanceRecord) {
    const asPlan = maintenanceRecord as MachineDowntimeRecord;
    if (effectiveRecordType(asPlan) !== 'PM_PLAN') return;
    const isCompleted =
      effectiveWorkflowStage(asPlan) === 'COMPLETED' || asPlan.status === 'RESOLVED';
    if (!isCompleted) return;

    const gaugeCode = extractGaugeCodeFromPlan(asPlan);
    if (!gaugeCode) return;

    const codeLower = gaugeCode.toLowerCase();
    const matchedGauge = allQcRecords.find((q) => {
      if (effectiveQcModule(q) !== 'GAUGE_STOCK') return false;
      const gDet = parseQualityDetails(q.detailsJson);
      const qCode = (gDet.gaugeCode || q.refDocNo || '').trim().toLowerCase();
      return qCode === codeLower;
    });
    if (!matchedGauge) return;

    const gDet = parseQualityDetails(matchedGauge.detailsJson);
    const freqMonths = Number(gDet.frequencyMonths) > 0 ? Number(gDet.frequencyMonths) : 12;
    const newCalDate = todayIso;
    const newDueDate = computeNextDueDate(newCalDate, freqMonths);
    const nextSubStatus =
      matchedGauge.subStatus === 'IN_CALIBRATION' ? 'IN_STOCK' : (matchedGauge.subStatus || 'IN_STOCK');

    const normDate = (raw: string): string => {
      const s = (raw || '').trim();
      const dmy = s.match(/^(\d{2})-(\d{2})-(\d{4})$/);
      if (dmy) return `${dmy[3]}-${dmy[2]}-${dmy[1]}`;
      return s;
    };
    const isSame =
      normDate(gDet.calDate || '') === normDate(newCalDate) &&
      normDate(gDet.dueDate || '') === normDate(newDueDate) &&
      matchedGauge.subStatus === nextSubStatus;

    if (!isSame) {
      const updatedDetails = {
        ...gDet,
        gaugeCode: (gDet.gaugeCode || matchedGauge.refDocNo || gaugeCode).trim(),
        frequencyMonths: freqMonths,
        calDate: newCalDate,
        dueDate: newDueDate,
        planDate: newDueDate,
      };

      await saveRecord(
        FIRESTORE_COLLECTIONS.QC_RECORDS,
        matchedGauge.id,
        {
          ...matchedGauge,
          inspectionDate: newCalDate,
          subStatus: nextSubStatus,
          result: nextSubStatus === 'REJECTED' ? 'FAIL' : 'PASS',
          detailsJson: serializeQualityDetails(updatedDetails),
        },
        'Gauge Calibration Sync',
        matchedGauge.reportNo || gaugeCode
      );
      notify?.(
        `Gauge ${gaugeCode} calibrated (${newCalDate}); next due date updated to ${newDueDate}.`,
        'success'
      );
    }

    const hasOpenNext = machineDowntime.some((m) => {
      if (m.id === asPlan.id) return false;
      if (effectiveRecordType(m) !== 'PM_PLAN') return false;
      if (effectiveWorkflowStage(m) === 'COMPLETED' || m.status === 'RESOLVED') return false;
      return extractGaugeCodeFromPlan(m).toLowerCase() === codeLower;
    });
    if (!hasOpenNext && newDueDate) {
      const nextLogNo = nextMaintenanceDocNo('PM', fyShort, machineDowntime);
      await saveRecord(
        FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
        null,
        {
          logNo: nextLogNo,
          logDate: todayIso,
          machineName: `${gaugeCode} - ${(matchedGauge.productName || gaugeCode).trim()}`.slice(0, 100),
          department: 'Quality',
          category: 'PREVENTIVE',
          startTime: '',
          endTime: '',
          downtimeMinutes: 0,
          reportedBy: actorName,
          rootCause: '',
          actionTaken: '',
          status: 'OPEN',
          recordType: 'PM_PLAN',
          prcNo: '',
          idleReason: '',
          activityName: `Gauge Calibration: ${gaugeCode}`.slice(0, 160),
          frequency: monthsToPmFrequency(freqMonths),
          lastMaintenanceDate: newCalDate,
          dueDate: newDueDate,
          scheduleDate: '',
          workflowStage: 'PLANNED',
          assignedTo: '',
          vendorName: '',
          sparesJson: '',
          spareCostTotal: 0,
          remark: `Auto-queued next calibration cycle after ${asPlan.logNo || 'PM'}`,
          linkedGaugeCode: gaugeCode,
        },
        'Gauge Maintenance Sync',
        nextLogNo
      );
    }
  }
}
