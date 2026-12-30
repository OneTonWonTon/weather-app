"use strict";

const STORE = "weather.favorites";
const HERE = "weather.here"; // "1" while the Here tab is the one in use
const $ = (id) => document.getElementById(id);

// WMO weather codes used by Open-Meteo: [description, day icon, night icon]
const CODES = {
  0: ["Clear", "☀️", "🌙"], 1: ["Mostly clear", "🌤️", "🌙"], 2: ["Partly cloudy", "⛅", "☁️"],
  3: ["Cloudy", "☁️"], 45: ["Fog", "🌫️"], 48: ["Freezing fog", "🌫️"],
  51: ["Light drizzle", "🌦️"], 53: ["Drizzle", "🌦️"], 55: ["Heavy drizzle", "🌧️"],
  56: ["Freezing drizzle", "🌧️"], 57: ["Freezing drizzle", "🌧️"],
  61: ["Light rain", "🌦️"], 63: ["Rain", "🌧️"], 65: ["Heavy rain", "🌧️"],
  66: ["Freezing rain", "🌧️"], 67: ["Freezing rain", "🌧️"],
  71: ["Light snow", "🌨️"], 73: ["Snow", "🌨️"], 75: ["Heavy snow", "❄️"], 77: ["Snow grains", "🌨️"],
  80: ["Light showers", "🌦️"], 81: ["Showers", "🌧️"], 82: ["Heavy showers", "🌧️"],
  85: ["Snow showers", "🌨️"], 86: ["Heavy snow showers", "❄️"],
  95: ["Thunderstorm", "⛈️"], 96: ["Thunderstorm with hail", "⛈️"], 99: ["Thunderstorm with hail", "⛈️"],
};

function describe(code, isDay = 1) {
  const [text, day, night] = CODES[code] || ["Unknown", "❔"];
  return { text, icon: isDay ? day : night || day };
}

const deg = (v) => (v == null ? "–" : `${Math.round(v)}°F`);
const pct = (v) => (v == null ? "–" : `${Math.round(v)}%`);

// Times arrive as local wall-clock strings ("2026-12-29T14:00") for the ZIP's
// own time zone, so they are formatted without any time zone conversion.
const asUTC = (s) => new Date((s.length === 10 ? `${s}T00:00` : s) + "Z");
const fmt = (s, opts) => asUTC(s).toLocaleString("en-US", { ...opts, timeZone: "UTC" });
const clock = (s) => fmt(s, { hour: "numeric", minute: "2-digit" });

// Picks the background and the falling rain or snow.
function skyName(code) {
  if (code >= 95) return "storm";
  if ([71, 73, 75, 77, 85, 86].includes(code)) return "snow";
  if (code >= 51) return "rain";
  return code >= 2 ? "cloudy" : "clear";
}

function compass(degrees) {
  return ["N", "NE", "E", "SE", "S", "SW", "W", "NW"][Math.round(degrees / 45) % 8];
}

function uvWord(uv) {
  return uv < 3 ? "Low" : uv < 6 ? "Moderate" : uv < 8 ? "High" : uv < 11 ? "Very high" : "Extreme";
}

function aqiWord(aqi) {
  return aqi <= 50 ? "Good" : aqi <= 100 ? "Moderate" : aqi <= 150 ? "Unhealthy for some"
    : aqi <= 200 ? "Unhealthy" : aqi <= 300 ? "Very unhealthy" : "Hazardous";
}

// The US National Weather Service formulas: wind chill when cold and breezy,
// heat index when hot, otherwise the air temperature itself.
function feelsLike(temp, wind, humidity) {
  if (temp <= 50 && wind >= 3) {
    const w = wind ** 0.16;
    return 35.74 + 0.6215 * temp - 35.75 * w + 0.4275 * temp * w;
  }
  if (temp < 80) return temp;
  const t = temp, r = humidity;
  let index = -42.379 + 2.04901523 * t + 10.14333127 * r - 0.22475541 * t * r - 0.00683783 * t * t
    - 0.05481717 * r * r + 0.00122874 * t * t * r + 0.00085282 * t * r * r - 0.00000199 * t * t * r * r;
  if (r < 13 && t <= 112) index -= ((13 - r) / 4) * Math.sqrt((17 - Math.abs(t - 95)) / 17);
  if (r > 85 && t <= 87) index += ((r - 85) / 10) * ((87 - t) / 5);
  return index;
}

const periodFeels = (p) => feelsLike(p.temperature, parseFloat(p.windSpeed) || 0, p.relativeHumidity?.value ?? 50);

async function nwsHourly(point) {
  const meta = await getJSON(`https://api.weather.gov/points/${point}`);
  const forecast = await getJSON(meta.properties.forecastHourly);
  return forecast.properties.periods;
}

// Replaces Open-Meteo's temperatures with the Weather Service's. Rain chance and
// everything else stay as they were. Returns false if there is nothing current.
function useNWS(w, periods) {
  const upcoming = (periods || []).filter((p) => Date.parse(p.endTime) > Date.now());
  if (!upcoming.length) return false;
  const c = w.current, h = w.hourly, d = w.daily;
  c.temperature_2m = upcoming[0].temperature;
  c.apparent_temperature = periodFeels(upcoming[0]);

  const byHour = new Map(upcoming.map((p) => [p.startTime.slice(0, 13), p]));
  h.apparent_temperature = h.time.map((t) => (byHour.has(t.slice(0, 13)) ? periodFeels(byHour.get(t.slice(0, 13))) : null));

  d.time.slice(0, 7).forEach((day, i) => {
    const hours = upcoming.filter((p) => p.startTime.startsWith(day));
    // Today covers the hours left. A later day with much of it missing would show a wrong high or low.
    const enough = i === 0 ? hours.length > 0 : hours.length >= 18;
    const range = (values) => (enough ? [Math.min(...values), Math.max(...values)] : [null, null]);
    [d.apparent_temperature_min[i], d.apparent_temperature_max[i]] = range(hours.map(periodFeels));
    [d.temperature_2m_min[i], d.temperature_2m_max[i]] = range(hours.map((p) => p.temperature));
  });
  return true;
}

function explainFeels(c) {
  const diff = Math.round(c.apparent_temperature) - Math.round(c.temperature_2m);
  if (diff === 0) return "Feels the same as the actual temperature.";
  return diff < 0
    ? `${-diff}°F colder than the actual temperature because of the wind.`
    : `${diff}°F warmer than the actual temperature because of heat and humidity.`;
}

// Used when the Weather Service can't be reached.
function explainBackup(c) {
  const diff = Math.round(c.apparent_temperature - c.temperature_2m);
  return diff === 0 ? "Feels the same as the actual temperature."
    : `${Math.abs(diff)}°F ${diff < 0 ? "colder" : "warmer"} than the actual temperature.`;
}

function loadFavorites() {
  try {
    const saved = JSON.parse(localStorage.getItem(STORE));
    return Array.isArray(saved) ? saved.filter((f) => /^\d{5}$/.test(f.zip)) : [];
  } catch {
    return [];
  }
}

let favorites = loadFavorites();
let current = localStorage.getItem(HERE) === "1" ? "here" : favorites[0]?.zip || null;
let herePlace = null; // where the device is now
let watchId = null;
let lookingUp = false;
let requestId = 0;
let loadedAt = 0;

const save = () => localStorage.setItem(STORE, JSON.stringify(favorites));

async function getJSON(url) {
  const res = await fetch(url, { signal: AbortSignal.timeout(15000) });
  if (!res.ok) {
    const error = new Error(`${new URL(url).hostname} answered ${res.status}`);
    error.status = res.status;
    throw error;
  }
  return res.json();
}

async function lookupZip(zip) {
  const data = await getJSON(`https://api.zippopotam.us/us/${zip}`);
  const p = data.places[0];
  return { zip, name: p["place name"], state: p["state abbreviation"], lat: +p.latitude, lon: +p.longitude };
}

function forecastURL({ lat, lon }) {
  return "https://api.open-meteo.com/v1/forecast?" + new URLSearchParams({
    latitude: lat, longitude: lon, timezone: "auto", forecast_days: 16,
    temperature_unit: "fahrenheit", wind_speed_unit: "mph", precipitation_unit: "inch",
    current: "temperature_2m,apparent_temperature,relative_humidity_2m,is_day,weather_code,"
      + "wind_speed_10m,wind_direction_10m,wind_gusts_10m,pressure_msl,cloud_cover",
    hourly: "apparent_temperature,precipitation_probability,weather_code,is_day,dew_point_2m,visibility,uv_index",
    daily: "weather_code,apparent_temperature_max,apparent_temperature_min,temperature_2m_max,"
      + "temperature_2m_min,precipitation_probability_max,precipitation_sum,sunrise,sunset,uv_index_max",
  });
}

function tab(label, selected, onclick) {
  const button = document.createElement("button");
  button.type = "button";
  button.textContent = label;
  button.setAttribute("aria-current", selected);
  button.onclick = onclick;
  return button;
}

function renderTabs() {
  const hereLabel = herePlace?.zip ? `📍 Here ${herePlace.zip}` : "📍 Here";
  $("tabs").replaceChildren(
    tab(hereLabel, current === "here", startHere),
    ...favorites.map((f) => tab(`${f.name} ${f.zip}`, f.zip === current, () => {
      localStorage.setItem(HERE, "0");
      show(f.zip);
    })),
  );
}

// Follows the device while the Here tab is open. Browsers only report location
// while the page is running, not in the background.
function startHere() {
  if (!navigator.geolocation) {
    $("status").textContent = "This browser can't share your location. Use a ZIP tab.";
    return;
  }
  localStorage.setItem(HERE, "1");
  current = "here";
  renderTabs();
  if (herePlace) show("here");
  else {
    requestId++;
    $("weather").hidden = true;
    $("status").textContent = "Finding your location…";
  }
  if (watchId == null) {
    watchId = navigator.geolocation.watchPosition(onPosition, onPositionError,
      { maximumAge: 60000, timeout: 20000 });
  }
}

function stopHere() {
  if (watchId != null) navigator.geolocation.clearWatch(watchId);
  watchId = null;
}

function kmBetween(a, b) {
  const x = (b.lon - a.lon) * Math.cos((a.lat * Math.PI) / 180);
  return Math.hypot(x, b.lat - a.lat) * 111.2;
}

async function onPosition({ coords }) {
  const spot = { lat: coords.latitude, lon: coords.longitude };
  if (lookingUp || (herePlace && kmBetween(herePlace, spot) < 1)) return;
  lookingUp = true;
  let found = {};
  try {
    // This free service is only for the device's own current location.
    found = await getJSON("https://api.bigdatacloud.net/data/reverse-geocode-client?" + new URLSearchParams({
      latitude: spot.lat, longitude: spot.lon, localityLanguage: "en",
    }));
  } catch {
    // The weather still works from the coordinates, just without a ZIP.
  }
  lookingUp = false;
  herePlace = {
    ...spot,
    zip: (found.postcode || "").slice(0, 5),
    name: found.city || found.locality || "Your location",
    state: (found.principalSubdivisionCode || "").replace("US-", ""),
  };
  if (current === "here") show("here");
}

function onPositionError(error) {
  const denied = error.code === 1;
  if (denied) {
    stopHere();
    localStorage.setItem(HERE, "0");
  }
  if (current !== "here" || (herePlace && !denied)) return;
  $("weather").hidden = true;
  $("status").textContent = denied
    ? "Location is blocked for this site. Allow it in your browser's site settings, or use a ZIP tab."
    : "Couldn't find your location yet. Make sure location is on, or use a ZIP tab.";
}

function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text != null) node.textContent = text;
  return node;
}

function render(place, w, air, fromNWS) {
  const c = w.current, h = w.hourly, d = w.daily;
  const thisHour = c.time.slice(0, 13);
  const now = Math.max(0, h.time.findIndex((t) => t.startsWith(thisHour)));

  document.body.dataset.sky = skyName(c.weather_code);
  document.body.dataset.time = c.is_day ? "day" : "night";
  Comfort.show(w, now);
  Outlook.show(place, w);

  const here = current === "here";
  $("place").textContent = `${here ? "📍 " : ""}${[place.name, place.state].filter(Boolean).join(", ")} ${place.zip}`;
  $("remove").textContent = here ? "Turn off" : "Remove";
  $("feels").textContent = deg(c.apparent_temperature);
  const sky = describe(c.weather_code, c.is_day);
  $("condition").textContent = `${sky.icon} ${sky.text}`;
  $("actual").textContent = `Actual: ${deg(c.temperature_2m)}`;
  $("range").textContent = `${fromNWS ? "Rest of today" : "Today"} feels like ${deg(d.apparent_temperature_min[0])} to ${deg(d.apparent_temperature_max[0])}`;
  $("why").textContent = fromNWS ? explainFeels(c) : explainBackup(c);

  $("rain-now").textContent = pct(h.precipitation_probability[now]);
  const next = h.precipitation_probability.slice(now, now + 12).filter((v) => v != null);
  $("rain-next").textContent = next.length ? pct(Math.max(...next)) : "–";

  $("hourly").replaceChildren(...h.time.slice(now, now + 24).map((time, i) => {
    const j = now + i;
    const box = el("div", "hour");
    box.append(
      el("span", "time", i === 0 ? "Now" : fmt(time, { hour: "numeric" })),
      el("span", "icon", describe(h.weather_code[j], h.is_day[j]).icon),
      el("span", "temp", deg(i === 0 ? c.apparent_temperature : h.apparent_temperature[j])),
      el("span", "pop", pct(h.precipitation_probability[j])),
    );
    return box;
  }));

  $("daily").replaceChildren(...d.time.slice(0, 7).map((day, i) => {
    const row = el("li");
    const sky = describe(d.weather_code[i]);
    const icon = el("span", "", sky.icon);
    icon.title = sky.text;
    row.append(
      el("span", "", i === 0 ? "Today" : fmt(day, { weekday: "long" })),
      icon,
      el("span", "pop", pct(d.precipitation_probability_max[i])),
      el("span", "", `${deg(d.apparent_temperature_min[i])} / ${deg(d.apparent_temperature_max[i])}`),
    );
    return row;
  }));

  const uv = h.uv_index[now];
  const aqi = air?.current?.us_aqi;
  const details = [
    ["Humidity", pct(c.relative_humidity_2m)],
    ["Dew point", deg(h.dew_point_2m[now])],
    ["Wind", `${compass(c.wind_direction_10m)} ${Math.round(c.wind_speed_10m)} mph`],
    ["Gusts", `${Math.round(c.wind_gusts_10m)} mph`],
    ["UV index", uv == null ? "–" : `${Math.round(uv)} · ${uvWord(Math.round(uv))}`],
    ["Air quality (AQI)", aqi == null ? "Unavailable" : `${Math.round(aqi)} · ${aqiWord(aqi)}`],
    ["Visibility", h.visibility[now] == null ? "–" : `${Math.min(10, Math.round(h.visibility[now] / 5280))} mi`],
    ["Pressure", `${(c.pressure_msl * 0.02953).toFixed(2)} inHg`],
    ["Cloud cover", pct(c.cloud_cover)],
    ["Precip. total today", `${d.precipitation_sum[0].toFixed(2)} in`],
    ["Sunrise", clock(d.sunrise[0])],
    ["Sunset", clock(d.sunset[0])],
    [fromNWS ? "High / low rest of today" : "Actual high / low", `${deg(d.temperature_2m_max[0])} / ${deg(d.temperature_2m_min[0])}`],
    ["Peak UV today", d.uv_index_max[0] == null ? "–" : `${Math.round(d.uv_index_max[0])}`],
  ];
  $("details").replaceChildren(...details.map(([name, value]) => {
    const box = el("div");
    box.append(el("dt", "", name), el("dd", "", value));
    return box;
  }));

  $("updated").textContent = `Conditions as of ${clock(c.time)} local time. ` + (fromNWS
    ? "Temperatures: National Weather Service forecast for this hour."
    : "The Weather Service is unavailable, so temperatures are from Open-Meteo.");
}

function renderAlerts(alerts) {
  if (alerts == null) {
    $("alerts").replaceChildren(el("p", "muted", "Couldn't check for weather alerts."));
    return;
  }
  $("alerts").replaceChildren(...alerts.map(({ properties: a }) => {
    const box = el("details", "card alert");
    box.append(el("summary", "", `⚠️ ${a.event}`), el("p", "", [a.headline, a.description, a.instruction].filter(Boolean).join("\n\n")));
    return box;
  }));
}

async function show(zip) {
  const place = zip === "here" ? herePlace : favorites.find((f) => f.zip === zip);
  if (!place) return;
  if (zip !== "here") stopHere();
  const id = ++requestId;
  if (zip !== current) $("weather").hidden = true;
  current = zip;
  renderTabs();
  $("status").textContent = "Loading…";

  const point = `${place.lat.toFixed(4)},${place.lon.toFixed(4)}`;
  const extras = Promise.all([
    nwsHourly(point).catch(() => null),
    getJSON("https://air-quality-api.open-meteo.com/v1/air-quality?" + new URLSearchParams({
      latitude: place.lat, longitude: place.lon, current: "us_aqi", timezone: "auto",
    })).catch(() => null),
    getJSON(`https://api.weather.gov/alerts/active?point=${point}`).then((r) => r.features).catch(() => null),
  ]);

  try {
    const [forecast, [periods, air, alerts]] = await Promise.all([getJSON(forecastURL(place)), extras]);
    if (id !== requestId) return; // a newer tab was picked meanwhile
    render(place, forecast, air, useNWS(forecast, periods));
    renderAlerts(alerts);
    loadedAt = Date.now();
    $("weather").hidden = false;
    $("status").textContent = "";
  } catch (error) {
    if (id !== requestId) return;
    $("status").textContent = `Couldn't load the weather. Check your connection and tap the tab to retry. (${error.message})`;
  }
}

$("add-form").onsubmit = async (event) => {
  event.preventDefault();
  const zip = $("zip").value.trim();
  if (!/^\d{5}$/.test(zip)) {
    $("status").textContent = "A ZIP code is 5 digits.";
    return;
  }
  if (!favorites.some((f) => f.zip === zip)) {
    $("status").textContent = "Looking up ZIP…";
    try {
      const place = await lookupZip(zip);
      if (!favorites.some((f) => f.zip === zip)) favorites.push(place);
      save();
    } catch (error) {
      $("status").textContent = error.status === 404 ? `ZIP code ${zip} was not found.` : "Couldn't look up that ZIP. Try again.";
      return;
    }
  }
  $("zip").value = "";
  localStorage.setItem(HERE, "0");
  show(zip);
};

$("remove").onclick = () => {
  if (current === "here") {
    stopHere();
    localStorage.setItem(HERE, "0");
    herePlace = null;
    requestId++;
    $("weather").hidden = true;
    current = null;
    if (favorites[0]) show(favorites[0].zip);
    else {
      renderTabs();
      $("status").textContent = "Add a ZIP code, or tap 📍 Here.";
    }
    return;
  }
  const index = favorites.findIndex((f) => f.zip === current);
  favorites.splice(index, 1);
  save();
  requestId++;
  $("weather").hidden = true;
  current = null;
  const next = favorites[Math.max(0, index - 1)];
  if (next) show(next.zip);
  else {
    renderTabs();
    $("status").textContent = "Add a ZIP code, or tap 📍 Here.";
  }
};

// Refresh when you come back to the app after 10 minutes or more.
document.addEventListener("visibilitychange", () => {
  if (!document.hidden && current && Date.now() - loadedAt > 10 * 60 * 1000) show(current);
});

if ("serviceWorker" in navigator) navigator.serviceWorker.register("sw.js");
// Ask the browser not to clear the saved ZIP codes when space runs low.
navigator.storage?.persist?.();

if (current === "here") startHere();
else if (current) show(current);
else {
  renderTabs();
  $("status").textContent = "Add a ZIP code, or tap 📍 Here.";
}
