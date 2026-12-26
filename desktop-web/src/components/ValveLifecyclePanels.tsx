import React, { useState } from 'react';
import { AlertTriangle, ChevronDown, ChevronRight, ShieldAlert, Wrench } from 'lucide-react';
import { Field, Modal, SelectField, TextAreaField } from './UiPrimitives';
import type { QualityDetails } from '../lib/qualityHelpers';
import type { ConfigMasterRecord } from '../types/erp';
import {
  BLASTING_STANDARDS,
  BOLTING_OPTIONS,
  COMPONENT_ROLES,
  DESIGN_STANDARDS,
  END_CONNECTIONS_FULL,
  GASKET_OPTIONS,
  GLAND_PACKING_OPTIONS,
  HOLD_POINT_STATUSES,
  INSPECTION_AGENCIES,
  LEAKAGE_RATE_OPTIONS,
  MATERIAL_GRADES_FULL,
  MTC_TYPES,
  PRESSURE_CLASSES_FULL,
  QAP_APPROVAL_STATUSES,
  SEAT_MATERIAL_OPTIONS,
  SPECIAL_PROCESS_OPTIONS,
  TPI_HOLD_POINT_LABELS,
  VALVE_LIFECYCLE_CATALOG,
  calculateValveTestPressures,
  findValveLifecycleSpec,
  isIbrInspectionAgency,
  isStainlessOrAlloyGrade,
  resolveDynamicProcessSteps,
  type ComplianceGateResult,
  type QapApprovalStatus,
  type SalesQapMeta,
  type SerialAssemblyMeta,
  type Stage8DispatchMeta,
  type TpiWitnessMeta,
} from '../lib/valveLifecycleEngine';

const SectionShell: React.FC<{
  title: string;
  badge?: string;
  defaultOpen?: boolean;
  children: React.ReactNode;
}> = ({ title, badge, defaultOpen = false, children }) => {
  const [open, setOpen] = useState(defaultOpen);
  return (
    <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]/50 overflow-hidden">
      <button
        type="button"
        onClick={() => setOpen((p) => !p)}
        className="w-full flex items-center justify-between gap-2 px-3 py-2.5 text-left hover:bg-[var(--gvpl-header)]/60 transition"
      >
        <span className="inline-flex items-center gap-1.5 text-xs font-bold text-[var(--gvpl-text)]">
          {open ? <ChevronDown className="w-3.5 h-3.5" /> : <ChevronRight className="w-3.5 h-3.5" />}
          {title}
        </span>
        {badge && (
          <span className="px-2 py-0.5 text-[10px] font-bold rounded border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]">
            {badge}
          </span>
        )}
      </button>
      {open && <div className="px-3 pb-3 pt-1 border-t border-[var(--gvpl-border)]/70 space-y-3">{children}</div>}
    </div>
  );
};

// Stage 1: Engineering Spec, Agency, QAP/GAD & Routing Preview
export const SalesQapPanel: React.FC<{
  meta: SalesQapMeta;
  onChange: (next: SalesQapMeta) => void;
  configMasters: ConfigMasterRecord[];
  selectedValveName?: string;
}> = ({ meta, onChange, configMasters, selectedValveName }) => {
  const [previewValve, setPreviewValve] = useState(selectedValveName || '');
  const activeValve = previewValve || selectedValveName || '';
  const spec = findValveLifecycleSpec(activeValve);
  const steps = activeValve ? resolveDynamicProcessSteps(activeValve, configMasters) : [];
  const badge = meta.inspectionAgency !== 'In-House QC' ? `${meta.inspectionAgency} | QAP ${meta.qapStatus}` : 'QAP / Spec';

  return (
    <SectionShell title="Stage 1: Valve Spec, Inspection Agency & QAP / GAD" badge={badge}>
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
        <SelectField
          label="Design Standard"
          value={meta.designStandard}
          options={[...DESIGN_STANDARDS]}
          onChange={(v) => onChange({ ...meta, designStandard: v })}
        />
        <SelectField
          label="Pressure Class / Rating"
          value={meta.pressureClass}
          options={[...PRESSURE_CLASSES_FULL]}
          onChange={(v) => onChange({ ...meta, pressureClass: v })}
        />
        <Field
          label="Size (NB / DN)"
          value={meta.sizeNbDn}
          placeholder="e.g. 50mm / DN50"
          onChange={(v) => onChange({ ...meta, sizeNbDn: v })}
        />
        <SelectField
          label="End Connection"
          value={meta.endConnection}
          options={[...END_CONNECTIONS_FULL]}
          onChange={(v) => onChange({ ...meta, endConnection: v })}
        />
        <SelectField
          label="Inspection Agency"
          value={meta.inspectionAgency}
          options={[...INSPECTION_AGENCIES]}
          onChange={(v) => onChange({ ...meta, inspectionAgency: v })}
        />
        <SelectField
          label="QAP Approval Status"
          value={meta.qapStatus}
          options={[...QAP_APPROVAL_STATUSES]}
          onChange={(v) => onChange({ ...meta, qapStatus: v as QapApprovalStatus })}
        />
        <Field
          label="QAP Doc / Ref No."
          value={meta.qapDocRef}
          mono
          placeholder="GVPL/QAP/25-26/01"
          onChange={(v) => onChange({ ...meta, qapDocRef: v })}
        />
        <SelectField
          label="GAD Approval Status"
          value={meta.gadStatus}
          options={[...QAP_APPROVAL_STATUSES]}
          onChange={(v) => onChange({ ...meta, gadStatus: v as QapApprovalStatus })}
        />
        <Field
          label="GAD Drawing Ref."
          value={meta.gadDocRef}
          mono
          placeholder="GVPL/GAD/..."
          onChange={(v) => onChange({ ...meta, gadDocRef: v })}
        />
      </div>

      <div className="pt-2 border-t border-[var(--gvpl-border)]/70 space-y-2">
        <SelectField
          label="Preview Dynamic Valve Routing (85-Type Catalog)"
          value={previewValve}
          options={['', ...VALVE_LIFECYCLE_CATALOG.map((v) => v.name)]}
          onChange={setPreviewValve}
        />
        {steps.length > 0 && (
          <div className="space-y-1">
            <div className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">
              {spec ? `${spec.family} (${spec.code})` : 'Valve Routing'} - {steps.length} stages
              {spec?.specialTests.length ? ` | Special: ${spec.specialTests.join(', ')}` : ''}
            </div>
            <div className="flex flex-wrap gap-1.5">
              {steps.map((st, idx) => (
                <span
                  key={`${st}_${idx}`}
                  className="px-2 py-0.5 text-[10px] font-medium rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]"
                >
                  {idx + 1}. {st}
                </span>
              ))}
            </div>
          </div>
        )}
      </div>
    </SectionShell>
  );
};

// Stage 2: Inward Raw Material / Foundry / EN 10204 MTC / IBR Form
export const InwardMtcCompliancePanel: React.FC<{
  details: QualityDetails;
  onChange: (patch: Partial<QualityDetails>) => void;
}> = ({ details, onChange }) => {
  const isIbr = isIbrInspectionAgency(details.inspectionAgency);
  const badge = details.mtcVerified ? 'MTC Verified' : 'MTC Pending';
  return (
    <SectionShell title="Stage 2: Foundry, EN 10204 MTC, Chem/Mech & IBR Gate" badge={badge}>
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
        <SelectField
          label="Component Role"
          value={details.componentRole || ''}
          options={['', ...COMPONENT_ROLES]}
          onChange={(v) => onChange({ componentRole: v })}
        />
        <Field
          label="Foundry / Forging Supplier"
          value={details.foundryName || ''}
          placeholder="Foundry or Mill Name"
          onChange={(v) => onChange({ foundryName: v })}
        />
        <SelectField
          label="Material Grade"
          value={details.materialGrade || ''}
          options={['', ...MATERIAL_GRADES_FULL]}
          onChange={(v) => onChange({ materialGrade: v })}
        />
        <SelectField
          label="MTC Type"
          value={details.mtcType || ''}
          options={['', ...MTC_TYPES]}
          onChange={(v) => onChange({ mtcType: v })}
        />
        <SelectField
          label="Inspection Agency"
          value={details.inspectionAgency || 'In-House QC'}
          options={[...INSPECTION_AGENCIES]}
          onChange={(v) => onChange({ inspectionAgency: v })}
        />
        <label className="flex items-center gap-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer self-end">
          <input
            type="checkbox"
            checked={Boolean(details.mtcVerified)}
            onChange={(e) => onChange({ mtcVerified: e.target.checked })}
          />
          EN 10204 MTC Verified
        </label>
      </div>

      <div className="grid grid-cols-2 sm:grid-cols-5 gap-2">
        <Field label="Tensile (MPa)" value={details.tensileMpa || ''} onChange={(v) => onChange({ tensileMpa: v })} />
        <Field label="Yield (MPa)" value={details.yieldMpa || ''} onChange={(v) => onChange({ yieldMpa: v })} />
        <Field label="Elongation (%)" value={details.elongationPct || ''} onChange={(v) => onChange({ elongationPct: v })} />
        <Field label="Hardness (BHN)" value={details.hardnessBhn || ''} onChange={(v) => onChange({ hardnessBhn: v })} />
        <Field label="Charpy Impact (J)" value={details.charpyJoules || ''} onChange={(v) => onChange({ charpyJoules: v })} />
      </div>

      <Field
        label="Chemical Spec Summary (C, Si, Mn, P, S, Cr, Ni, Mo)"
        value={details.chemSpec || ''}
        placeholder="e.g. C:0.22 Mn:0.85 Cr:0.15"
        onChange={(v) => onChange({ chemSpec: v })}
      />

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
        <Field
          label={isIbr ? 'IBR Form III-C / III-G Ref *' : 'IBR Form III-C / III-G Ref (Optional)'}
          value={details.ibrFormRef || ''}
          mono
          placeholder="IBR/IIIC/..."
          onChange={(v) => onChange({ ibrFormRef: v })}
        />
        <label className="flex items-center gap-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer self-end">
          <input
            type="checkbox"
            checked={Boolean(details.ibrStampVerified)}
            onChange={(e) => onChange({ ibrStampVerified: e.target.checked })}
          />
          IBR Inspector Stamp Verified
        </label>
      </div>
    </SectionShell>
  );
};

// Stage 3, 4 & 6: NDT, Machining/Special Processes, API 598 Calc & Special Valve Tests
export const HydroNdtLifecyclePanel: React.FC<{
  details: QualityDetails;
  onChange: (patch: Partial<QualityDetails>) => void;
  itemName: string;
  onApplyPressures: (shellBar: number, seatBar: number, airBar: number, holdSec: number) => void;
}> = ({ details, onChange, itemName, onApplyPressures }) => {
  const [calcClass, setCalcClass] = useState('150#');
  const [calcGrade, setCalcGrade] = useState(details.materialGrade || 'WCB');
  const [calcSizeMm, setCalcSizeMm] = useState('50');
  const [calcValve, setCalcValve] = useState(itemName || '');
  const spec = findValveLifecycleSpec(calcValve || itemName);
  const specialTests = spec?.specialTests || [];
  const isSs = isStainlessOrAlloyGrade(calcGrade || details.materialGrade);
  const chlorideHigh = isSs && Number(details.waterChloridePpm || 0) >= 30;
  const selectedProcs = (details.specialProcesses || '').split(',').map((s) => s.trim()).filter(Boolean);

  const toggleProc = (proc: string) => {
    const next = selectedProcs.includes(proc)
      ? selectedProcs.filter((x) => x !== proc)
      : [...selectedProcs, proc];
    onChange({ specialProcesses: next.join(', ') });
  };

  const handleAutoCalc = () => {
    const r = calculateValveTestPressures({
      pressureClass: calcClass,
      materialGrade: calcGrade,
      valveTypeName: calcValve || itemName,
      sizeMm: Number(calcSizeMm) || 50,
    });
    onApplyPressures(r.shellHydroBar, r.seatHydroBar, r.airSeatBar, r.minHoldTimeSec);
    onChange({
      materialGrade: calcGrade,
      backseatBar: r.backseatHydroBar,
      closureDirection: r.closureDirection,
      testMedium: r.testMedium,
      leakageRate: r.defaultLeakageRate,
    });
  };

  return (
    <div className="space-y-2.5">
      <SectionShell title="Stage 6: API 598 / EN 12266 Auto Pressure Calculator & Tests" badge="API 598" defaultOpen>
        <div className="grid grid-cols-1 sm:grid-cols-4 gap-2 items-end">
          <SelectField label="Pressure Class" value={calcClass} options={[...PRESSURE_CLASSES_FULL]} onChange={setCalcClass} />
          <SelectField label="Material Grade" value={calcGrade} options={[...MATERIAL_GRADES_FULL]} onChange={setCalcGrade} />
          <Field label="Size (mm)" value={calcSizeMm} type="number" onChange={setCalcSizeMm} />
          <button
            type="button"
            onClick={handleAutoCalc}
            className="inline-flex items-center justify-center gap-1.5 px-3 py-2 text-xs font-bold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95"
          >
            <Wrench className="w-3.5 h-3.5" />
            Auto-Calc API 598
          </button>
        </div>
        <SelectField
          label="Valve Type Profile (for Backseat & Special Tests)"
          value={calcValve}
          options={['', ...VALVE_LIFECYCLE_CATALOG.map((v) => v.name)]}
          onChange={setCalcValve}
        />

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
          <Field
            label="Backseat Pressure (bar)"
            type="number"
            value={details.backseatBar ?? 0}
            onChange={(v) => onChange({ backseatBar: Number(v) || 0 })}
          />
          <SelectField
            label="Closure Direction"
            value={details.closureDirection || 'BI_DIRECTIONAL'}
            options={['BI_DIRECTIONAL', 'UNI_DIRECTIONAL', 'N/A']}
            onChange={(v) => onChange({ closureDirection: v })}
          />
          <SelectField
            label="Leakage Rate Standard"
            value={details.leakageRate || 'API 598 Zero Leakage'}
            options={[...LEAKAGE_RATE_OPTIONS]}
            onChange={(v) => onChange({ leakageRate: v })}
          />
          <Field
            label="Test Medium"
            value={details.testMedium || ''}
            placeholder="Water with Corrosion Inhibitor"
            onChange={(v) => onChange({ testMedium: v })}
          />
          <Field
            label={isSs ? 'Water Chloride (ppm) [< 30]' : 'Water Chloride (ppm)'}
            type="number"
            value={details.waterChloridePpm ?? 0}
            onChange={(v) => onChange({ waterChloridePpm: Number(v) || 0 })}
          />
        </div>

        {chlorideHigh && (
          <div className="flex items-start gap-2 rounded-md border border-rose-300 bg-rose-50 px-3 py-2 text-xs font-semibold text-rose-700 dark:border-rose-800 dark:bg-rose-950/40 dark:text-rose-200">
            <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>Warning: Chloride reading is {details.waterChloridePpm} ppm. Must be strictly under 30 ppm for SS/Duplex valves.</span>
          </div>
        )}

        {specialTests.length > 0 && (
          <div className="pt-2 border-t border-[var(--gvpl-border)]/70 grid grid-cols-1 sm:grid-cols-3 gap-2">
            {specialTests.includes('SAFETY_POP') && (
              <>
                <Field label="Set Pressure (bar)" type="number" value={details.safetySetBar ?? 0} onChange={(v) => onChange({ safetySetBar: Number(v) || 0 })} />
                <Field label="Blowdown (%)" type="number" value={details.safetyBlowdownPct ?? 0} onChange={(v) => onChange({ safetyBlowdownPct: Number(v) || 0 })} />
                <Field label="Reseat Pressure (bar)" type="number" value={details.safetyReseatBar ?? 0} onChange={(v) => onChange({ safetyReseatBar: Number(v) || 0 })} />
              </>
            )}
            {specialTests.includes('CONTROL_CV') && (
              <>
                <Field label="Flow Coefficient (Cv)" value={details.controlCv || ''} onChange={(v) => onChange({ controlCv: v })} />
                <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer self-end pb-2">
                  <input type="checkbox" checked={Boolean(details.controlStrokeOk)} onChange={(e) => onChange({ controlStrokeOk: e.target.checked })} />
                  Stroke / Hysteresis OK
                </label>
              </>
            )}
            {specialTests.includes('BELLOW_HELIUM') && (
              <Field label="Helium Leak Rate" value={details.heliumLeakRate || ''} placeholder="1x10^-6 mbar.l/s" onChange={(v) => onChange({ heliumLeakRate: v })} />
            )}
            {specialTests.includes('CRYOGENIC_COLD_BOX') && (
              <Field label="Cryogenic Temp (C)" type="number" value={details.cryoTempC ?? -196} onChange={(v) => onChange({ cryoTempC: Number(v) || 0 })} />
            )}
            {specialTests.includes('FIRE_SAFE') && (
              <Field label="Fire-Safe Ref (API 607/6FA)" value={details.fireSafeRef || ''} onChange={(v) => onChange({ fireSafeRef: v })} />
            )}
            {specialTests.includes('FUGITIVE_EMISSION') && (
              <Field label="Fugitive Ref (ISO 15848)" value={details.fugitiveRef || ''} onChange={(v) => onChange({ fugitiveRef: v })} />
            )}
            {specialTests.includes('TORQUE_TEST') && (
              <>
                <Field label="Opening Torque (Nm)" type="number" value={details.openingTorqueNm ?? 0} onChange={(v) => onChange({ openingTorqueNm: Number(v) || 0 })} />
                <Field label="Closing Torque (Nm)" type="number" value={details.closingTorqueNm ?? 0} onChange={(v) => onChange({ closingTorqueNm: Number(v) || 0 })} />
              </>
            )}
            {specialTests.includes('TRUNNION_BEARING') && (
              <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer self-end pb-2">
                <input type="checkbox" checked={Boolean(details.trunnionBearingOk)} onChange={(e) => onChange({ trunnionBearingOk: e.target.checked })} />
                Trunnion Bearing Verified
              </label>
            )}
          </div>
        )}
      </SectionShell>

      <SectionShell title="Stage 3 & 4: NDT Checklist, Machining & Special Processes">
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
          <SelectField label="VT (MSS SP-55)" value={details.ndtVtMssSp55 || ''} options={['', 'PASS', 'FAIL', 'N/A']} onChange={(v) => onChange({ ndtVtMssSp55: v })} />
          <Field label="RT Film ID" value={details.ndtRtFilmId || ''} mono placeholder="RT-25-01" onChange={(v) => onChange({ ndtRtFilmId: v })} />
          <SelectField label="UT Result" value={details.ndtUtResult || ''} options={['', 'PASS', 'FAIL', 'N/A']} onChange={(v) => onChange({ ndtUtResult: v })} />
          <SelectField label="MPI / MT" value={details.ndtMpiResult || ''} options={['', 'PASS', 'FAIL', 'N/A']} onChange={(v) => onChange({ ndtMpiResult: v })} />
          <SelectField label="LPI / PT" value={details.ndtLpiResult || ''} options={['', 'PASS', 'FAIL', 'N/A']} onChange={(v) => onChange({ ndtLpiResult: v })} />
          <Field label="PMI Pre-Machining" value={details.ndtPmiPre || ''} placeholder="Grade OK" onChange={(v) => onChange({ ndtPmiPre: v })} />
          <Field label="PMI Post-Machining" value={details.ndtPmiPost || ''} placeholder="Grade OK" onChange={(v) => onChange({ ndtPmiPost: v })} />
          <Field label="UT Wall Thick. (mm)" value={details.utWallThicknessMm || ''} onChange={(v) => onChange({ utWallThicknessMm: v })} />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
          <Field label="Face-to-Face (mm)" value={details.faceToFaceMm || ''} onChange={(v) => onChange({ faceToFaceMm: v })} />
          <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer self-end pb-2">
            <input type="checkbox" checked={Boolean(details.flangeDimOk)} onChange={(e) => onChange({ flangeDimOk: e.target.checked })} />
            Flange Drilling & Dimensions Verified
          </label>
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
          <Field label="Calibration Gauge ID" value={details.calibrationGaugeId || ''} mono placeholder="PG-API-01" onChange={(v) => onChange({ calibrationGaugeId: v })} />
          <Field label="Cal. Valid Till" value={details.calibrationValidTill || ''} type="date" onChange={(v) => onChange({ calibrationValidTill: v })} />
          <SelectField label="Blasting Std (Sa)" value={details.blastingStandard || ''} options={['', ...BLASTING_STANDARDS]} onChange={(v) => onChange({ blastingStandard: v })} />
          <Field label="Paint DFT (microns)" type="number" value={details.paintDftMicrons ?? 0} onChange={(v) => onChange({ paintDftMicrons: Number(v) || 0 })} />
        </div>
        <div className="space-y-1">
          <div className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">Special Processes Completed</div>
          <div className="flex flex-wrap gap-1.5">
            {SPECIAL_PROCESS_OPTIONS.map((proc) => {
              const active = selectedProcs.includes(proc);
              return (
                <button
                  key={proc}
                  type="button"
                  onClick={() => toggleProc(proc)}
                  className={`px-2.5 py-1 text-xs font-semibold rounded-md border transition ${
                    active
                      ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
                      : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                  }`}
                >
                  {proc}
                </button>
              );
            })}
          </div>
        </div>
      </SectionShell>
    </div>
  );
};

// Stage 5: Assembly, Soft Goods & Actuator Tracking
export const SerialAssemblyMetaPanel: React.FC<{
  meta: SerialAssemblyMeta;
  onChange: (next: SerialAssemblyMeta) => void;
}> = ({ meta, onChange }) => (
  <SectionShell title="Stage 5: Stem Heat, Trim / Soft Goods & Actuator Tracking">
    <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
      <Field label="Stem Heat No." value={meta.stemHeatNo} mono onChange={(v) => onChange({ ...meta, stemHeatNo: v })} />
      <SelectField label="Seat Material" value={meta.seatMaterial} options={['', ...SEAT_MATERIAL_OPTIONS]} onChange={(v) => onChange({ ...meta, seatMaterial: v })} />
      <SelectField label="Gasket Spec" value={meta.gasketSpec} options={['', ...GASKET_OPTIONS]} onChange={(v) => onChange({ ...meta, gasketSpec: v })} />
      <SelectField label="Gland Packing" value={meta.glandPacking} options={['', ...GLAND_PACKING_OPTIONS]} onChange={(v) => onChange({ ...meta, glandPacking: v })} />
      <SelectField label="Bolting Spec" value={meta.boltingSpec} options={['', ...BOLTING_OPTIONS]} onChange={(v) => onChange({ ...meta, boltingSpec: v })} />
      <Field label="Actuator / Gearbox Make" value={meta.actuatorMake} onChange={(v) => onChange({ ...meta, actuatorMake: v })} />
      <Field label="Actuator Model" value={meta.actuatorModel} onChange={(v) => onChange({ ...meta, actuatorModel: v })} />
      <Field label="Gear Ratio" value={meta.gearRatio} onChange={(v) => onChange({ ...meta, gearRatio: v })} />
      <Field label="Limit Switch / Pos." value={meta.limitSwitch} onChange={(v) => onChange({ ...meta, limitSwitch: v })} />
    </div>
  </SectionShell>
);

// Stage 7: TPI / IBR 4-Point Witness Hold Points
export const TpiWitnessHoldPointsPanel: React.FC<{
  meta: TpiWitnessMeta;
  onChange: (next: TpiWitnessMeta) => void;
}> = ({ meta, onChange }) => (
  <SectionShell title="Stage 7: Witness Hold Points, Call Letter & IBR Endorsement" defaultOpen>
    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
      <Field label="Call Letter No." value={meta.callLetterNo} mono placeholder="GVPL/TPI/CALL/..." onChange={(v) => onChange({ ...meta, callLetterNo: v })} />
      <Field label="Call Letter Date" value={meta.callDate} type="date" onChange={(v) => onChange({ ...meta, callDate: v })} />
    </div>
    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
      {TPI_HOLD_POINT_LABELS.map((label, idx) => (
        <SelectField
          key={label}
          label={label}
          value={meta.holdPoints[idx] || 'PENDING'}
          options={[...HOLD_POINT_STATUSES]}
          onChange={(v) => {
            const next: [string, string, string, string] = [...meta.holdPoints] as [string, string, string, string];
            next[idx] = v;
            onChange({ ...meta, holdPoints: next });
          }}
        />
      ))}
    </div>
    <div className="flex flex-wrap gap-4 pt-1">
      <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
        <input type="checkbox" checked={meta.ibrForm3cSigned} onChange={(e) => onChange({ ...meta, ibrForm3cSigned: e.target.checked })} />
        IBR Form III-C Signed
      </label>
      <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
        <input type="checkbox" checked={meta.ibrHardPunchVerified} onChange={(e) => onChange({ ...meta, ibrHardPunchVerified: e.target.checked })} />
        IBR Body Hard-Punch Verified
      </label>
    </div>
  </SectionShell>
);

// Stage 8: Blasting Sa 2.5, Paint DFT, RAL & SS Nameplate Verification
export const Stage8PaintNameplatePanel: React.FC<{
  meta: Stage8DispatchMeta;
  onChange: (next: Stage8DispatchMeta) => void;
  onPrintNameplate?: () => void;
}> = ({ meta, onChange, onPrintNameplate }) => (
  <SectionShell title="Stage 8: Blasting, Paint DFT, RAL & SS Nameplate Verification" badge={meta.dftMicrons > 0 ? `${meta.dftMicrons} um` : 'Pending'}>
    <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
      <SelectField label="Surface Blasting Std" value={meta.blastingStandard} options={[...BLASTING_STANDARDS]} onChange={(v) => onChange({ ...meta, blastingStandard: v })} />
      <Field label="Primer Coat" value={meta.primerCoat} placeholder="Epoxy Zinc Rich" onChange={(v) => onChange({ ...meta, primerCoat: v })} />
      <Field label="Intermediate Coat" value={meta.intermediateCoat} placeholder="MIO Epoxy" onChange={(v) => onChange({ ...meta, intermediateCoat: v })} />
      <Field label="Finish Coat" value={meta.finishCoat} placeholder="PU Top Coat" onChange={(v) => onChange({ ...meta, finishCoat: v })} />
      <Field label="DFT Reading (microns)" type="number" value={meta.dftMicrons} onChange={(v) => onChange({ ...meta, dftMicrons: Number(v) || 0 })} />
      <Field label="RAL Color Code" value={meta.ralCode} mono placeholder="RAL 7035 / 5015" onChange={(v) => onChange({ ...meta, ralCode: v })} />
    </div>
    <div className="flex flex-wrap items-center gap-4 pt-1">
      <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
        <input type="checkbox" checked={meta.adhesionOk} onChange={(e) => onChange({ ...meta, adhesionOk: e.target.checked })} />
        Paint Adhesion OK
      </label>
      <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
        <input type="checkbox" checked={meta.nameplateVerified} onChange={(e) => onChange({ ...meta, nameplateVerified: e.target.checked })} />
        SS Nameplate Verified
      </label>
      <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
        <input type="checkbox" checked={meta.flowArrowVerified} onChange={(e) => onChange({ ...meta, flowArrowVerified: e.target.checked })} />
        Flow Arrow Verified
      </label>
      <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
        <input type="checkbox" checked={meta.monogramVerified} onChange={(e) => onChange({ ...meta, monogramVerified: e.target.checked })} />
        API / CE / IBR Monogram OK
      </label>
      {onPrintNameplate && (
        <button
          type="button"
          onClick={onPrintNameplate}
          className="ml-auto px-3 py-1.5 text-xs font-bold rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent-soft)]"
        >
          Print SS Nameplate
        </button>
      )}
    </div>
  </SectionShell>
);

// Audited Compliance Gate / Admin Override Modal
export const AdminOverrideModal: React.FC<{
  open: boolean;
  title: string;
  gate: ComplianceGateResult | null;
  isAdmin: boolean;
  onClose: () => void;
  onConfirmOverride: (reason: string) => void;
}> = ({ open, title, gate, isAdmin, onClose, onConfirmOverride }) => {
  const [reason, setReason] = useState('');
  if (!open || !gate) return null;
  return (
    <Modal
      open={open}
      onClose={onClose}
      title={title}
      subtitle={isAdmin ? 'Admin override is permitted and logged to the Audit Trail.' : 'Compliance gate blocked — contact an Administrator.'}
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)]"
          >
            Cancel
          </button>
          {isAdmin && (
            <button
              type="button"
              disabled={!reason.trim()}
              onClick={() => {
                onConfirmOverride(reason.trim());
                setReason('');
              }}
              className="px-4 py-2 text-xs font-bold rounded-md bg-amber-600 text-white hover:bg-amber-700 disabled:opacity-50"
            >
              Proceed with Admin Override
            </button>
          )}
        </>
      }
    >
      <div className="space-y-3">
        <div className="rounded-lg border border-rose-300 bg-rose-50 dark:border-rose-800 dark:bg-rose-950/40 p-3 space-y-1.5">
          <div className="flex items-center gap-1.5 text-xs font-bold text-rose-700 dark:text-rose-200">
            <ShieldAlert className="w-4 h-4" />
            Mandatory Compliance Blockers
          </div>
          {gate.blockers.map((b, idx) => (
            <div key={idx} className="text-xs text-rose-700 dark:text-rose-200">
              - {b}
            </div>
          ))}
        </div>
        {isAdmin && (
          <TextAreaField
            label="Mandatory Admin Override Reason (Logged to Audit Trail) *"
            value={reason}
            onChange={setReason}
            placeholder="State customer waiver, pending doc ref, or emergency release justification..."
            rows={3}
          />
        )}
      </div>
    </Modal>
  );
};
