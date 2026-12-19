import {numericValue} from './components.js';

export const POLLEN_TYPES = ['alder', 'birch', 'grass', 'mugwort', 'olive', 'ragweed'];
export const POLLUTANTS = [
  ['pm25', 'PM2.5', 75],
  ['pm10', 'PM10', 150],
  ['nitrogenDioxide', 'NO2', 340],
  ['ozone', 'O3', 380],
  ['sulphurDioxide', 'SO2', 750],
  ['carbonMonoxide', 'CO', 10000]
];

export function pointsForDate(hourly, date) {
  return (hourly || []).filter(point => String(point.timestamp || '').slice(0, 10) === date);
}

export function dateAtTimelinePosition(points, position) {
  if (!points?.length) return null;
  const index = Math.max(0, Math.min(points.length - 1, Math.floor(Number(position) || 0)));
  return String(points[index]?.timestamp || '').slice(0, 10) || null;
}

const DAY_MS = 86400000;
export const SKY_DATE_LIMIT = 100;

export function shiftSkyDate(date, days) {
  return new Date(Date.parse(`${date}T00:00:00Z`) + days * DAY_MS).toISOString().slice(0, 10);
}

function skyTimeFormatter(timezone) {
  const options = {year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23'};
  try {
    return new Intl.DateTimeFormat('en-CA', {...options, timeZone: timezone === 'auto' ? undefined : timezone});
  } catch {
    return new Intl.DateTimeFormat('en-CA', options);
  }
}

function skyTimeParts(formatter, instant) {
  return Object.fromEntries(formatter.formatToParts(instant).map(({type, value}) => [type, value]));
}

export function skyDateRange(timezone, now = new Date()) {
  const {year, month, day} = skyTimeParts(skyTimeFormatter(timezone), now);
  const today = `${year}-${month}-${day}`;
  return {today, min: shiftSkyDate(today, -SKY_DATE_LIMIT), max: shiftSkyDate(today, SKY_DATE_LIMIT)};
}

export function currentDayMinutes(date, timezone, now = new Date()) {
  const {year, month, day, hour, minute} = skyTimeParts(skyTimeFormatter(timezone), now);
  if (`${year}-${month}-${day}` !== date) return null;
  return Number(hour) * 60 + Number(minute);
}

export function estimatedSunWindow(date, latitude, longitude, timezone) {
  const midnight = Date.parse(`${date}T00:00:00Z`);
  const year = new Date(midnight).getUTCFullYear();
  const yearStart = Date.UTC(year, 0, 1);
  // NOAA General Solar Position Calculations, evaluated at noon.
  const gamma = 2 * Math.PI * (midnight - yearStart) / (Date.UTC(year + 1, 0, 1) - yearStart);
  const equation = 229.18 * (.000075 + .001868 * Math.cos(gamma) - .032077 * Math.sin(gamma)
    - .014615 * Math.cos(2 * gamma) - .040849 * Math.sin(2 * gamma));
  const declination = .006918 - .399912 * Math.cos(gamma) + .070257 * Math.sin(gamma)
    - .006758 * Math.cos(2 * gamma) + .000907 * Math.sin(2 * gamma)
    - .002697 * Math.cos(3 * gamma) + .00148 * Math.sin(3 * gamma);
  const phi = Math.max(-89.999, Math.min(89.999, latitude)) * RADIANS;
  const cosine = (Math.sin(-.833 * RADIANS) - Math.sin(phi) * Math.sin(declination)) / (Math.cos(phi) * Math.cos(declination));
  if (cosine <= -1) return {rise: 0, set: 1440};
  if (cosine >= 1) return {rise: 720, set: 720};

  const noonUtc = 720 - 4 * longitude - equation;
  const formatter = skyTimeFormatter(timezone);
  const partsAt = minute => skyTimeParts(formatter, midnight + Math.round(minute) * 60000);
  const noon = partsAt(noonUtc);
  const correction = (midnight - Date.UTC(noon.year, noon.month - 1, noon.day)) / 60000;
  const halfDay = Math.acos(cosine) / RADIANS * 4;
  const clockAt = utcMinute => {
    const {hour, minute} = partsAt(utcMinute + correction);
    return Number(hour) * 60 + Number(minute);
  };
  const rise = clockAt(noonUtc - halfDay);
  const set = clockAt(noonUtc + halfDay);
  return {rise, set: set < rise ? set + 1440 : set};
}

export function aggregate(values, mode = 'average') {
  const valid = values.map(numericValue).filter(value => value !== null);
  if (!valid.length) return null;
  if (mode === 'maximum') return Math.max(...valid);
  if (mode === 'minimum') return Math.min(...valid);
  if (mode === 'sum') return valid.reduce((sum, value) => sum + value, 0);
  return valid.reduce((sum, value) => sum + value, 0) / valid.length;
}

export function estimatedDaylightSeconds(date, latitude) {
  const parsed = new Date(`${date}T12:00:00Z`);
  const start = Date.UTC(parsed.getUTCFullYear(), 0, 0);
  const day = Math.floor((parsed.getTime() - start) / 86400000);
  const safeLatitude = Math.max(-89.8, Math.min(89.8, Number(latitude) || 0));
  const declination = -23.44 * Math.cos(2 * Math.PI * (day + 10) / 365);
  const phi = safeLatitude * RADIANS;
  const delta = declination * RADIANS;
  const product = (Math.sin(-.833 * RADIANS) - Math.sin(phi) * Math.sin(delta)) / (Math.cos(phi) * Math.cos(delta));
  if (product <= -1) return 86400;
  if (product >= 1) return 0;
  return 2 * Math.acos(product) * 24 * 3600 / (2 * Math.PI);
}

export function daylightComparison(date, latitude, measuredSeconds) {
  const year = Number(String(date).slice(0, 4)) || new Date().getFullYear();
  const solstices = [
    estimatedDaylightSeconds(`${year}-06-21`, latitude),
    estimatedDaylightSeconds(`${year}-12-21`, latitude)
  ];
  const current = numericValue(measuredSeconds) ?? estimatedDaylightSeconds(date, latitude);
  const shortest = Math.min(...solstices);
  const longest = Math.max(...solstices);
  return {current, shortest, longest, aboveShortest: Math.max(0, current - shortest), belowLongest: Math.max(0, longest - current)};
}

export function sunPeakFractions(comparison, latitude) {
  const absoluteLatitude = Math.min(90, Math.abs(Number(latitude) || 0));
  const shortestAltitude = Math.max(0, 90 - absoluteLatitude - 23.44);
  const longestAltitude = 90 - Math.abs(absoluteLatitude - 23.44);
  const shortestPeak = .88 * shortestAltitude / longestAltitude;
  const season = Math.min(1, comparison.aboveShortest / Math.max(60, comparison.longest - comparison.shortest));
  return [shortestPeak, shortestPeak + (.88 - shortestPeak) * season, .88];
}

const RADIANS = Math.PI / 180;
const wrap = (value, range = 360) => ((value % range) + range) % range;
const sinDegrees = angle => Math.sin(angle * RADIANS);
const cosDegrees = angle => Math.cos(angle * RADIANS);

function lunarOrbit(time) {
  // Largest periodic terms of the low-precision lunar orbit (Meeus, Astronomical Algorithms).
  const days = (time - Date.UTC(2000, 0, 1, 12)) / 86400000;
  const meanLongitude = 218.316 + 13.176396 * days;
  const anomaly = 134.963 + 13.064993 * days;
  const elongation = 297.850 + 12.190749 * days;
  const latitudeArgument = 93.272 + 13.229350 * days;
  const solarAnomaly = 357.529 + .98560028 * days;
  const longitude = meanLongitude + 6.289 * sinDegrees(anomaly) + 1.274 * sinDegrees(2 * elongation - anomaly)
    + .658 * sinDegrees(2 * elongation) + .214 * sinDegrees(2 * anomaly)
    - .186 * sinDegrees(solarAnomaly) - .114 * sinDegrees(2 * latitudeArgument);
  const latitude = 5.128 * sinDegrees(latitudeArgument)
    + .280 * sinDegrees(anomaly + latitudeArgument) + .277 * sinDegrees(anomaly - latitudeArgument)
    + .173 * sinDegrees(2 * elongation - latitudeArgument)
    + .055 * sinDegrees(2 * elongation + latitudeArgument - anomaly)
    + .046 * sinDegrees(2 * elongation - latitudeArgument - anomaly);
  const distance = 385001 - 20905 * cosDegrees(anomaly) - 3699 * cosDegrees(2 * elongation - anomaly)
    - 2956 * cosDegrees(2 * elongation) - 570 * cosDegrees(2 * anomaly);
  const solarLongitude = 280.459 + .98564736 * days + 1.915 * sinDegrees(solarAnomaly) + .020 * sinDegrees(2 * solarAnomaly);
  return {days, longitude, latitude, distance, phase: wrap(longitude - solarLongitude) / 360};
}

export function moonPhase(date) {
  return lunarOrbit(Date.parse(`${date}T12:00:00Z`)).phase;
}

export function moonPosition(time, latitude, longitude) {
  const orbit = lunarOrbit(time);
  const x = cosDegrees(orbit.longitude) * cosDegrees(orbit.latitude);
  const eclipticY = sinDegrees(orbit.longitude) * cosDegrees(orbit.latitude);
  const eclipticZ = sinDegrees(orbit.latitude);
  const obliquity = 23.4393 - .00000036 * orbit.days;
  const y = eclipticY * cosDegrees(obliquity) - eclipticZ * sinDegrees(obliquity);
  const z = eclipticY * sinDegrees(obliquity) + eclipticZ * cosDegrees(obliquity);
  const sidereal = 280.46061837 + 360.98564736629 * orbit.days + longitude;
  const meridian = x * cosDegrees(sidereal) + y * sinDegrees(sidereal);
  const east = y * cosDegrees(sidereal) - x * sinDegrees(sidereal);
  const north = z * cosDegrees(latitude) - meridian * sinDegrees(latitude);
  const up = z * sinDegrees(latitude) + meridian * cosDegrees(latitude) - 6378 / orbit.distance;
  return {altitude: Math.atan2(up, Math.hypot(north, east)) / RADIANS,
    azimuth: wrap(Math.atan2(east, north) / RADIANS), phase: orbit.phase};
}

// Approximate horizon for the lunar limb, allowing for refraction.
export const MOON_HORIZON = -.8;

export function moonDay(date, latitude, longitude, timezone) {
  const wallMidnight = Date.parse(`${date}T00:00:00Z`);
  const formatter = skyTimeFormatter(timezone);
  const localTime = instant => {
    const parts = skyTimeParts(formatter, instant);
    return Date.UTC(parts.year, parts.month - 1, parts.day, parts.hour, parts.minute);
  };
  const offsets = [wallMidnight - 86400000, wallMidnight + 172800000]
    .map(time => localTime(time) - time).sort((a, b) => b - a);
  const at = minute => {
    const wall = wallMidnight + minute * 60000;
    // The earlier instant wins in an overlap. Missing wall times are skipped.
    const instant = offsets.map(offset => wall - offset).find(time => localTime(time) === wall);
    return instant === undefined ? null : {minute, ...moonPosition(instant, latitude, longitude)};
  };
  const samples = [];
  let rise = null;
  let set = null;
  let highest = null;
  for (let minute = 0; minute <= 1440; minute += 10) {
    const sample = at(minute);
    if (!sample) continue;
    const previous = samples.at(-1);
    if (previous && (previous.altitude < MOON_HORIZON) !== (sample.altitude < MOON_HORIZON)) {
      const part = (previous.altitude - MOON_HORIZON) / (previous.altitude - sample.altitude);
      const crossing = {...(at(Math.round(previous.minute + (minute - previous.minute) * part)) ?? sample), altitude: MOON_HORIZON};
      samples.push(crossing);
      if (crossing.minute < 1440) {
        if (sample.altitude >= MOON_HORIZON) rise = crossing;
        else set = crossing;
      }
    }
    samples.push(sample);
    if (minute < 1440 && sample.altitude >= MOON_HORIZON && (!highest || sample.altitude > highest.altitude)) highest = sample;
  }
  if (highest) {
    const peakMinute = highest.minute;
    for (let minute = Math.max(0, peakMinute - 9); minute <= Math.min(1439, peakMinute + 9); minute++) {
      const sample = at(minute);
      if (sample && sample.altitude > highest.altitude) highest = sample;
    }
  }
  return {samples, rise, set, highest, phase: at(720)?.phase ?? moonPhase(date)};
}

export function moonPhaseIndex(phase) {
  return Math.round((((Number(phase) || 0) % 1 + 1) % 1) * 8) % 8;
}

export function pollenPeak(pollen) {
  return Math.max(0, ...POLLEN_TYPES.map(type => numericValue(pollen?.[type]) ?? 0));
}

export function airQualityColor(value) {
  const number = numericValue(value);
  if (number === null) return '#8d98aa';
  if (number <= 20) return '#55cf8a';
  if (number <= 40) return '#b3d14b';
  if (number <= 60) return '#ffc83d';
  if (number <= 80) return '#ff8a3d';
  return '#ff4055';
}

export function windColor(value) {
  const number = numericValue(value);
  if (number === null) return '#8d98aa';
  if (number < 12) return '#55cf8a';
  if (number < 30) return '#ffc83d';
  if (number < 50) return '#ff8a3d';
  return '#ff4055';
}

export function uvColor(value) {
  const number = numericValue(value);
  if (number === null) return '#8d98aa';
  if (number < 3) return '#55cf8a';
  if (number < 6) return '#ffc83d';
  if (number < 8) return '#ff8a3d';
  return '#ff4055';
}
