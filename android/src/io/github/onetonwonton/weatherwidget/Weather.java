package io.github.onetonwonton.weatherwidget;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.TextStyle;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** The same free services the web app uses. */
final class Weather {
    static final int HOURS = 5;

    static final class Place {
        String name;
        double lat, lon;
    }

    /** Everything the widget draws. */
    static final class Report {
        int temperature, feels, wind, code, rainNow = -1, rainNext12 = -1; // -1: no value
        boolean day, fromNws;
        String[] hourLabel = new String[HOURS];
        String[] hourIcon = new String[HOURS];
        int[] hourFeels = new int[HOURS];
        String wash;
    }

    /** Returns null when the ZIP code does not exist. */
    static Place lookup(String zip) throws IOException, JSONException {
        JSONObject data;
        try {
            data = get("https://api.zippopotam.us/us/" + zip);
        } catch (FileNotFoundException notFound) {
            return null;
        }
        JSONObject p = data.getJSONArray("places").getJSONObject(0);
        Place place = new Place();
        place.name = p.getString("place name");
        place.lat = Double.parseDouble(p.getString("latitude"));
        place.lon = Double.parseDouble(p.getString("longitude"));
        return place;
    }

    static String icon(int code, boolean day) {
        if (code >= 95) return "⛈️";
        if (code == 71 || code == 73 || code == 75 || code == 77 || code == 85 || code == 86) return "🌨️";
        if (code >= 51) return "🌧️";
        if (code >= 45 && code <= 48) return "🌫️";
        if (code == 3) return "☁️";
        if (code == 2) return day ? "⛅" : "☁️";
        return day ? "☀️" : "🌙";
    }

    static Report fetch(double lat, double lon) throws IOException, JSONException {
        JSONObject data = get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&timezone=auto&forecast_days=13&temperature_unit=fahrenheit&wind_speed_unit=mph"
                + "&current=temperature_2m,apparent_temperature,weather_code,is_day,wind_speed_10m"
                + "&hourly=apparent_temperature,precipitation_probability,weather_code,is_day"
                + "&daily=precipitation_probability_max,temperature_2m_max");
        JSONObject current = data.getJSONObject("current");
        JSONObject hourly = data.getJSONObject("hourly");
        JSONObject daily = data.getJSONObject("daily");
        JSONArray times = hourly.getJSONArray("time");
        JSONArray chances = hourly.getJSONArray("precipitation_probability");

        Report report = new Report();
        report.temperature = (int) Math.round(current.getDouble("temperature_2m"));
        report.feels = (int) Math.round(current.getDouble("apparent_temperature"));
        report.wind = (int) Math.round(current.getDouble("wind_speed_10m"));
        report.code = current.getInt("weather_code");
        report.day = current.getInt("is_day") == 1;

        // Weather Service temperatures replace Open-Meteo's when it can be reached.
        Map<String, Double> nws = new HashMap<>();
        try {
            useNws(report, nws, lat, lon);
        } catch (Exception unavailable) {
            nws.clear(); // the widget marks these as backup
        }

        String thisHour = current.getString("time").substring(0, 13);
        for (int i = 0; i < times.length(); i++) {
            if (!times.getString(i).startsWith(thisHour)) continue;
            if (!chances.isNull(i)) report.rainNow = chances.getInt(i);
            for (int j = i; j < Math.min(i + 12, chances.length()); j++) {
                if (!chances.isNull(j)) report.rainNext12 = Math.max(report.rainNext12, chances.getInt(j));
            }
            for (int slot = 0; slot < HOURS; slot++) {
                int j = i + 1 + slot * 2; // every other hour, starting with the next one
                String time = times.getString(j);
                int hour = Integer.parseInt(time.substring(11, 13));
                report.hourLabel[slot] = (hour % 12 == 0 ? 12 : hour % 12) + (hour < 12 ? " AM" : " PM");
                report.hourIcon[slot] = icon(hourly.getJSONArray("weather_code").getInt(j),
                        hourly.getJSONArray("is_day").getInt(j) == 1);
                Double override = nws.get(time.substring(0, 13));
                report.hourFeels[slot] = (int) Math.round(override != null ? override
                        : hourly.getJSONArray("apparent_temperature").getDouble(j));
            }
            break;
        }

        JSONArray dates = daily.getJSONArray("time");
        double[] chance = new double[dates.length()];
        double[] high = new double[dates.length()];
        for (int i = 0; i < dates.length(); i++) {
            chance[i] = daily.getJSONArray("precipitation_probability_max").optDouble(i, Double.NaN);
            high[i] = daily.getJSONArray("temperature_2m_max").optDouble(i, Double.NaN);
        }
        int best = CarWash.bestDay(chance, high);
        if (best == 0) report.wash = "🚗 Good day to wash the car";
        else if (best < 0) report.wash = "🚗 No good car wash day soon";
        else report.wash = "🚗 Hold the car wash until " + (best == 1 ? "tomorrow"
                : LocalDate.parse(dates.getString(best)).getDayOfWeek()
                        .getDisplayName(TextStyle.SHORT, Locale.US));
        return report;
    }

    /** Fills in the current reading, and feels-like for each coming hour. */
    private static void useNws(Report report, Map<String, Double> byHour, double lat, double lon)
            throws IOException, JSONException {
        JSONObject point = get(String.format(Locale.US, "https://api.weather.gov/points/%.4f,%.4f", lat, lon));
        JSONArray periods = get(point.getJSONObject("properties").getString("forecastHourly"))
                .getJSONObject("properties").getJSONArray("periods");
        long time = System.currentTimeMillis();
        for (int i = 0; i < periods.length(); i++) {
            JSONObject p = periods.getJSONObject(i);
            if (OffsetDateTime.parse(p.getString("endTime")).toInstant().toEpochMilli() <= time) continue;
            double temp = p.getDouble("temperature");
            double wind = Double.parseDouble(p.getString("windSpeed").split(" ")[0]);
            double humidity = p.getJSONObject("relativeHumidity").optDouble("value", 50);
            double feels = FeelsLike.of(temp, wind, humidity);
            byHour.put(p.getString("startTime").substring(0, 13), feels);
            if (!report.fromNws) {
                report.temperature = (int) Math.round(temp);
                report.feels = (int) Math.round(feels);
                report.wind = (int) Math.round(wind);
                report.fromNws = true;
            }
        }
    }

    private static JSONObject get(String address) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(4000);
        connection.setReadTimeout(4000);
        // The Weather Service asks every client to identify itself.
        connection.setRequestProperty("User-Agent", "weather-app-widget");
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) != -1; ) bytes.write(buffer, 0, n);
            return new JSONObject(bytes.toString("UTF-8"));
        } finally {
            connection.disconnect();
        }
    }
}
