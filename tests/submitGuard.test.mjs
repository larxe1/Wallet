import test from 'node:test';
import assert from 'node:assert/strict';
import { createSubmitGuard } from '../src/utils/submitGuard.js';

test('createSubmitGuard executes only once across rapid concurrent taps', { timeout: 10_000 }, async () => {
  const guard = createSubmitGuard();
  let calls = 0;
  let resolveFirst;

  const task = () =>
    new Promise((resolve) => {
      calls += 1;
      resolveFirst = () => resolve('saved');
    });

  const p1 = guard.run(task);
  assert.equal(guard.isInFlight, true);

  const p2 = guard.run(task);
  const p3 = guard.run(task);

  const [r2, r3] = await Promise.all([p2, p3]);
  assert.equal(r2.skipped, true);
  assert.equal(r3.skipped, true);
  assert.equal(calls, 1);

  resolveFirst();
  const r1 = await p1;
  assert.deepEqual(r1, { skipped: false, value: 'saved' });
  assert.equal(guard.isInFlight, false);

  // Subsequent tap after completion succeeds normally
  const r4 = await guard.run(async () => {
    calls += 1;
    return 'second';
  });
  assert.deepEqual(r4, { skipped: false, value: 'second' });
  assert.equal(calls, 2);
});

test('createSubmitGuard releases lock when task throws', { timeout: 10_000 }, async () => {
  const guard = createSubmitGuard();
  await assert.rejects(
    () =>
      guard.run(async () => {
        throw new Error('network failed');
      }),
    /network failed/,
  );
  assert.equal(guard.isInFlight, false);

  const retry = await guard.run(async () => 'recovered');
  assert.deepEqual(retry, { skipped: false, value: 'recovered' });
});
