import {numericValue} from './components.js';

const HOUR_GROUPS = new Map([
  [.25, 12],
  [.3, 6],
  [.5, 4],
  [.75, 3],
  [1, 2],
  [2, 1]
]);

const WEATHER_SEVERITY = new Map([
  [99, 12], [96, 11], [95, 10],
  [82, 9], [86, 9], [75, 9], [67, 9],
  [81, 8], [65, 8], [85, 8], [73, 8], [57, 8],
  [80, 7], [63, 7], [71, 7], [66, 7], [56, 7],
  [55, 6], [53, 5], [51, 4],
  [48, 3], [45, 2], [3, 1]
]);

export function hoursPerGroup(zoom) {
  return HOUR_GROUPS.get(Number(zoom)) || 1;
}

export function forecastSkyLayout(skyHeight, weatherLineY) {
  const compact = skyHeight < 90;
  const precipitationLaneCandidate = skyHeight - 22;
  const precipitationLaneTop = compact && precipitationLaneCandidate - weatherLineY >= 8
    ? precipitationLaneCandidate
    : null;
  const weatherAreaBottom = precipitationLaneTop ?? skyHeight;
  return {
    precipitationLaneTop,
    maximumWeatherDepth: compact ? Math.max(7, weatherAreaBottom - weatherLineY - 1) : 25,
    sunlightGlowDepth: Math.min(44, Math.max(8, weatherAreaBottom - weatherLineY))
  };
}

function average(points, property) {
  const values = points.map(point => numericValue(point[property])).filter(value => value !== null);
  return values.length ? values.reduce((sum, value) => sum + value, 0) / values.length : null;
}

function total(points, property) {
  const values = points.map(point => numericValue(point[property])).filter(value => value !== null);
  return values.length ? values.reduce((sum, value) => sum + value, 0) : null;
}

function maximum(points, property) {
  const values = points.map(point => numericValue(point[property])).filter(value => value !== null);
  return values.length ? Math.max(...values) : null;
}

function averageNested(points, parent, property) {
  const values = points
    .map(point => numericValue(point[parent]?.[property]))
    .filter(value => value !== null);
  return values.length ? values.reduce((sum, value) => sum + value, 0) / values.length : null;
}

function groupedPollen(points) {
  const pollen = Object.fromEntries(['alder', 'birch', 'grass', 'mugwort', 'olive', 'ragweed']
    .map(property => [property, averageNested(points, 'pollen', property)]));
  return Object.values(pollen).some(value => value !== null) ? pollen : null;
}

function groupedAirQuality(points) {
  const airQuality = Object.fromEntries(['europeanAqi', 'pm25', 'pm10', 'nitrogenDioxide', 'ozone', 'sulphurDioxide', 'carbonMonoxide']
    .map(property => [property, averageNested(points, 'airQuality', property)]));
  return Object.values(airQuality).some(value => value !== null) ? airQuality : null;
}

function representativeWeatherCode(points) {
  return points.reduce((selected, point) => {
    const code = numericValue(point.weatherCode);
    return (WEATHER_SEVERITY.get(code) || 0) > (WEATHER_SEVERITY.get(selected) || 0) ? code : selected;
  }, numericValue(points[0]?.weatherCode));
}

function averageWindDirection(points) {
  const vectors = points.map(point => numericValue(point.windDirection)).filter(value => value !== null);
  if (!vectors.length) return null;
  const sum = vectors.reduce((result, degrees) => {
    const radians = degrees * Math.PI / 180;
    result.x += Math.cos(radians);
    result.y += Math.sin(radians);
    return result;
  }, {x: 0, y: 0});
  return (Math.atan2(sum.y, sum.x) * 180 / Math.PI + 360) % 360;
}

export function groupHourlyForecast(hourly, size) {
  const groupSize = Math.max(1, Math.round(Number(size) || 1));
  if (groupSize === 1) return hourly;
  const buckets = [];
  hourly.forEach(point => {
    const timestamp = String(point.timestamp || '');
    const hour = Number(timestamp.slice(11, 13));
    const key = `${timestamp.slice(0, 10)}-${Math.floor(hour / groupSize)}`;
    const current = buckets[buckets.length - 1];
    if (current?.key === key) current.points.push(point);
    else buckets.push({key, points: [point]});
  });
  return buckets.map(bucket => {
    const {points} = bucket;
    return {
      ...points[0],
      temperature: average(points, 'temperature'),
      apparentTemperature: average(points, 'apparentTemperature'),
      relativeHumidity: average(points, 'relativeHumidity'),
      surfacePressure: average(points, 'surfacePressure'),
      uvIndex: average(points, 'uvIndex'),
      pollen: groupedPollen(points),
      airQuality: groupedAirQuality(points),
      cloudCover: average(points, 'cloudCover'),
      precipitation: total(points, 'precipitation'),
      precipitationProbability: maximum(points, 'precipitationProbability'),
      rain: total(points, 'rain'),
      snowfall: total(points, 'snowfall'),
      weatherCode: representativeWeatherCode(points),
      windSpeed: average(points, 'windSpeed'),
      windDirection: averageWindDirection(points),
      windGusts: maximum(points, 'windGusts'),
      tornado: points.some(point => point.tornado === true),
      groupHours: points.length
    };
  });
}

export function hourlyPlotColumns(groups) {
  return groups.flatMap((group, index) => {
    const hours = group.groupHours || 1;
    return Array.from({length: hours}, (_, hour) => ({
      start: index + hour / hours,
      center: index + (hour + .5) / hours
    }));
  });
}

const DAY_MS = 24 * 60 * 60 * 1000;

function localTimelineTime(value) {
  const timestamp = String(value || '').slice(0, 16);
  return timestamp.length === 16 ? Date.parse(`${timestamp}:00Z`) : NaN;
}

export function temperatureLabelIndices(hourly, days, labelsPerPeriod) {
  if (!hourly.length || labelsPerPeriod < 1) return [];
  const daily = new Map((days || []).map(day => [day.date, day]));
  const firstDay = Date.parse(`${hourly[0].timestamp.slice(0, 10)}T00:00Z`);
  const lastDay = Date.parse(`${hourly.at(-1).timestamp.slice(0, 10)}T00:00Z`);
  const transitions = [];
  for (let midnight = firstDay - DAY_MS; midnight <= lastDay + DAY_MS; midnight += DAY_MS) {
    const day = daily.get(new Date(midnight).toISOString().slice(0, 10));
    const rise = localTimelineTime(day?.sunrise);
    const set = localTimelineTime(day?.sunset);
    // Keep the chart's 07:00–19:00 fallback when sunrise or sunset is unavailable.
    const defaultHour = hour => midnight + hour * 60 * 60 * 1000;
    transitions.push(
      {time: Number.isFinite(rise) ? rise : defaultHour(7), daylight: true},
      {time: Number.isFinite(set) ? set : defaultHour(19), daylight: false}
    );
  }
  transitions.sort((a, b) => a.time - b.time);
  const labels = new Map();
  let period = 0;
  hourly.forEach((point, index) => {
    const time = localTimelineTime(point.timestamp);
    const value = numericValue(point.temperature);
    if (!Number.isFinite(time) || value === null) return;
    while (period + 1 < transitions.length && time >= transitions[period + 1].time) period++;
    const start = transitions[period];
    const end = transitions[period + 1];
    if (!start || !end || time < start.time) return;
    const part = Math.floor((time - start.time) / (end.time - start.time) * labelsPerPeriod);
    const key = period * labelsPerPeriod + part;
    const previous = labels.get(key);
    const moreExtreme = previous && (start.daylight ? value > previous.value : value < previous.value);
    if (!previous || moreExtreme) labels.set(key, {index, value});
  });
  return [...labels.values()].map(({index}) => index);
}

export function forecastTemperatureLabelIndices(hourly, groups, days, labelsPerPeriod) {
  const preferred = new Set(temperatureLabelIndices(hourly, days, labelsPerPeriod));
  const indices = [];
  let start = 0;
  for (const group of groups) {
    const end = start + (group.groupHours || 1);
    let selected = -1;
    for (let index = start; index < end; index++) {
      if (numericValue(hourly[index].temperature) === null) continue;
      if (selected === -1) selected = index;
      if (preferred.has(index)) {
        selected = index;
        break;
      }
    }
    if (selected !== -1) indices.push(selected);
    start = end;
  }
  return indices;
}

export function timelineHourlyWindow(hourly, currentTimestamp, futureDays, historyDays = 3) {
  const currentHour = String(currentTimestamp || '').slice(0, 13);
  const currentIndex = hourly.findIndex(point => String(point.timestamp || '').slice(0, 13) === currentHour);
  if (currentIndex < 0) return hourly.slice(0, Math.max(0, futureDays) * 24);
  const start = Math.max(0, currentIndex - Math.max(0, historyDays) * 24);
  const end = currentIndex + Math.max(0, futureDays) * 24;
  return hourly.slice(start, end);
}

export function timelineCurrentIndex(hourly, currentTimestamp) {
  const currentHour = String(currentTimestamp || '').slice(0, 13);
  let currentIndex = -1;
  hourly.forEach((point, index) => {
    if (String(point.timestamp || '').slice(0, 13) <= currentHour) currentIndex = index;
  });
  return currentIndex;
}

export function resistedHistoryPosition(startPosition, attemptedPosition, nowScrollLeft, resistance) {
  const start = Math.max(0, Number(startPosition) || 0);
  const attempted = Math.max(0, Number(attemptedPosition) || 0);
  const now = Math.max(0, Number(nowScrollLeft) || 0);
  const threshold = Math.max(0, Number(resistance) || 0);
  if (start < now || attempted >= now) return attempted;
  const overflow = now - attempted;
  return overflow <= threshold ? now : Math.max(0, now - overflow + threshold);
}

export function stopTimelineAtNow(startPosition, attemptedPosition, nowScrollLeft, tolerance = 1) {
  const start = Math.max(0, Number(startPosition) || 0);
  const attempted = Math.max(0, Number(attemptedPosition) || 0);
  const now = Math.max(0, Number(nowScrollLeft) || 0);
  const margin = Math.max(0, Number(tolerance) || 0);
  if (start > now + margin && attempted < now) return now;
  if (start < now - margin && attempted > now) return now;
  return attempted;
}

export function withinTimelineMagnet(position, nowScrollLeft, magneticDistance) {
  const current = Math.max(0, Number(position) || 0);
  const now = Math.max(0, Number(nowScrollLeft) || 0);
  const distance = Math.max(0, Number(magneticDistance) || 0);
  return Math.abs(current - now) <= distance;
}

export function temperatureRange(points, includeApparent = true) {
  const properties = includeApparent ? ['temperature', 'apparentTemperature'] : ['temperature'];
  const values = points.flatMap(point => properties.map(property => numericValue(point[property]))).filter(value => value !== null);
  if (!values.length) return {minimum: -5, maximum: 5};
  const rawMinimum = Math.min(...values);
  const rawMaximum = Math.max(...values);
  const margin = Math.max(2, (rawMaximum - rawMinimum) * .12);
  let minimum = Math.floor((rawMinimum - margin) / 2) * 2;
  let maximum = Math.ceil((rawMaximum + margin) / 2) * 2;
  if (maximum - minimum < 8) {
    const center = (minimum + maximum) / 2;
    minimum = Math.floor((center - 4) / 2) * 2;
    maximum = minimum + 8;
  }
  return {minimum, maximum};
}
