import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import test from 'node:test';
import { FixedDecimal } from '../src/lib/fixedDecimal';
import { evaluateMultiLevelBomRollup } from '../src/lib/bomRollupEngine';
import { parseBomLines, serializeBomLines } from '../src/lib/phase3Engines';
import { validateValveBom } from '../src/lib/itemValidation';
import type { BomDefinitionRecord, ItemRecord } from '../src/types/erp';

interface GoldenFixtureFile {
  schemaVersion: number;
  cases: Array<{
    id: string;
    description: string;
    rootItemName: string;
    rootQty: number;
    maxDepth: number;
    items: Array<Partial<ItemRecord> & { id: string; itemCode: string; itemName: string }>;
    bomDefinitions: Array<Partial<BomDefinitionRecord> & { id: string; parentItemName: string; bomLinesJson: string }>;
    expected: {
      hasCycle: boolean;
      cyclePaths: string[][];
      isDepthTruncated: boolean;
      materialCost: number;
      insideProcessCost: number;
      subcontractProcessCost: number;
      totalProcessCost: number;
      totalCost: number;
      unitCost: number;
      netWeightKg: number;
      grossWeightKg: number;
      unitNetWeightKg: number;
      unitGrossWeightKg: number;
      flattenedCount: number;
      routingGroupCount: number;
      requiredWarningCodes?: string[];
      flattenedAssertions?: Array<{
        itemName: string;
        occurrenceCount: number;
        totalNetQty: number;
        totalEffectiveQty: number;
        totalMaterialCost: number;
      }>;
    };
  }>;
}

function loadGoldenFixture(): GoldenFixtureFile {
  const candidates = [
    path.resolve(process.cwd(), '../shared/bom_rollup_golden.json'),
    path.resolve(process.cwd(), 'shared/bom_rollup_golden.json'),
  ];
  const found = candidates.find((p) => fs.existsSync(p));
  if (!found) {
    throw new Error(`Could not locate shared/bom_rollup_golden.json from ${process.cwd()}`);
  }
  return JSON.parse(fs.readFileSync(found, 'utf8')) as GoldenFixtureFile;
}

function toFullItem(raw: Partial<ItemRecord> & { id: string; itemCode: string; itemName: string }): ItemRecord {
  return {
    id: raw.id,
    itemType: raw.itemType || 'RAW_MATERIAL',
    itemCode: raw.itemCode,
    itemName: raw.itemName,
    category: raw.category || 'Valves',
    groupName: raw.groupName || '',
    customerName: raw.customerName || '',
    enquiryStatus: 'EXISTING',
    materialGrade: raw.materialGrade || '',
    uom: raw.uom || 'NOS',
    hsnCode: raw.hsnCode || '84818030',
    gstPercent: 18,
    price: raw.price ?? 0,
    weightKg: raw.weightKg ?? 0,
    minStockQty: 0,
    stockQty: 0,
    wipQty: 0,
    demandQty: 0,
    poQty: 0,
    pendingQcQty: 0,
    mfgStatus: 'Inhouse',
    makeBrand: 'GVPL',
    packingType: 'Box',
    bomSummary: '',
    imageThumb: '',
    remark: '',
    memberUids: [],
    createdBy: 'test',
  };
}

function toFullBom(
  raw: Partial<BomDefinitionRecord> & { id: string; parentItemName: string; bomLinesJson: string }
): BomDefinitionRecord {
  return {
    id: raw.id,
    parentItemId: raw.parentItemId || '',
    parentItemCode: raw.parentItemCode || '',
    parentItemName: raw.parentItemName,
    drawingNo: raw.drawingNo || 'DWG-001',
    drawingRev: raw.drawingRev || 'R0',
    revisionDate: raw.revisionDate || '01-01-2027',
    bomLinesJson: raw.bomLinesJson,
    workbenchJson: raw.workbenchJson || '',
    totalEstCost: raw.totalEstCost ?? 0,
    status: raw.status || 'ACTIVE',
    remark: raw.remark || '',
    memberUids: [],
    createdBy: 'test',
  };
}

test('FixedDecimal performs exact base-10 arithmetic and HALF_UP rounding', () => {
  const sum = FixedDecimal.from(0.1).add(FixedDecimal.from(0.2));
  assert.equal(sum.toFixed(1), '0.3');
  assert.equal(FixedDecimal.from('0.015').toNumber(2), 0.02);
  assert.equal(FixedDecimal.from('1.0005').toNumber(3), 1.001);
  assert.equal(FixedDecimal.from('-1.005').toNumber(2), -1.01);
  assert.equal(FixedDecimal.from(1).div(3, 6).toFixed(6), '0.333333');
});

test('Multi-level BOM rollup matches every Golden JSON fixture case bit-for-bit', () => {
  const golden = loadGoldenFixture();
  assert.ok(golden.cases.length >= 6);

  for (const tc of golden.cases) {
    const items = tc.items.map(toFullItem);
    const boms = tc.bomDefinitions.map(toFullBom);
    const report = evaluateMultiLevelBomRollup({
      rootItemName: tc.rootItemName,
      rootQty: tc.rootQty,
      items,
      bomDefinitions: boms,
      maxDepth: tc.maxDepth,
    });

    assert.equal(report.hasCycle, tc.expected.hasCycle, `${tc.id}: hasCycle`);
    assert.deepEqual(report.cyclePaths, tc.expected.cyclePaths, `${tc.id}: cyclePaths`);
    assert.equal(report.isDepthTruncated, tc.expected.isDepthTruncated, `${tc.id}: isDepthTruncated`);
    assert.equal(report.materialCost, tc.expected.materialCost, `${tc.id}: materialCost`);
    assert.equal(report.insideProcessCost, tc.expected.insideProcessCost, `${tc.id}: insideProcessCost`);
    assert.equal(report.subcontractProcessCost, tc.expected.subcontractProcessCost, `${tc.id}: subcontractProcessCost`);
    assert.equal(report.totalProcessCost, tc.expected.totalProcessCost, `${tc.id}: totalProcessCost`);
    assert.equal(report.totalCost, tc.expected.totalCost, `${tc.id}: totalCost`);
    assert.equal(report.unitCost, tc.expected.unitCost, `${tc.id}: unitCost`);
    assert.equal(report.netWeightKg, tc.expected.netWeightKg, `${tc.id}: netWeightKg`);
    assert.equal(report.grossWeightKg, tc.expected.grossWeightKg, `${tc.id}: grossWeightKg`);
    assert.equal(report.unitNetWeightKg, tc.expected.unitNetWeightKg, `${tc.id}: unitNetWeightKg`);
    assert.equal(report.unitGrossWeightKg, tc.expected.unitGrossWeightKg, `${tc.id}: unitGrossWeightKg`);
    assert.equal(report.flattenedMaterials.length, tc.expected.flattenedCount, `${tc.id}: flattenedCount`);
    assert.equal(report.routingGroups.length, tc.expected.routingGroupCount, `${tc.id}: routingGroupCount`);

    const nodeIds = report.flatNodes.map((n) => n.nodeId);
    assert.equal(new Set(nodeIds).size, nodeIds.length, `${tc.id}: nodeIds must be unique`);

    for (const code of tc.expected.requiredWarningCodes || []) {
      assert.ok(
        report.warnings.some((w) => w.code === code),
        `${tc.id}: expected warning ${code}`
      );
    }

    for (const fa of tc.expected.flattenedAssertions || []) {
      const match = report.flattenedMaterials.find((r) => r.itemName === fa.itemName);
      assert.ok(match, `${tc.id}: missing flattened row ${fa.itemName}`);
      assert.equal(match.occurrenceCount, fa.occurrenceCount, `${tc.id}: ${fa.itemName} occurrenceCount`);
      assert.equal(match.totalNetQty, fa.totalNetQty, `${tc.id}: ${fa.itemName} totalNetQty`);
      assert.equal(match.totalEffectiveQty, fa.totalEffectiveQty, `${tc.id}: ${fa.itemName} totalEffectiveQty`);
      assert.equal(match.totalMaterialCost, fa.totalMaterialCost, `${tc.id}: ${fa.itemName} totalMaterialCost`);
    }
  }
});

test('BOM line scrapAllowancePct and unitWeightKg serialize round-trip and validate cleanly', () => {
  const json = serializeBomLines([
    {
      partCode: 'RM-01',
      partName: 'WCB Body Casting',
      componentType: 'RAW_MATERIAL',
      materialGrade: 'WCB',
      qtyPerValve: 2,
      uom: 'NOS',
      unitCost: 500,
      stageUsed: 'Machining',
      remark: '',
      scrapAllowancePct: 10,
      unitWeightKg: 250,
      weightUom: 'G',
    },
  ]);
  const parsed = parseBomLines(json);
  assert.equal(parsed.length, 1);
  assert.equal(parsed[0].scrapAllowancePct, 10);
  assert.equal(parsed[0].unitWeightKg, 250);
  assert.equal(parsed[0].weightUom, 'G');

  const valid = validateValveBom({
    parentItemName: 'Gate Valve',
    parentItemCode: 'FG-01',
    drawingNo: 'DWG-SC-01',
    drawingRev: 'R0',
    status: 'ACTIVE',
    remark: '',
    lines: parsed,
    existingBoms: [],
  });
  assert.equal(valid.isValid, true);
  assert.equal(valid.normalized.totalEstCost, 1100);

  const invalid = validateValveBom({
    parentItemName: 'Gate Valve',
    parentItemCode: 'FG-01',
    drawingNo: 'DWG-SC-02',
    drawingRev: 'R0',
    status: 'ACTIVE',
    remark: '',
    lines: [
      {
        partCode: 'RM-02',
        partName: 'Bad Line',
        componentType: 'RAW_MATERIAL',
        materialGrade: '',
        qtyPerValve: 1,
        uom: 'NOS',
        unitCost: 100,
        stageUsed: 'Cutting',
        remark: '',
        scrapAllowancePct: 120,
        unitWeightKg: -5,
      },
    ],
    existingBoms: [],
  });
  assert.equal(invalid.isValid, false);
});

