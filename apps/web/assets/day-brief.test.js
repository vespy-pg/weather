import test from 'node:test';
import assert from 'node:assert/strict';
import {adjacentForecastDate, aggregate, currentDayMinutes, dateAtTimelinePosition, daylightComparison, moonDay, moonPhase, pointsForDate, sunPeakFractions} from './day-brief.js';

test('selects the day represented by a settled timeline position', () => {
  const points = [
    {timestamp: '2026-09-20T22:00'},
    {timestamp: '2026-09-20T23:00'},
    {timestamp: '2026-09-21T00:00'}
  ];
  assert.equal(dateAtTimelinePosition(points, 1), '2026-09-20');
  assert.equal(dateAtTimelinePosition(points, 2), '2026-09-21');
  assert.equal(pointsForDate(points, '2026-09-20').length, 2);
});

test('moves between forecast days only within the available range', () => {
  const dates = ['2026-09-20', '2026-09-21', '2026-09-22'];
  assert.equal(adjacentForecastDate(dates, dates[1], -1), dates[0]);
  assert.equal(adjacentForecastDate(dates, dates[1], 1), dates[2]);
  assert.equal(adjacentForecastDate(dates, dates[0], -1), null);
  assert.equal(adjacentForecastDate(dates, dates[2], 1), null);
});

test('positions both sky markers on the current local day, including overnight', () => {
  const args = ['2026-06-21', 'Europe/Warsaw'];
  assert.equal(currentDayMinutes(...args, new Date('2026-06-21T10:00:00Z')), 720);
  assert.equal(currentDayMinutes(...args, new Date('2026-06-20T22:00:00Z')), 0);
  assert.equal(currentDayMinutes(...args, new Date('2026-06-21T22:00:00Z')), null);
});

test('estimates local lunar altitude, azimuth and crossings on either side of midnight', () => {
  // Reference for Warsaw: https://www.timeanddate.com/moon/poland/warsaw?month=12
  const orbit = moonDay('2026-12-18', 52.23, 21.01, 'Europe/Warsaw');
  assert.ok(Math.abs(orbit.set.minute - 27) <= 5 && Math.abs(orbit.set.azimuth - 278) <= 3);
  assert.ok(Math.abs(orbit.rise.minute - 701) <= 5 && Math.abs(orbit.rise.azimuth - 77) <= 3);
  assert.ok(Math.abs(orbit.highest.altitude - 46.7) <= 1);
  assert.ok(orbit.samples[0].altitude > 0);
});

test('draws the selected solar arc close to the shortest or longest arc near each solstice', () => {
  for (const [date, expected] of [['2026-12-18', 0], ['2026-06-18', 2]]) {
    const peaks = sunPeakFractions(daylightComparison(date, 52.23, null), 52.23);
    assert.ok(Math.abs(peaks[1] - peaks[expected]) < .02);
    assert.ok(peaks[2] > .8);
  }
});

test('aggregates only available numeric readings', () => {
  assert.equal(aggregate([null, 2, 4]), 3);
  assert.equal(aggregate([null, 2, 4], 'maximum'), 4);
  assert.equal(aggregate([null, 2, 4], 'sum'), 6);
});

test('keeps daylight estimates finite at the equator and near the poles', () => {
  [0, 89.9, -89.9].forEach(latitude => {
    const result = daylightComparison('2026-06-21', latitude, null);
    Object.values(result).forEach(value => assert.equal(Number.isFinite(value), true));
    assert.ok(result.current >= 0 && result.current <= 86400);
  });
});

test('returns a stable normalized moon phase', () => {
  const phase = moonPhase('2026-09-20');
  assert.ok(phase >= 0 && phase < 1);
  assert.equal(phase, moonPhase('2026-09-20'));
});
