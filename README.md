# weather-app

A "feels like" first weather app. Web app now; phone app and widget later.

## Run

Double-click `start.bat`, or run `python app.py --open`. It serves http://127.0.0.1:8722 (this computer only).

## What it shows

- Feels-like temperature as the main number; thermometer reading shown small
- Chance of precipitation: this hour, next 12 hours, hourly and daily
- 📍 Here tab that follows your location, saved ZIP tabs, days 8–30 (forecast to day 16, past averages after) and car wash advice
- 24-hour and 7-day forecasts, weather alerts, humidity, wind, UV, air quality and more
- Saved ZIP code tabs (stored in the browser)
- What to wear, adjusted by your comfort ratings (stored on the device), and severe weather warnings that ratings never change

## Data

US National Weather Service (temperature, feels-like as wind chill or heat index, alerts), Open-Meteo (chance of precipitation, sky, other details, air quality; backup for temperatures; free tier is for non-commercial use), Zippopotam.us (ZIP lookup), BigDataCloud (location to ZIP, device's own location only). No API keys.

## Later

- Phone app: live at https://onetonwonton.github.io/weather-app/ (GitHub Pages). Android: Chrome menu → Install app. iPhone: Safari → Share → Add to Home Screen.
- To publish changes: commit, then `git push` and `git subtree push --prefix static origin gh-pages`.
- Android app and widget in one package: `android/` (the app shows the published web app). Build with `python android/build.py`, which writes `android/build/feels-like-v<version>.apk` (Android 10 or newer). Back up `android/debug.keystore`: updates only install over an app signed with the same key.
- iPhone widget: not started.
