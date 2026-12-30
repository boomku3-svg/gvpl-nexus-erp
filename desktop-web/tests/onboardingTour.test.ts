import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildTourSteps,
  nextStepIndex,
  parseCompletedUids,
  prevStepIndex,
  resolveTourProfile,
  type OnboardingTourProfile,
} from '../src/lib/onboardingTour.ts';

test('resolveTourProfile maps admin and department roles with Android parity', () => {
  assert.equal(resolveTourProfile('staff', 'Store', true), 'ADMIN');
  assert.equal(resolveTourProfile('Admin', ''), 'ADMIN');
  assert.equal(resolveTourProfile('staff', 'Warehouse & Store'), 'STORE');
  assert.equal(resolveTourProfile('operator', 'Machining Shop'), 'PRODUCTION');
  assert.equal(resolveTourProfile('staff', 'QC & NDT Testing'), 'QUALITY');
  assert.equal(resolveTourProfile('staff', 'Finance & GST Billing'), 'ACCOUNTS');
  assert.equal(resolveTourProfile('viewer', 'Dispatch Coordination'), 'GENERAL');
});

test('buildTourSteps returns 4-5 unique industrial steps per profile with zero emojis', () => {
  const profiles: OnboardingTourProfile[] = [
    'ADMIN',
    'STORE',
    'PRODUCTION',
    'QUALITY',
    'ACCOUNTS',
    'GENERAL',
  ];
  for (const profile of profiles) {
    const steps = buildTourSteps(profile);
    assert.ok(steps.length >= 4 && steps.length <= 5, `Unexpected step count for ${profile}`);
    assert.equal(new Set(steps.map((s) => s.id)).size, steps.length);
    for (const s of steps) {
      assert.ok(s.title.trim().length > 0);
      assert.ok(s.description.trim().length > 0);
      assert.ok(s.actionLabel.trim().length > 0);
      assert.ok(s.shortcutHint.trim().length > 0);
      // Verify no extended pictographic emojis exist
      assert.equal(/\p{Extended_Pictographic}/u.test(s.title + s.description + s.shortcutHint), false);
    }
  }
  assert.equal(buildTourSteps('ADMIN')[1].targetDestination, 'USER_MASTER');
});

test('step navigation bounds clamp safely', () => {
  assert.equal(prevStepIndex(0), 0);
  assert.equal(prevStepIndex(2), 1);
  assert.equal(nextStepIndex(0, 4), 1);
  assert.equal(nextStepIndex(3, 4), 3);
  assert.equal(nextStepIndex(2, 0), 0);
});

test('parseCompletedUids handles JSON arrays and legacy CSV strings', () => {
  assert.deepEqual(parseCompletedUids('["u2","u1","u1"," "]'), ['u2', 'u1']);
  assert.deepEqual(parseCompletedUids('u1, u2, , u1'), ['u1', 'u2']);
  assert.deepEqual(parseCompletedUids(''), []);
});
