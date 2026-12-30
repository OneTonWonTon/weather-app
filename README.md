# weather-app

A "feels like" first weather app. Web app now; phone app and widget later.

## Run

Double-click `start.bat`, or run `python app.py --open`. It serves http://127.0.0.1:8722 (this computer only).

## What it shows

- Feels-like temperature as the main number; thermometer reading shown small
- Chance of precipitation: this hour, next 12 hours, hourly and daily
- 24-hour and 7-day forecasts, weather alerts, humidity, wind, UV, air quality and more
- Saved ZIP code tabs (stored in the browser)

## Data

Open-Meteo (forecast, air quality; free tier is for non-commercial use), US National Weather Service (alerts), Zippopotam.us (ZIP lookup). No API keys.

## Later

- Phone app: the page is installable (icons, manifest, offline shell). It still needs HTTPS hosting to reach a phone. Then: Android Chrome menu → Install app; iPhone Safari → Share → Add to Home Screen.
- Home screen widget: needs native code (Android or iOS).
