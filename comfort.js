"use strict";

// What to wear, learned from your ratings, plus warnings that ratings never change.
const Comfort = (() => {
  const STORE = "weather.votes";
  const RECENT = 3 * 60 * 60 * 1000; // rating again within this time replaces your last one
  const NEAR = 12; // °F: how far a rating reaches

  // Coldest first. "below" is the feels-like where the next level starts.
  const LEVELS = [
    { below: 1, name: "Dangerously cold", wear: "Heavy parka over thermal layers, face covering, insulated gloves, warm hat and boots. Stay in if you can." },
    { below: 16, name: "Very, very cold", wear: "Heavy winter coat, thermal base layer, sweater, gloves, hat, scarf and warm boots." },
    { below: 32, name: "Very cold", wear: "Winter coat, sweater or hoodie, long pants, gloves and a hat." },
    { below: 45, name: "Cold", wear: "Warm coat, long sleeves and long pants. Gloves if you'll be out a while." },
    { below: 55, name: "Chilly", wear: "Light jacket or thick hoodie with long pants." },
    { below: 65, name: "Cool", wear: "Long sleeves or a light layer you can take off." },
    { below: 75, name: "Comfortable", wear: "T-shirt with pants or shorts." },
    { below: 85, name: "Warm", wear: "Light T-shirt and shorts." },
    { below: 95, name: "Hot", wear: "Loose, light-colored clothes. Bring water." },
    { below: Infinity, name: "Very hot", wear: "As light as you can, plus water, sunscreen and shade." },
  ];

  const standardLevel = (feels) => LEVELS.findIndex((level) => Math.round(feels) < level.below);

  function loadVotes() {
    try {
      const votes = JSON.parse(localStorage.getItem(STORE));
      return Array.isArray(votes) ? votes.filter((v) => Number.isFinite(v.feels) && Number.isFinite(v.shift)) : [];
    } catch {
      return [];
    }
  }

  // How many levels colder (-) or warmer (+) you run around this temperature:
  // nearby ratings count most, and newer ones more than older ones.
  function shiftAt(feels, votes) {
    let sum = 0, total = 0, age = 0;
    for (let i = votes.length - 1; i >= 0; i--) {
      const closeness = 1 - Math.abs(votes[i].feels - feels) / NEAR;
      if (closeness <= 0) continue;
      const weight = closeness * 0.8 ** age++;
      sum += votes[i].shift * weight;
      total += weight;
    }
    return total ? Math.round(sum / total) : 0;
  }

  function advise(feels, votes) {
    const standard = standardLevel(feels);
    let level = Math.min(LEVELS.length - 1, Math.max(0, standard + shiftAt(feels, votes)));
    // In dangerous weather, ratings may only make the advice more protective.
    if (feels <= 15) level = Math.min(level, standard);
    if (feels >= 95) level = Math.max(level, standard);
    return { level, standard, ...LEVELS[level] };
  }

  const isRecent = (vote, feels, now) => now - vote.t < RECENT && Math.abs(vote.feels - feels) < 5;

  // answer: -1 it felt colder than the label, 0 spot on, 1 warmer
  function addVote(votes, feels, answer, now = Date.now()) {
    const last = votes[votes.length - 1];
    const replaces = last && isRecent(last, feels, now);
    const kept = replaces ? votes.slice(0, -1) : votes;
    // "Colder" after a rating a moment ago adjusts from what that rating was answering.
    const base = replaces ? last.base : shiftAt(feels, kept);
    const shift = Math.min(3, Math.max(-3, base + answer));
    return [...kept, { t: now, feels, base, shift, answer }].slice(-200);
  }

  function warnings(w, now) {
    const c = w.current, h = w.hourly;
    const feels = c.apparent_temperature;
    const list = [];
    if (feels <= -18) list.push(["Dangerous cold", "Frostbite can set in on bare skin within 30 minutes. Cover all skin and stay in if you can."]);
    else if (feels <= 0) list.push(["Extreme cold", "Frostbite risk. Cover your face, ears and hands, and keep trips short."]);
    else if (feels <= 15) list.push(["Bitter cold", "Cover your hands and ears and limit time outside."]);
    if (feels >= 103) list.push(["Dangerous heat", "Heat illness can come on fast. Stay somewhere cool and drink water."]);
    else if (feels >= 95) list.push(["Heat warning", "Take it easy outdoors, find shade and drink water often."]);

    if (c.wind_speed_10m >= 25 || c.wind_gusts_10m >= 40) {
      const gusts = `Gusts near ${Math.round(c.wind_gusts_10m)} mph.`;
      list.push(feels <= 40
        ? ["Windy and cold", `${gusts} Wear a windproof outer layer and secure your hood.`]
        : ["Very windy", `${gusts} Watch for loose objects.`]);
    }
    if ([56, 57, 66, 67].includes(c.weather_code)) list.push(["Freezing rain", "Sidewalks and roads may be icy."]);
    if ([75, 86].includes(c.weather_code)) list.push(["Heavy snow", "Wear waterproof boots and allow extra travel time."]);
    if (c.weather_code >= 95) list.push(["Thunderstorm", "Get indoors and stay away from open ground and tall trees."]);

    const ahead = h.apparent_temperature.slice(now, now + 12).filter((v) => v != null);
    const coldest = Math.min(...ahead);
    if (feels > 15 && coldest <= 15) list.push(["Much colder soon", `It will feel like ${Math.round(coldest)}°F within 12 hours.`]);
    return list;
  }

  function extras(w, now) {
    const h = w.hourly;
    const chances = h.precipitation_probability.slice(now, now + 12).filter((v) => v != null);
    if (!chances.length || Math.max(...chances) < 40) return "";
    const snowy = h.weather_code.slice(now, now + 12).some((code) => [71, 73, 75, 77, 85, 86].includes(code));
    return snowy ? "Snow is possible: wear waterproof shoes." : "Take an umbrella.";
  }

  let votes = loadVotes();
  let shown = null; // the weather on screen

  function paint(message = "") {
    const { w, now } = shown;
    const feels = w.current.apparent_temperature;
    const advice = advise(feels, votes);
    $("level").textContent = advice.name;
    $("wear").textContent = [advice.wear, extras(w, now)].filter(Boolean).join(" ");
    $("personal").textContent = advice.level !== advice.standard
      ? `Adjusted for you. The standard label here is "${LEVELS[advice.standard].name.toLowerCase()}".`
      : votes.length ? "" : "Rate it below and the advice will adjust to you.";

    const last = votes[votes.length - 1];
    const answered = last && isRecent(last, feels, Date.now()) ? last.answer : null;
    for (const button of document.querySelectorAll("#vote button")) {
      button.setAttribute("aria-pressed", Number(button.dataset.answer) === answered);
    }
    $("vote-note").textContent = message
      || (votes.length ? `${votes.length} rating${votes.length === 1 ? "" : "s"} saved on this device.` : "");
    $("forget").hidden = !votes.length;

    $("warnings").replaceChildren(...warnings(w, now).map(([title, text]) => {
      const box = el("div", "card warning");
      box.setAttribute("role", "alert");
      box.append(el("strong", "", `⚠️ ${title}`), el("p", "", text));
      return box;
    }));
  }

  function save(message) {
    localStorage.setItem(STORE, JSON.stringify(votes));
    paint(message);
  }

  document.addEventListener("click", (event) => {
    const button = event.target.closest("#vote button");
    if (button && shown) {
      const feels = shown.w.current.apparent_temperature;
      votes = addVote(votes, feels, Number(button.dataset.answer));
      save(`Saved. I'll use this when it feels near ${Math.round(feels)}°F.`);
    } else if (event.target.id === "forget" && confirm("Erase all your comfort ratings on this device?")) {
      votes = [];
      save("Ratings erased.");
    }
  });

  return {
    advise, addVote, warnings,
    show(w, now) {
      shown = { w, now };
      paint();
    },
  };
})();
