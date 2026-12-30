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
import java.time.OffsetDateTime;
import java.util.Locale;

/** The same free services the web app uses. */
final class Weather {
    static final class Place {
        String name;
        double lat, lon;
    }

    static final class Now {
        int temperature;
        int feels;
        boolean fromNws;
        int rainThisHour = -1; // -1 means the forecast gave no value
        int rainNext12 = -1;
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

    static Now fetch(double lat, double lon) throws IOException, JSONException {
        JSONObject data = get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&timezone=auto&forecast_days=2&temperature_unit=fahrenheit"
                + "&current=temperature_2m,apparent_temperature&hourly=precipitation_probability");
        JSONObject current = data.getJSONObject("current");
        JSONObject hourly = data.getJSONObject("hourly");
        JSONArray times = hourly.getJSONArray("time");
        JSONArray chances = hourly.getJSONArray("precipitation_probability");

        Now now = new Now();
        now.temperature = (int) Math.round(current.getDouble("temperature_2m"));
        now.feels = (int) Math.round(current.getDouble("apparent_temperature"));
        String thisHour = current.getString("time").substring(0, 13);
        for (int i = 0; i < times.length(); i++) {
            if (!times.getString(i).startsWith(thisHour)) continue;
            if (!chances.isNull(i)) now.rainThisHour = chances.getInt(i);
            for (int j = i; j < Math.min(i + 12, chances.length()); j++) {
                if (!chances.isNull(j)) now.rainNext12 = Math.max(now.rainNext12, chances.getInt(j));
            }
            break;
        }
        try {
            useNws(now, lat, lon);
        } catch (Exception unavailable) {
            // Keep Open-Meteo's temperatures; the widget marks them as backup.
        }
        return now;
    }

    /** Temperature and feels-like from the Weather Service's forecast for this hour. */
    private static void useNws(Now now, double lat, double lon) throws IOException, JSONException {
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
            now.temperature = (int) Math.round(temp);
            now.feels = (int) Math.round(FeelsLike.of(temp, wind, humidity));
            now.fromNws = true;
            return;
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
