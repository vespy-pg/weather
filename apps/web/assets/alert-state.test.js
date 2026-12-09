import assert from 'node:assert/strict';
import test from 'node:test';
import {createAlertState} from './alert-state.js';

const alert = {id: 'warning-1', source: 'IMGW', headline: 'Dense fog'};
function memoryStorage() {
  const values = new Map();
  return {getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value)};
}

test('remembers a dismissed warning across reloads and translated headlines', () => {
  const storage = memoryStorage();
  const state = createAlertState(() => storage);
  assert.equal(state.view(alert), 'expanded');
  state.dismiss(alert);
  assert.equal(state.view(alert), 'collapsed');
  const reloaded = createAlertState(() => storage);
  assert.equal(reloaded.view({...alert, headline: 'Updated translation'}), 'collapsed');
  assert.equal(reloaded.view({...alert, id: 'warning-2'}), 'expanded');
  assert.equal(reloaded.view(alert), 'collapsed');
});

test('reopens on request without forgetting the dismissal on the next reload', () => {
  const storage = memoryStorage();
  const state = createAlertState(() => storage);
  state.dismiss(alert);
  state.expand(alert);
  assert.equal(state.view(alert), 'expanded');
  assert.equal(createAlertState(() => storage).view(alert), 'collapsed');
  state.dismiss(alert);
  assert.equal(state.view(alert), 'collapsed');
});

test('disabled alerts hide expanded and dismissed warnings', () => {
  const state = createAlertState(() => memoryStorage());
  assert.equal(state.view(null), 'hidden');
  assert.equal(state.view(alert, false), 'hidden');
  state.dismiss(alert);
  assert.equal(state.view(alert, false), 'hidden');
  state.expand(alert);
  assert.equal(state.view(alert, false), 'hidden');
});

test('keeps dismissal working for this session when browser storage is blocked or corrupt', () => {
  for (const storage of [() => { throw new Error('Blocked'); }, () => ({getItem: () => '{', setItem: () => { throw new Error('Quota'); }})]) {
    const state = createAlertState(storage);
    state.dismiss(alert);
    assert.equal(state.view(alert), 'collapsed');
    state.expand(alert);
    assert.equal(state.view(alert), 'expanded');
  }
});

test('shares dismissals between active instances and distinguishes warnings without IDs', () => {
  const storage = memoryStorage();
  const first = createAlertState(() => storage);
  const second = createAlertState(() => storage);
  const fallback = {headline: 'Fog', expires: '2026-11-06T12:00:00Z'};
  first.dismiss(fallback);
  assert.equal(second.view(fallback), 'collapsed');
  assert.equal(second.view({...fallback, expires: '2026-11-07T12:00:00Z'}), 'expanded');
});
