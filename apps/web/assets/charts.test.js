import test from 'node:test';
import assert from 'node:assert/strict';
import {drawForecastSky, drawWeatherChart} from './charts.js';

function forecastCanvas() {
  const fills = [];
  const fillRects = [];
  const labels = [];
  const vertices = [];
  const dots = [];
  const context = {
    arc(...values) { dots.push(values); },
    beginPath() {},
    bezierCurveTo() {},
    clearRect() {},
    clip() {},
    closePath() {},
    createLinearGradient() { return {addColorStop() {}}; },
    fill() { fills.push(this.fillStyle); },
    fillRect(...values) { fillRects.push(values); },
    fillText(text, x, y) { labels.push({text, color: this.fillStyle, x, y}); },
    lineTo(...values) { vertices.push(values); },
    measureText(text) { return {width: text.length * 6}; },
    moveTo() {},
    quadraticCurveTo() {},
    rect() {},
    restore() {},
    save() {},
    scale() {},
    setLineDash() {},
    stroke() {},
    strokeText() {}
  };
  const canvas = {
    getBoundingClientRect() { return {width: 100, height: 100}; },
    getContext() { return context; }
  };
  return {canvas, fills, fillRects, labels, vertices, dots};
}

test('keeps the warmer hour on the curve when a colder hour is labeled in the same column', () => {
  const {canvas, labels, vertices, dots} = forecastCanvas();
  globalThis.window = {devicePixelRatio: 1};
  globalThis.document = {documentElement: {dataset: {theme: 'dark'}}};
  globalThis.getComputedStyle = () => ({getPropertyValue: () => ''});
  drawWeatherChart(canvas, [{temperature: 6}, {temperature: 14}], [], {
    timeline: true,
    interactive: false,
    rightPadding: 0,
    columnCount: 1,
    hourlyColumns: [{start: 0, center: .25}, {start: .5, center: .75}],
    temperatureLabelIndices: [0],
    temperatureRange: {minimum: 0, maximum: 20}
  });
  assert.ok(vertices.some(([x, y]) => x === 25 && y === 70));
  assert.ok(vertices.some(([x, y]) => x === 75 && Math.abs(y - 30) < .001));
  assert.deepEqual(dots.map(([x, y]) => [x, y]), [[25, 70]]);
  assert.deepEqual(labels, []);

  drawForecastSky(canvas, [{timestamp: '2026-09-15T12:00', temperature: 10}], [], {
    showDayLabels: false,
    showHours: false,
    rightPadding: 0,
    temperatureY: 40,
    temperatureLabels: [{value: 6, column: .25}, {value: 14, column: .75}]
  });
  assert.deepEqual(labels.map(({text, x, y}) => [text, x, y]), [['6°', 25, 40], ['14°', 75, 40]]);
});

test('centers lower-zoom hours and temperatures from the same sample in each group', () => {
  const {canvas, labels} = forecastCanvas();
  globalThis.window = {devicePixelRatio: 1};
  globalThis.document = {documentElement: {dataset: {theme: 'dark'}}};
  globalThis.getComputedStyle = () => ({getPropertyValue: () => ''});
  drawForecastSky(canvas, [
    {timestamp: '2026-09-15T00:00', temperature: 6, groupHours: 4},
    {timestamp: '2026-09-15T04:00', temperature: 14, groupHours: 4},
    {timestamp: '2026-09-15T08:00', temperature: null, groupHours: 4}
  ], [], {
    headerSamples: [
      {timestamp: '2026-09-15T01:00', temperature: -12},
      {timestamp: '2026-09-15T04:00', temperature: 3},
      {timestamp: '2026-09-15T08:00', temperature: null}
    ],
    rightPadding: 10,
    showDayLabels: false,
    temperatureY: 40
  });
  assert.deepEqual(labels.map(({text, x, y}) => [text, x, y]), [
    ['01', 15, 24], ['-12°', 15, 40],
    ['04', 45, 24], ['3°', 45, 40],
    ['08', 75, 24]
  ]);
});

function drawWithPrecipitationLane(precipitationLaneTop) {
  const {canvas, fillRects} = forecastCanvas();
  globalThis.window = {devicePixelRatio: 1};
  globalThis.document = {documentElement: {dataset: {theme: 'dark'}}};
  globalThis.getComputedStyle = () => ({getPropertyValue: () => ''});
  drawForecastSky(canvas, [{
    timestamp: '2026-09-15T12:00',
    cloudCover: null,
    precipitationProbability: 0,
    weatherCode: 0
  }], [], {
    precipitationLaneTop,
    rightPadding: 0,
    showDayLabels: false,
    showHourlyTemperatures: false,
    showHours: false
  });
  return fillRects;
}

test('does not paint a precipitation lane over the complete sky when its position is null', () => {
  const fillRects = drawWithPrecipitationLane(null);
  assert.equal(fillRects.filter(values => values.join(',') === '0,0,100,100').length, 1);
  assert.deepEqual(drawWithPrecipitationLane(60).at(-1), [0, 60, 100, 40]);
});

test('draws precipitation icons only for positive amounts with a known type', () => {
  globalThis.window = {devicePixelRatio: 1};
  globalThis.document = {documentElement: {dataset: {theme: 'dark'}}};
  globalThis.getComputedStyle = () => ({getPropertyValue: () => ''});

  const cases = [
    [{precipitation: 0, precipitationProbability: 44, weatherCode: 3}, []],
    [{precipitation: 0, precipitationProbability: 80, weatherCode: 71}, []],
    [{precipitation: 0.2, weatherCode: 3}, []],
    [{precipitation: 0.2, precipitationProbability: 0, weatherCode: 61}, ['rain']],
    [{precipitation: 0.2, weatherCode: 3, rain: 0.2}, ['rain']],
    [{precipitation: 0.2, weatherCode: 3, snowfall: 0.4}, ['snow']],
    [{precipitation: 0.2, weatherCode: 71}, ['snow']],
    [{precipitation: 1.5, weatherCode: 73, rain: 0.7, snowfall: 0.56}, ['rain', 'snow']],
    [{precipitation: 1.5, weatherCode: 61, rain: 0.7, snowfall: 0.56}, ['rain', 'snow']],
    [{precipitation: 0.2, weatherCode: 96}, ['hail']]
  ];
  for (const [point, expected] of cases) {
    const {canvas, fills, labels} = forecastCanvas();
    drawForecastSky(canvas, [{timestamp: '2026-11-27T06:00', ...point}], [], {
      showDayLabels: false,
      showHourlyTemperatures: false,
      showHours: false
    });
    const icons = [];
    if (fills.includes('#58a6ff')) icons.push('rain');
    if (labels.some(({text}) => text === '❄')) icons.push('snow');
    if (fills.includes('#e9f7ff')) icons.push('hail');
    assert.deepEqual(icons, expected, JSON.stringify(point));
  }
});

test('caps canvas resolution on very high density displays', () => {
  const {canvas} = forecastCanvas();
  globalThis.window = {devicePixelRatio: 4};
  globalThis.document = {documentElement: {dataset: {theme: 'dark'}}};
  globalThis.getComputedStyle = () => ({getPropertyValue: () => ''});
  drawForecastSky(canvas, [{
    timestamp: '2026-09-15T12:00',
    cloudCover: 0,
    precipitationProbability: 0,
    weatherCode: 0
  }], [], {showDayLabels: false, showHourlyTemperatures: false, showHours: false});
  assert.equal(canvas.width, 200);
  assert.equal(canvas.height, 200);
});

test('labels the actual current day as today and keeps all day names neutral', () => {
  const {canvas, labels} = forecastCanvas();
  canvas.getBoundingClientRect = () => ({width: 600, height: 100});
  globalThis.window = {devicePixelRatio: 1};
  globalThis.document = {documentElement: {dataset: {theme: 'dark'}}};
  globalThis.getComputedStyle = () => ({getPropertyValue: property => property === '--orange' ? '#ff8800' : ''});
  drawForecastSky(canvas, [
    {timestamp: '2026-09-14T12:00', cloudCover: 0, precipitationProbability: 0, weatherCode: 0},
    {timestamp: '2026-09-15T12:00', cloudCover: 0, precipitationProbability: 0, weatherCode: 0},
    {timestamp: '2026-09-16T12:00', cloudCover: 0, precipitationProbability: 0, weatherCode: 0}
  ], [], {
    currentTimestamp: '2026-09-15T18:30',
    fullDayLabels: true,
    showDates: true,
    showHours: false,
    showHourlyTemperatures: false
  });
  const dayLabels = labels.filter(label => /MONDAY|TODAY|WEDNESDAY/.test(label.text));
  assert.match(dayLabels[0].text, /MONDAY.*SEP.*14/);
  assert.notEqual(dayLabels[0].color, '#ff8800');
  assert.equal(dayLabels[1].text, 'TODAY');
  assert.notEqual(dayLabels[1].color, '#ff8800');
  assert.match(dayLabels[2].text, /WEDNESDAY.*SEP.*16/);
  assert.notEqual(dayLabels[2].color, '#ff8800');
});
