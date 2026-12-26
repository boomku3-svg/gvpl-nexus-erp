import { parseBomLines, parseGroupNames, serializeBomLines, type BomLineItem } from '../lib/imageThumb';
import type { ItemRecord } from '../types/erp';

export const ENG_META_PREFIX = '@ENG_META::';

export interface ValveRoutingStep {
  stage: string;
  days: number;
  outsourced: boolean;
}

export interface ItemEngineeringMeta {
  valveType: string;
  size: string;
  pressureClass: string;
  endConnection: string;
  rmWeightKgPerPc: number;
  totalRoutingDays: number;
  routingSteps: ValveRoutingStep[];
}

export interface ValveTypeSpec {
  code: string;
  label: string;
  family: string;
  categoryName: string;
  baseWeightKg15mm: number;
  defaultRouting: ValveRoutingStep[];
  trimComponents: string[];
}

export interface ValveTemplateResult {
  suggestedCode: string;
  suggestedName: string;
  categoryName: string;
  hsnCode: string;
  estimatedWeightKg: number;
  rmWeightKgPerPc: number;
  bomLines: BomLineItem[];
  meta: ItemEngineeringMeta;
}

export interface ExplodedBomComponent {
  itemName: string;
  item: ItemRecord | null;
  requiredQty: number;
  uom: string;
  level: number;
  sourceType: string;
  parentName: string;
}

export const PRESSURE_CLASSES = [
  '150#', '300#', '600#', '800#', '900#', '1500#', '2500#', '3000#', '6000#',
  'PN10', 'PN16', 'PN25', 'PN40',
];

export const VALVE_SIZES = [
  '15MM', '20MM', '25MM', '32MM', '40MM', '50MM', '65MM', '80MM',
  '100MM', '125MM', '150MM', '200MM', '250MM', '300MM', '400MM', '500MM', '600MM',
];

export const END_CONNECTIONS = [
  'SW (Socket Weld)',
  'NPT Screwed',
  'BSP Screwed',
  'BW (Butt Weld)',
  'RF Flanged',
  'RTJ Flanged',
  'Wafer',
  'Lug',
  'Tri-Clamp',
];

const FORGED_ROUTING: ValveRoutingStep[] = [
  { stage: 'Round Bar Cutting', days: 1, outsourced: true },
  { stage: 'Closed-Die Forging & HT', days: 3, outsourced: true },
  { stage: 'Rough CNC Turning', days: 1.5, outsourced: false },
  { stage: 'Finish CNC / VMC Machining', days: 2, outsourced: false },
  { stage: 'Drilling & Tapping', days: 1, outsourced: false },
  { stage: 'Seat Lapping / Stellite', days: 1, outsourced: false },
  { stage: 'Valve Assembly', days: 1, outsourced: false },
  { stage: 'Hydro / Pneumatic QC Test', days: 1, outsourced: false },
  { stage: 'Painting, Tagging & Packing', days: 1, outsourced: false },
];

const BALL_ROUTING: ValveRoutingStep[] = [
  { stage: 'Bar Cutting & Forging', days: 2.5, outsourced: true },
  { stage: 'CNC Body & End Piece Machining', days: 2, outsourced: false },
  { stage: 'Ball Grinding & Mirror Lapping', days: 1.5, outsourced: true },
  { stage: 'Drilling & Stem Slot Milling', days: 1, outsourced: false },
  { stage: 'PTFE Seat & Valve Assembly', days: 1, outsourced: false },
  { stage: 'API 598 Hydro & Air Test', days: 1, outsourced: false },
  { stage: 'Painting & Export Packing', days: 1, outsourced: false },
];

const CAST_ROUTING: ValveRoutingStep[] = [
  { stage: 'Casting Procurement / Shot Blast', days: 3, outsourced: true },
  { stage: 'VTL / CNC Body Machining', days: 2, outsourced: false },
  { stage: 'Flange Drilling & Face Grooving', days: 1, outsourced: false },
  { stage: 'Disc / Trim Assembly', days: 1, outsourced: false },
  { stage: 'Hydro Shell & Seat QC Test', days: 1, outsourced: false },
  { stage: 'Epoxy Painting & Packing', days: 1, outsourced: false },
];

export const GVPL_VALVE_TYPES: ValveTypeSpec[] = [
  { code: 'FBBV', label: 'FB BALL', family: 'Ball', categoryName: 'BALL VALVE', baseWeightKg15mm: 2.4, defaultRouting: BALL_ROUTING, trimComponents: ['Mirror Ball', 'PTFE Seat Ring', 'Anti-Blowout Stem', 'Lever Handle'] },
  { code: 'RBBV', label: 'RB BALL', family: 'Ball', categoryName: 'BALL VALVE', baseWeightKg15mm: 2.0, defaultRouting: BALL_ROUTING, trimComponents: ['Reduced Bore Ball', 'PTFE Seat Ring', 'Stem', 'Lever Handle'] },
  { code: 'WFBV', label: 'WAFER BALL', family: 'Ball', categoryName: 'BALL VALVE', baseWeightKg15mm: 2.8, defaultRouting: BALL_ROUTING, trimComponents: ['Wafer Body', 'SS Ball', 'PTFE Seat Ring', 'Stem'] },
  { code: 'BALL', label: 'BALL', family: 'Ball', categoryName: 'BALL VALVE', baseWeightKg15mm: 2.2, defaultRouting: BALL_ROUTING, trimComponents: ['Machined Ball', 'PTFE Seat Ring', 'Stem', 'Gland Nut'] },
  { code: 'GATE', label: 'GATE', family: 'Gate', categoryName: 'GATE VALVE', baseWeightKg15mm: 2.6, defaultRouting: FORGED_ROUTING, trimComponents: ['Solid Wedge', 'Rising Stem', 'Seat Ring', 'Handwheel'] },
  { code: 'FBGV', label: 'FB GATE', family: 'Gate', categoryName: 'GATE VALVE', baseWeightKg15mm: 3.0, defaultRouting: FORGED_ROUTING, trimComponents: ['Full Bore Wedge', 'Rising Stem', 'Seat Ring', 'Handwheel'] },
  { code: 'GBGV', label: 'GB GATE', family: 'Gate', categoryName: 'GATE VALVE', baseWeightKg15mm: 3.2, defaultRouting: FORGED_ROUTING, trimComponents: ['Flexible Wedge', 'OS&Y Stem', 'Backseat Bush', 'Handwheel'] },
  { code: 'KNGV', label: 'KNIFE GATE', family: 'Gate', categoryName: 'KNIFE GATE VALVE', baseWeightKg15mm: 5.5, defaultRouting: CAST_ROUTING, trimComponents: ['Knife Gate Blade', 'Elastomer Seat', 'Yoke & Stem', 'Handwheel'] },
  { code: 'GLOB', label: 'GLOBE', family: 'Globe', categoryName: 'GLOBE VALVE', baseWeightKg15mm: 2.8, defaultRouting: FORGED_ROUTING, trimComponents: ['Conical Plug Disc', 'Globe Stem', 'Seat Ring', 'Handwheel'] },
  { code: 'FBGL', label: 'FB GLOBE', family: 'Globe', categoryName: 'GLOBE VALVE', baseWeightKg15mm: 3.1, defaultRouting: FORGED_ROUTING, trimComponents: ['Full Bore Plug', 'Globe Stem', 'Seat Ring', 'Handwheel'] },
  { code: 'YGLB', label: 'Y-GLOBE', family: 'Globe', categoryName: 'Y-GLOBE VALVE', baseWeightKg15mm: 3.4, defaultRouting: FORGED_ROUTING, trimComponents: ['Y-Pattern Body', 'Parabolic Plug', 'Rising Stem', 'Handwheel'] },
  { code: 'YFGL', label: 'Y-FB GLOBE', family: 'Globe', categoryName: 'Y-GLOBE VALVE', baseWeightKg15mm: 3.8, defaultRouting: FORGED_ROUTING, trimComponents: ['Y-Pattern FB Body', 'Parabolic Plug', 'Rising Stem', 'Handwheel'] },
  { code: 'NDGL', label: 'NEEDLE GLOBE', family: 'Globe', categoryName: 'NEEDLE VALVE', baseWeightKg15mm: 1.8, defaultRouting: FORGED_ROUTING, trimComponents: ['Needle Tip Stem', 'Bonnet Nut', 'PTFE Packing', 'T-Bar Handle'] },
  { code: 'FNDG', label: 'FB NEEDLE GLOBE', family: 'Globe', categoryName: 'NEEDLE VALVE', baseWeightKg15mm: 2.0, defaultRouting: FORGED_ROUTING, trimComponents: ['FB Needle Stem', 'Bonnet Union', 'Grafoil Packing', 'T-Bar Handle'] },
  { code: 'NDLV', label: 'NEEDLE VALVE', family: 'Needle', categoryName: 'NEEDLE VALVE', baseWeightKg15mm: 1.2, defaultRouting: FORGED_ROUTING, trimComponents: ['Bar Stock Body', 'Non-Rotating Needle Tip', 'PTFE Packing', 'T-Handle'] },
  { code: 'CHKV', label: 'CHECK', family: 'Check', categoryName: 'LIFT CHECK VALVE', baseWeightKg15mm: 2.3, defaultRouting: FORGED_ROUTING, trimComponents: ['Piston Disc', 'Check Spring', 'Cover Gasket', 'Seat Ring'] },
  { code: 'FBCK', label: 'FB CHECK', family: 'Check', categoryName: 'LIFT CHECK VALVE', baseWeightKg15mm: 2.6, defaultRouting: FORGED_ROUTING, trimComponents: ['Full Bore Disc', 'Inconel Spring', 'Bolted Cover', 'Seat Ring'] },
  { code: 'SWCK', label: 'SWING CHECK', family: 'Check', categoryName: 'SWING CHECK VALVE', baseWeightKg15mm: 3.4, defaultRouting: CAST_ROUTING, trimComponents: ['Swing Disc', 'Hinge Arm & Pin', 'Bolted Cover', 'Seat Ring'] },
  { code: 'FLPN', label: 'FLAP NRV', family: 'Check', categoryName: 'SWING CHECK VALVE', baseWeightKg15mm: 2.8, defaultRouting: CAST_ROUTING, trimComponents: ['Flap Disc', 'Hinge Pin', 'Elastomer Seal'] },
  { code: 'DLNV', label: 'DUAL NRV', family: 'Check', categoryName: 'WAFER CHECK VALVE', baseWeightKg15mm: 3.6, defaultRouting: CAST_ROUTING, trimComponents: ['Dual Plate Disc Pair', 'Torsion Spring', 'Hinge & Stop Pin'] },
  { code: 'BLCK', label: 'BALL CHECK', family: 'Check', categoryName: 'LIFT CHECK VALVE', baseWeightKg15mm: 2.4, defaultRouting: FORGED_ROUTING, trimComponents: ['Precision Check Ball', 'Bolted Cap', 'Seat Ring'] },
  { code: 'NRVS', label: 'NRV SPRING', family: 'Check', categoryName: 'LIFT CHECK VALVE', baseWeightKg15mm: 1.9, defaultRouting: FORGED_ROUTING, trimComponents: ['Spring Loaded Disc', 'SS316 Compression Spring', 'Seat Ring'] },
  { code: 'WFCK', label: 'WAFER CHECK', family: 'Check', categoryName: 'WAFER CHECK VALVE', baseWeightKg15mm: 2.2, defaultRouting: CAST_ROUTING, trimComponents: ['Wafer Disc', 'SS Spring', 'O-Ring Seal'] },
  { code: 'PSTN', label: 'PISTON', family: 'Piston', categoryName: 'GLOBE VALVE', baseWeightKg15mm: 3.0, defaultRouting: FORGED_ROUTING, trimComponents: ['SS Piston', 'Lantern Bush', 'Graphite Valve Rings', 'Handwheel'] },
  { code: 'BTFY', label: 'BUTTERFLY', family: 'Butterfly', categoryName: 'BUTTERFLY VALVE', baseWeightKg15mm: 4.2, defaultRouting: CAST_ROUTING, trimComponents: ['Butterfly Disc', 'EPDM/PTFE Liner', 'Through Shaft', 'Gear/Lever'] },
  { code: 'STTP', label: 'STEAM TRAP', family: 'Trap', categoryName: 'STEAM TRAP', baseWeightKg15mm: 1.6, defaultRouting: FORGED_ROUTING, trimComponents: ['Thermodynamic Disc', 'Integral Strainer Screen', 'Top Cap'] },
  { code: 'TDTP', label: 'TD TRAPE', family: 'Trap', categoryName: 'STEAM TRAP', baseWeightKg15mm: 1.5, defaultRouting: FORGED_ROUTING, trimComponents: ['Lapped TD Disc', 'SS Mesh Strainer', 'Insulated Cap'] },
  { code: 'YSTR', label: 'Y-STRAINER', family: 'Strainer', categoryName: 'Y-STRAINER', baseWeightKg15mm: 2.4, defaultRouting: CAST_ROUTING, trimComponents: ['SS316 Perforated Screen', 'Drain Plug', 'Cover Gasket'] },
  { code: 'BKST', label: 'BUCKET STRAINER', family: 'Strainer', categoryName: 'BASKET STRAINER', baseWeightKg15mm: 4.8, defaultRouting: CAST_ROUTING, trimComponents: ['Bucket Filter Basket', 'Bolted Cover', 'Drain Plug'] },
  { code: 'BSST', label: 'BASKET STRAINER', family: 'Strainer', categoryName: 'BASKET STRAINER', baseWeightKg15mm: 5.2, defaultRouting: CAST_ROUTING, trimComponents: ['SS316 Mesh Basket', 'Quick-Open Cover', 'Vent & Drain Plug'] },
  { code: 'SPRV', label: 'SAFETY & PRESSURE RELIEF', family: 'Safety', categoryName: 'SAFETY RELIEF VALVE', baseWeightKg15mm: 3.5, defaultRouting: FORGED_ROUTING, trimComponents: ['Nozzle Seat', 'Pop Disc & Guide', 'Calibrated Alloy Spring', 'Adjusting Screw'] },
  { code: 'DPHM', label: 'DIAPHRAGM', family: 'Diaphragm', categoryName: 'DIAPHRAGM VALVE', baseWeightKg15mm: 3.2, defaultRouting: CAST_ROUTING, trimComponents: ['PTFE/EPDM Diaphragm', 'Compressor & Spindle', 'Bonnet & Handwheel'] },
  { code: 'IGLS', label: 'GLASS / INLINE GLASS', family: 'Sight Glass', categoryName: 'SIGHT GLASS', baseWeightKg15mm: 2.5, defaultRouting: CAST_ROUTING, trimComponents: ['Borosilicate Sight Glass', 'PTFE Cushion Gasket', 'Tie Bolts'] },
  {
    code: 'TSPR',
    label: 'TEST & SPARE',
    family: 'Spares',
    categoryName: 'TEST & SPARE',
    baseWeightKg15mm: 1.0,
    defaultRouting: [
      { stage: 'CNC Precision Machining', days: 1.5, outsourced: false },
      { stage: 'Dimensional & Hardness QC', days: 0.5, outsourced: false },
      { stage: 'Packing', days: 0.5, outsourced: false },
    ],
    trimComponents: ['Spare Trim Kit', 'Gasket & Packing Set'],
  },
];

function round2(n: number): number {
  return Math.round(n * 100) / 100;
}

export function emptyEngMeta(): ItemEngineeringMeta {
  return {
    valveType: '',
    size: '',
    pressureClass: '',
    endConnection: '',
    rmWeightKgPerPc: 0,
    totalRoutingDays: 0,
    routingSteps: [],
  };
}

export function parseEngMeta(rawBomSummary: string | undefined | null): ItemEngineeringMeta {
  if (!rawBomSummary || !rawBomSummary.trim()) return emptyEngMeta();
  const metaLine = rawBomSummary
    .split(/\r?\n/)
    .map((l) => l.trim())
    .find((l) => l.startsWith(ENG_META_PREFIX));
  if (!metaLine) return emptyEngMeta();
  try {
    const obj = JSON.parse(metaLine.slice(ENG_META_PREFIX.length).trim()) as Record<string, unknown>;
    const rawSteps = Array.isArray(obj.routing) ? obj.routing : [];
    const routingSteps: ValveRoutingStep[] = rawSteps
      .map((s) => {
        const rec = s as Record<string, unknown>;
        return {
          stage: String(rec.stage || '').trim(),
          days: Math.max(0, Number(rec.days) || 0),
          outsourced: Boolean(rec.outsourced),
        };
      })
      .filter((s) => s.stage.length > 0);
    const totalDays = Number(obj.totalDays) || routingSteps.reduce((acc, s) => acc + s.days, 0);
    return {
      valveType: String(obj.valveType || ''),
      size: String(obj.size || ''),
      pressureClass: String(obj.pressureClass || ''),
      endConnection: String(obj.endConnection || ''),
      rmWeightKgPerPc: Math.max(0, Number(obj.rmWeightKgPerPc) || 0),
      totalRoutingDays: Math.max(0, round2(totalDays)),
      routingSteps,
    };
  } catch {
    return emptyEngMeta();
  }
}

export function serializeBomWithMeta(lines: BomLineItem[], meta?: ItemEngineeringMeta | null): string {
  const base = serializeBomLines(lines);
  if (
    !meta ||
    (!meta.valveType &&
      !meta.size &&
      !meta.pressureClass &&
      !meta.endConnection &&
      meta.rmWeightKgPerPc <= 0 &&
      meta.totalRoutingDays <= 0 &&
      meta.routingSteps.length === 0)
  ) {
    return base;
  }
  const totalDays =
    meta.totalRoutingDays > 0
      ? meta.totalRoutingDays
      : meta.routingSteps.reduce((acc, s) => acc + s.days, 0);
  const payload: Record<string, unknown> = {};
  if (meta.valveType) payload.valveType = meta.valveType;
  if (meta.size) payload.size = meta.size;
  if (meta.pressureClass) payload.pressureClass = meta.pressureClass;
  if (meta.endConnection) payload.endConnection = meta.endConnection;
  if (meta.rmWeightKgPerPc > 0) payload.rmWeightKgPerPc = round2(meta.rmWeightKgPerPc);
  if (totalDays > 0) payload.totalDays = round2(totalDays);
  if (meta.routingSteps.length > 0) {
    payload.routing = meta.routingSteps.map((s) => ({
      stage: s.stage,
      days: round2(s.days),
      outsourced: Boolean(s.outsourced),
    }));
  }
  const metaLine = `${ENG_META_PREFIX}${JSON.stringify(payload)}`;
  return [base, metaLine].filter(Boolean).join('\n').slice(0, 7800);
}

export function buildValveTemplate(
  valveTypeLabel: string,
  size: string,
  pressureClass: string,
  endConnection: string,
  materialGrade: string
): ValveTemplateResult {
  const spec =
    GVPL_VALVE_TYPES.find((v) => v.label.toLowerCase() === valveTypeLabel.toLowerCase()) ||
    GVPL_VALVE_TYPES[0];
  const cleanSize = (size || '15MM').toUpperCase();
  const cleanClass = (pressureClass || '800#').toUpperCase();
  const cleanEnd = endConnection || 'SW (Socket Weld)';
  const endShort = cleanEnd.split(' ')[0].toUpperCase();
  const cleanGrade = materialGrade || 'ASTM A 105';
  const gradeShort = cleanGrade
    .replace(/ASTM A /i, 'A')
    .replace(/Gr\. /i, '')
    .replace(/TYPE /i, '')
    .trim()
    .slice(0, 12);

  const sizeMm = Number(cleanSize.replace(/\D/g, '')) || 15;
  const sizeFactor = Math.max(1, (sizeMm / 15) * 0.85);
  const classNum = Number(cleanClass.replace(/\D/g, '')) || 800;
  const classFactor =
    classNum >= 2500 ? 1.85 : classNum >= 1500 ? 1.55 : classNum >= 800 ? 1.25 : classNum >= 300 ? 1.05 : 0.9;
  const finishedWeight = round2(spec.baseWeightKg15mm * sizeFactor * classFactor);
  const rawBarWeight = round2(finishedWeight * 1.48);

  const prefix = `${cleanSize} ${spec.label} ${cleanClass} ${gradeShort}`;
  const suggestedName = `${cleanSize} ${spec.label} VALVE ${cleanClass} ${gradeShort} ${endShort}`.replace(
    /VALVE VALVE/gi,
    'VALVE'
  );
  const suggestedCode = `${spec.code}-${cleanSize.replace(/MM$/i, '')}-${cleanClass.replace('#', '')}-${endShort.slice(0, 3)}`;

  const bomLines: BomLineItem[] = [];
  bomLines.push({ itemName: `${prefix} BODY (MACHINED SFG)`, qty: '1' });
  if (spec.family !== 'Butterfly' && spec.family !== 'Sight Glass') {
    bomLines.push({ itemName: `${prefix} BONNET / COVER (SFG)`, qty: '1' });
  }
  spec.trimComponents.forEach((comp) => {
    bomLines.push({ itemName: `${cleanSize} ${comp} (${gradeShort})`, qty: '1' });
  });
  bomLines.push({
    itemName: `STUD BOLTS & NUTS (${cleanSize} ${cleanClass})`,
    qty: sizeMm >= 50 ? '8' : '4',
  });
  bomLines.push({
    itemName: `SPIRAL WOUND GASKET & GRAFOIL PACKING (${cleanSize} ${cleanClass})`,
    qty: '1',
  });
  bomLines.push({
    itemName: `RAW ROUND BAR / FORGING (${cleanGrade}) [KG]`,
    qty: String(rawBarWeight),
  });
  bomLines.push({
    itemName: `EXPORT BOX / WOODEN PACKING (${cleanSize})`,
    qty: '1',
  });

  const routingSteps = spec.defaultRouting.map((st) => {
    const factor = sizeMm >= 100 ? 1.35 : sizeMm >= 50 ? 1.15 : 1;
    return { ...st, days: round2(Math.ceil(st.days * factor * 2) / 2) };
  });
  const totalRoutingDays = round2(routingSteps.reduce((acc, s) => acc + s.days, 0));

  return {
    suggestedCode,
    suggestedName,
    categoryName: spec.categoryName,
    hsnCode: '84818030',
    estimatedWeightKg: finishedWeight,
    rmWeightKgPerPc: rawBarWeight,
    bomLines,
    meta: {
      valveType: spec.label,
      size: cleanSize,
      pressureClass: cleanClass,
      endConnection: cleanEnd,
      rmWeightKgPerPc: rawBarWeight,
      totalRoutingDays,
      routingSteps,
    },
  };
}

function guessUom(name: string): string {
  const up = name.toUpperCase();
  if (
    up.includes('[KG]') ||
    up.includes('ROUND BAR') ||
    up.includes('BILLET') ||
    up.includes('SCRAP') ||
    up.includes('BHUKKI')
  ) {
    return 'KGS';
  }
  return 'NOS';
}

function guessSourceType(name: string): string {
  const up = name.toUpperCase();
  if (up.includes('ROUND BAR') || up.includes('FORGING') || up.includes('CASTING') || up.includes('BILLET')) {
    return 'RAW_MATERIAL';
  }
  if (up.includes('BOX') || up.includes('CRATE') || up.includes('PACKING')) {
    return 'PACKING_MATERIAL';
  }
  if (up.includes('BODY') || up.includes('BONNET') || up.includes('SFG')) {
    return 'SEMI_FINISH';
  }
  if (
    up.includes('BOLT') ||
    up.includes('GASKET') ||
    up.includes('SPRING') ||
    up.includes('PTFE') ||
    up.includes('HANDLE')
  ) {
    return 'CONSUMABLE';
  }
  return 'UNCATALOGED';
}

export function explodeItemBomRecursive(
  rootItem: ItemRecord | null,
  rootItemName: string,
  orderQty: number,
  allItems: ItemRecord[]
): ExplodedBomComponent[] {
  const qty = Math.max(0, Number(orderQty) || 0);
  if (qty <= 0) return [];
  const itemByName = new Map<string, ItemRecord>();
  allItems.forEach((it) => itemByName.set(it.itemName.trim().toLowerCase(), it));
  const resolvedRoot = rootItem || itemByName.get(rootItemName.trim().toLowerCase()) || null;
  if (!resolvedRoot) return [];

  const collected: ExplodedBomComponent[] = [];

  const visit = (item: ItemRecord, multiplier: number, level: number, path: Set<string>) => {
    const key = item.itemName.trim().toLowerCase();
    if (path.has(key) || level > 5) return;
    const nextPath = new Set(path);
    nextPath.add(key);

    const groups = parseGroupNames(item.groupName);
    groups.forEach((grpName) => {
      const grp = allItems.find(
        (i) => i.itemType === 'PRODUCT_GROUP' && i.itemName.toLowerCase() === grpName.toLowerCase()
      );
      if (grp) {
        parseBomLines(grp.bomSummary).forEach((line) => {
          const lineQty = Math.max(0, Number(line.qty) || 1) * multiplier;
          const child = itemByName.get(line.itemName.trim().toLowerCase()) || null;
          collected.push({
            itemName: line.itemName,
            item: child,
            requiredQty: round2(lineQty),
            uom: child?.uom || guessUom(line.itemName),
            level,
            sourceType: child?.itemType || guessSourceType(line.itemName),
            parentName: grp.itemName,
          });
          if (child && (parseBomLines(child.bomSummary).length > 0 || parseGroupNames(child.groupName).length > 0)) {
            visit(child, lineQty, level + 1, nextPath);
          }
        });
      }
    });

    parseBomLines(item.bomSummary).forEach((line) => {
      const lineQty = Math.max(0, Number(line.qty) || 1) * multiplier;
      const child = itemByName.get(line.itemName.trim().toLowerCase()) || null;
      collected.push({
        itemName: line.itemName,
        item: child,
        requiredQty: round2(lineQty),
        uom: child?.uom || guessUom(line.itemName),
        level,
        sourceType: child?.itemType || guessSourceType(line.itemName),
        parentName: item.itemName,
      });
      if (child && (parseBomLines(child.bomSummary).length > 0 || parseGroupNames(child.groupName).length > 0)) {
        visit(child, lineQty, level + 1, nextPath);
      }
    });
  };

  visit(resolvedRoot, qty, 1, new Set<string>());

  const merged = new Map<string, ExplodedBomComponent>();
  collected.forEach((c) => {
    const k = c.itemName.trim().toLowerCase();
    const prev = merged.get(k);
    if (!prev) {
      merged.set(k, c);
    } else {
      merged.set(k, { ...prev, requiredQty: round2(prev.requiredQty + c.requiredQty) });
    }
  });
  return Array.from(merged.values());
}

export { VALVE_LIFECYCLE_CATALOG, findValveLifecycleSpec, resolveDynamicProcessSteps } from '../lib/valveLifecycleEngine';

