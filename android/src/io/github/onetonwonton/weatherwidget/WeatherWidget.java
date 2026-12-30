package io.github.onetonwonton.weatherwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

import java.util.Date;

/** Each widget has its own ZIP code. Tap the bottom line to refresh, anywhere else to open the app. */
public class WeatherWidget extends AppWidgetProvider {
    private static final String APP_URL = "https://onetonwonton.github.io/weather-app/";

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("widgets", Context.MODE_PRIVATE);
    }

    static Intent updateIntent(Context context, int id) {
        return new Intent(context, WeatherWidget.class)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[] {id});
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        PendingResult pending = goAsync(); // keeps the receiver alive during the download
        new Thread(() -> {
            try {
                for (int id : ids) update(context, manager, id);
            } finally {
                pending.finish();
            }
        }).start();
    }

    private static void update(Context context, AppWidgetManager manager, int id) {
        SharedPreferences prefs = prefs(context);
        String name = prefs.getString("name" + id, null);
        if (name == null) return; // not set up yet

        String updated;
        try {
            Weather.Now now = Weather.fetch(
                    Double.parseDouble(prefs.getString("lat" + id, "0")),
                    Double.parseDouble(prefs.getString("lon" + id, "0")));
            updated = DateFormat.getTimeFormat(context).format(new Date());
            prefs.edit()
                    .putString("temp" + id, "Actual " + now.temperature + "°F")
                    .putString("feels" + id, now.feels + "°F")
                    .putString("rain" + id, percent(now.rainThisHour) + " precip. this hour\n"
                            + percent(now.rainNext12) + " peak next 12h")
                    .putString("at" + id, updated)
                    .apply();
            updated = (now.fromNws ? "as of " : "backup, ") + updated + "  ↻";
        } catch (Exception error) {
            // Keep the last numbers, but say how old they are.
            String last = prefs.getString("at" + id, null);
            updated = last == null ? "No connection  ↻" : "Old: " + last + "  ↻";
        }

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        views.setTextViewText(R.id.place, name);
        views.setTextViewText(R.id.actual, prefs.getString("temp" + id, "Actual --"));
        views.setTextViewText(R.id.feels, prefs.getString("feels" + id, "--"));
        views.setTextViewText(R.id.rain, prefs.getString("rain" + id, ""));
        views.setTextViewText(R.id.updated, updated);
        views.setContentDescription(R.id.feels, "Feels like " + prefs.getString("feels" + id, "unknown"));

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        views.setOnClickPendingIntent(R.id.updated,
                PendingIntent.getBroadcast(context, id, updateIntent(context, id), flags));
        views.setOnClickPendingIntent(R.id.root,
                PendingIntent.getActivity(context, id, new Intent(Intent.ACTION_VIEW, Uri.parse(APP_URL)), flags));
        manager.updateAppWidget(id, views);
    }

    private static String percent(int value) {
        return value < 0 ? "--" : value + "%";
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        SharedPreferences.Editor editor = prefs(context).edit();
        for (int id : ids) {
            for (String key : new String[] {"name", "lat", "lon", "temp", "feels", "rain", "at"}) editor.remove(key + id);
        }
        editor.apply();
    }
}
