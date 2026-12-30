package io.github.onetonwonton.weatherwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

import java.util.Date;

/** Each widget follows the phone or keeps one ZIP code. Tap the bottom line to refresh, anywhere else to open the app. */
public class WeatherWidget extends AppWidgetProvider {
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

        boolean follow = prefs.getBoolean("follow" + id, false);
        // If the phone can't be found, the last spot stays.
        boolean located = follow && Locator.remember(context, id);
        name = prefs.getString("name" + id, name);

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        // Saved as "Town 12345"; the small widget shows just the ZIP code.
        String zip = name.substring(name.lastIndexOf(' ') + 1);
        views.setTextViewText(R.id.place, follow ? "📍 " + zip : zip);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        views.setOnClickPendingIntent(R.id.updated,
                PendingIntent.getBroadcast(context, id, updateIntent(context, id), flags));
        views.setOnClickPendingIntent(R.id.root,
                PendingIntent.getActivity(context, id, new Intent(context, MainActivity.class), flags));

        // Following needs "Allow all the time"; tapping the bottom line then fixes it.
        boolean blocked = follow && !Locator.allTheTime(context);
        if (blocked) {
            Intent setup = new Intent(context, SetupActivity.class)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            views.setOnClickPendingIntent(R.id.updated,
                    PendingIntent.getActivity(context, id, setup, flags));
        }
        if (follow && prefs.getString("lat" + id, null) == null) {
            views.setTextViewText(R.id.updated, blocked ? "Allow location" : "No location  ↻");
            manager.updateAppWidget(id, views);
            return;
        }

        try {
            Weather.Report report = Weather.fetch(
                    Double.parseDouble(prefs.getString("lat" + id, "0")),
                    Double.parseDouble(prefs.getString("lon" + id, "0")));
            String time = DateFormat.getTimeFormat(context).format(new Date());
            draw(views, report);
            String note = blocked ? "Allow location" : follow && !located ? "last spot · " + time + "  ↻"
                    : (report.fromNws ? "" : "backup · ")
                    + "12h: " + percent(report.rainNext12) + " · " + time + " ↻";
            views.setTextViewText(R.id.updated, note);
            prefs.edit().putString("at" + id, time).apply();
            manager.updateAppWidget(id, views);
        } catch (Exception error) {
            // Change only the bottom line of what's showing, and say how old it is.
            String last = prefs.getString("at" + id, null);
            views.setTextViewText(R.id.updated, last == null ? "No connection  ↻" : "Old: " + last + "  ↻");
            if (last == null) manager.updateAppWidget(id, views);
            else manager.partiallyUpdateAppWidget(id, views);
        }
    }

    private static void draw(RemoteViews views, Weather.Report report) {
        views.setInt(R.id.root, "setBackgroundResource", background(report.code, report.day));
        views.setImageViewResource(R.id.art, art(report.code, report.day));
        views.setTextViewText(R.id.feels, report.feels + "°");
        views.setContentDescription(R.id.feels, "Feels like " + report.feels + " degrees");
        views.setTextViewText(R.id.actual, "Actual " + report.temperature + "°F");
        views.setTextViewText(R.id.rain, "Rain " + percent(report.rainNow));
    }

    private static boolean snow(int code) {
        return code == 71 || code == 73 || code == 75 || code == 77 || code == 85 || code == 86;
    }

    /** The picture in the corner. */
    private static int art(int code, boolean day) {
        if (code >= 95) return R.drawable.art_storm;
        if (snow(code)) return R.drawable.art_snow;
        if (code >= 51) return R.drawable.art_rain;
        if (code >= 45) return R.drawable.art_fog;
        if (code == 3) return R.drawable.art_cloud;
        if (code == 2) return day ? R.drawable.art_partly_day : R.drawable.art_partly_night;
        return day ? R.drawable.art_day : R.drawable.art_night;
    }

    private static int background(int code, boolean day) {
        if (code >= 95) return R.drawable.bg_storm;
        if (snow(code)) return R.drawable.bg_snow;
        if (code >= 51) return R.drawable.bg_rain;
        if (code >= 3) return R.drawable.bg_cloudy;
        if (code == 2 && !day) return R.drawable.bg_night;
        return day ? R.drawable.bg_day : R.drawable.bg_night;
    }

    private static String percent(int value) {
        return value < 0 ? "--" : value + "%";
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        SharedPreferences.Editor editor = prefs(context).edit();
        for (int id : ids) {
            for (String key : new String[] {"name", "lat", "lon", "at", "follow"}) editor.remove(key + id);
        }
        editor.apply();
    }
}
