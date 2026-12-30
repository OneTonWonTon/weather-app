"use strict";

// Days 8 to 30 and the car wash advice.
const Outlook = (() => {
  const SNOW = [71, 73, 75, 77, 85, 86];
  const history = new Map(); // place -> promise of past daily weather
  let showing = 0;

  const iso = (date) => date.toISOString().slice(0, 10);

  // A wash is worth it when that day and the two after it look dry, and it isn't
  // freezing. Rain further out doesn't count against it.
  const WET = 40; // % chance that counts as rain or snow
  const DRY_DAYS = 3;

  const isWet = (d, i) => (d.precipitation_probability_max[i] ?? 100) >= WET;
  const isFrozen = (d, i) => d.temperature_2m_max[i] != null && d.temperature_2m_max[i] <= 32;

  function dryRun(d, from) {
    let i = from;
    while (i < d.time.length && !isWet(d, i)) i++;
    return i - from;
  }

  const goodDay = (d, i) => !isFrozen(d, i) && dryRun(d, i) >= DRY_DAYS;

  function carWash(d) {
    const name = (i) => (i === 0 ? "today" : i === 1 ? "tomorrow"
      : fmt(d.time[i], i < 7 ? { weekday: "long" } : { weekday: "long", month: "short", day: "numeric" }));
    const kind = (i) => (SNOW.includes(d.weather_code[i]) ? "snow" : "rain or snow");
    const likely = (i) => `${pct(d.precipitation_probability_max[i])} chance of ${kind(i)} ${name(i)}`;
    const days = d.time.slice(0, 10).map((day, i) => ({ day, good: goodDay(d, i), wet: isWet(d, i) }));
    const run = dryRun(d, 0);
    const wetDay = d.precipitation_probability_max[run] != null
      ? likely(run) : "";

    if (goodDay(d, 0)) {
      const after = wetDay ? `Dry for ${run} days. Next up: ${wetDay}.`
        : `No rain or snow likely for at least ${run} days.`;
      const low = d.temperature_2m_min[0];
      const freeze = low != null && low <= 32 ? " It may freeze, so dry your door seals and locks." : "";
      return { verdict: run >= 5 ? "Great day for a car wash" : "Yes, wash it today", reason: after + freeze, days };
    }

    const why = run < DRY_DAYS && wetDay ? `Not yet: ${wetDay}.`
      : "It's freezing, so water can ice up your doors and locks.";
    const best = days.findIndex((day) => day.good);
    const next = best < 0 ? "No good wash day in the next 10 days."
      : `Best day: ${name(best)}, with ${dryRun(d, best)} dry days from then.`;
    const slush = best === 1 && SNOW.includes(d.weather_code[0]) ? " Roads may still be slushy." : "";
    return { verdict: "Don't wash yet", reason: `${why} ${next}${slush}`, days };
  }

  // What the same week looked like in each of the last 5 years.
  function typical(past, day) {
    const [year, month, date] = day.split("-").map(Number);
    const highs = [], lows = [], rain = [];
    for (let back = 1; back <= 5; back++) {
      for (let offset = -3; offset <= 3; offset++) {
        const i = past.index.get(iso(new Date(Date.UTC(year - back, month - 1, date + offset))));
        if (i == null || past.daily.temperature_2m_max[i] == null) continue;
        highs.push(past.daily.temperature_2m_max[i]);
        lows.push(past.daily.temperature_2m_min[i]);
        rain.push(past.daily.precipitation_sum[i] >= 0.01 ? 100 : 0);
      }
    }
    const mean = (values) => (values.length ? values.reduce((a, b) => a + b, 0) / values.length : null);
    return { high: mean(highs), low: mean(lows), rain: mean(rain) };
  }

  function loadHistory(place, today) {
    const key = `${place.lat.toFixed(2)},${place.lon.toFixed(2)}`;
    if (!history.has(key)) {
      const [year] = today.split("-").map(Number);
      const request = getJSON("https://archive-api.open-meteo.com/v1/archive?" + new URLSearchParams({
        latitude: place.lat, longitude: place.lon, timezone: "auto",
        start_date: `${year - 6}-12-01`, end_date: iso(new Date(Date.parse(today) - 7 * 86400000)),
        daily: "temperature_2m_max,temperature_2m_min,precipitation_sum",
        temperature_unit: "fahrenheit", precipitation_unit: "inch",
      })).then(({ daily }) => ({ daily, index: new Map(daily.time.map((t, i) => [t, i])) }));
      request.catch(() => history.delete(key)); // try again next time
      history.set(key, request);
    }
    return history.get(key);
  }

  function row(day, icon, chance, low, high) {
    const item = el("li");
    item.append(
      el("span", "", fmt(day, { weekday: "short", month: "short", day: "numeric" })),
      el("span", "", icon),
      el("span", "pop", pct(chance)),
      el("span", "", `${deg(low)} / ${deg(high)}`),
    );
    return item;
  }

  async function show(place, w) {
    const id = ++showing;
    const d = w.daily;
    const wash = carWash(d);
    $("wash-verdict").textContent = wash.verdict;
    $("wash-reason").textContent = wash.reason;
    $("wash-days").replaceChildren(...wash.days.map(({ day, good, wet }) => {
      const item = el("li", good ? "good" : "");
      const mark = good ? "✅" : wet ? "🌧️" : "✖️";
      item.title = good ? "Good day to wash" : wet ? "Rain or snow likely" : "Too soon before rain, or freezing";
      item.setAttribute("aria-label", `${fmt(day, { weekday: "long" })}: ${item.title}`);
      item.append(el("span", "", fmt(day, { weekday: "short" })), el("span", "", mark));
      return item;
    }));

    // The last forecast day can arrive empty; past averages cover it instead.
    let end = 7;
    while (end < d.time.length && d.temperature_2m_max[end] != null) end++;
    $("longer").replaceChildren(...d.time.slice(7, end).map((day, i) => {
      const j = i + 7;
      return row(day, describe(d.weather_code[j]).icon, d.precipitation_probability_max[j],
        d.temperature_2m_min[j], d.temperature_2m_max[j]);
    }));

    const today = d.time[0];
    const later = [];
    for (let i = end; i < 30; i++) later.push(iso(new Date(Date.parse(today) + i * 86400000)));
    $("typical").replaceChildren();
    $("typical-note").textContent = "Loading past weather…";
    try {
      const past = await loadHistory(place, today);
      if (id !== showing) return;
      $("typical").replaceChildren(...later.map((day) => {
        const t = typical(past, day);
        return row(day, "", t.rain, t.low, t.high);
      }));
      $("typical-note").textContent = "Not a forecast: averages for the same week over the last 5 years. "
        + "The percentage is how often it rained or snowed.";
    } catch {
      if (id === showing) $("typical-note").textContent = "Couldn't load past weather for these dates.";
    }
  }

  return { show, carWash, typical };
})();
