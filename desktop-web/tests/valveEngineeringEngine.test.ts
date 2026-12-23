import assert from 'node:assert/strict';
import test from 'node:test';
import {
  ASME_B16_5_FLANGES,
  calculateApi598,
  calculateGst,
  calculateLiquidFlowSizing,
  calculateValveCosting,
  calculateWeight,
  cvToKv,
  GVPL_VALVE_TYPES,
  kvToCv,
} from '../src/lib/valveEngineeringEngine';

test('rejects hollow pipe and flange ring when ID >= OD', () => {
  const eq = calculateWeight('HOLLOW_PIPE', 7.85, 50, 50, 1000, 1, 100, 5);
  assert.equal(eq.valid, false);
  assert.ok(eq.errors.some((e) => e.includes('Inner bore ID')));

  const larger = calculateWeight('FLANGE_RING', 8.0, 100, 120, 25, 2, 340, 5);
  assert.equal(larger.valid, false);
});

test('computes round bar net, gross with wastage, and RM cost', () => {
  const res = calculateWeight('ROUND_BAR', 7.85, 50, 0, 1000, 2, 100, 10);
  assert.equal(res.valid, true);
  assert.ok(Math.abs(res.unitNetKg - 15.413) < 0.01);
  assert.ok(Math.abs(res.unitGrossKg - res.unitNetKg * 1.1) < 0.001);
  assert.ok(Math.abs(res.totalMaterialCost - res.unitGrossKg * 200) < 0.01);
});

test('aligns exact ASME B16.34 and API 598 Table 4 & Table 6', () => {
  const cs800 = calculateApi598('800#', 'GRP_1_1', '8"', 'NON_CHECK', 'METAL');
  assert.equal(cs800.cwpBar, 136.2);
  assert.ok(Math.abs(cs800.shellHydroBar - 204.3) < 0.01);
  assert.ok(Math.abs(cs800.seatHydroBar - 149.82) < 0.01);
  assert.equal(cs800.shellDurationSec, 120);
  assert.equal(cs800.backseatDurationSec, 60);
  assert.equal(cs800.closureDurationSec, 120);
  assert.equal(cs800.closureLiquidLeakageDropsPerMin, 20);
  assert.equal(cs800.closureGasLeakageBubblesPerMin, 40);

  const chk16 = calculateApi598('300#', 'GRP_2_2', '16"', 'CHECK', 'RESILIENT');
  assert.equal(chk16.cwpBar, 49.6);
  assert.equal(chk16.shellDurationSec, 300);
  assert.equal(chk16.backseatHydroBar, null);
  assert.equal(chk16.closureDurationSec, 120);
  assert.equal(chk16.closureLiquidLeakageDropsPerMin, 0);

  const gate16 = calculateApi598('150#', 'GRP_2_8', '16"', 'NON_CHECK', 'METAL');
  assert.equal(gate16.cwpBar, 20.0);
  assert.equal(gate16.closureLiquidLeakageDropsPerMin, 32);
  assert.equal(gate16.closureGasLeakageBubblesPerMin, 64);
});

test('computes Gross Margin vs Markup accurately and enforces GST splits', () => {
  const m = calculateValveCosting({
    rmCostPerUnit: 600,
    machiningCostPerUnit: 250,
    trimTestingCostPerUnit: 150,
    overheadPct: 0,
    pricingPct: 20,
    pricingMode: 'MARGIN',
    qty: 10,
    gstPct: 18,
    taxSplitMode: 'LOCAL',
  });
  assert.equal(m.valid, true);
  assert.ok(Math.abs(m.sellUnitPrice - 1250) < 0.01);
  assert.ok(Math.abs(m.effectiveMarginPct - 20) < 0.01);
  assert.ok(Math.abs(m.effectiveMarkupPct - 25) < 0.01);
  assert.equal(m.cgstAmount, m.sgstAmount);

  const mk = calculateValveCosting({
    rmCostPerUnit: 1000,
    machiningCostPerUnit: 0,
    trimTestingCostPerUnit: 0,
    overheadPct: 0,
    pricingPct: 20,
    pricingMode: 'MARKUP',
    qty: 1,
    gstPct: 18,
    taxSplitMode: 'INTERSTATE',
  });
  assert.ok(Math.abs(mk.sellUnitPrice - 1200) < 0.01);
  assert.ok(Math.abs(mk.igstAmount - 216) < 0.01);

  const bad = calculateValveCosting({
    rmCostPerUnit: 1000,
    machiningCostPerUnit: 0,
    trimTestingCostPerUnit: 0,
    overheadPct: 0,
    pricingPct: 100,
    pricingMode: 'MARGIN',
    qty: 1,
    gstPct: 18,
    taxSplitMode: 'LOCAL',
  });
  assert.equal(bad.valid, false);
});

test('computes Cv/Kv flow sizing, GST, and catalog integrity', () => {
  assert.ok(Math.abs(cvToKv(100) - 86.5) < 0.01);
  assert.ok(Math.abs(kvToCv(86.5) - 100) < 0.01);

  const sizing = calculateLiquidFlowSizing(100, 'GPM', 1.0, 4.0, false, '2"');
  assert.equal(sizing.valid, true);
  assert.ok(Math.abs(sizing.requiredCv - 50) < 0.1);

  const gstIncl = calculateGst(1180, 18, false, 'INTERSTATE');
  assert.ok(Math.abs(gstIncl.taxableValue - 1000) < 0.01);
  assert.ok(Math.abs(gstIncl.igstAmount - 180) < 0.01);

  assert.equal(GVPL_VALVE_TYPES.length, 34);
  assert.ok(ASME_B16_5_FLANGES.length >= 42);
});
