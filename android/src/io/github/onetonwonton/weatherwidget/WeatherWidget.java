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

/** Each widget has its own ZIP code. Tap the bottom line to refresh, anywhere else to open the app. */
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

    private static final int[] HOUR = {R.id.hour0, R.id.hour1, R.id.hour2, R.id.hour3, R.id.hour4};
    private static final int[] SKY = {R.id.sky0, R.id.sky1, R.id.sky2, R.id.sky3, R.id.sky4};
    private static final int[] TEMP = {R.id.temp0, R.id.temp1, R.id.temp2, R.id.temp3, R.id.temp4};

    private static void update(Context context, AppWidgetManager manager, int id) {
        SharedPreferences prefs = prefs(context);
        String name = prefs.getString("name" + id, null);
        if (name == null) return; // not set up yet

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        views.setTextViewText(R.id.place, name);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        views.setOnClickPendingIntent(R.id.updated,
                PendingIntent.getBroadcast(context, id, updateIntent(context, id), flags));
        views.setOnClickPendingIntent(R.id.root,
                PendingIntent.getActivity(context, id, new Intent(context, MainActivity.class), flags));

        try {
            Weather.Report report = Weather.fetch(
                    Double.parseDouble(prefs.getString("lat" + id, "0")),
                    Double.parseDouble(prefs.getString("lon" + id, "0")));
            String time = DateFormat.getTimeFormat(context).format(new Date());
            draw(views, report);
            views.setTextViewText(R.id.updated, (report.fromNws ? "" : "backup · ") + time + "  ↻");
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
        views.setTextViewText(R.id.sky, Weather.icon(report.code, report.day));
        views.setTextViewText(R.id.feels, report.feels + "°F");
        views.setContentDescription(R.id.feels, "Feels like " + report.feels + " degrees");
        views.setTextViewText(R.id.actual, "🌡️ Actual " + report.temperature + "°F");
        views.setTextViewText(R.id.rain, "💧 Now " + percent(report.rainNow));
        views.setTextViewText(R.id.peak, "☂️ 12h peak " + percent(report.rainNext12));
        views.setTextViewText(R.id.wind, "💨 " + report.wind + " mph");
        for (int i = 0; i < Weather.HOURS; i++) {
            if (report.hourLabel[i] == null) continue;
            views.setTextViewText(HOUR[i], report.hourLabel[i]);
            views.setTextViewText(SKY[i], report.hourIcon[i]);
            views.setTextViewText(TEMP[i], report.hourFeels[i] + "°");
        }
        views.setTextViewText(R.id.wash, report.wash);
    }

    private static int background(int code, boolean day) {
        if (code >= 95) return R.drawable.bg_storm;
        if (code == 71 || code == 73 || code == 75 || code == 77 || code == 85 || code == 86) return R.drawable.bg_snow;
        if (code >= 51) return R.drawable.bg_rain;
        if (code >= 2) return R.drawable.bg_cloudy;
        return day ? R.drawable.bg_day : R.drawable.bg_night;
    }

    private static String percent(int value) {
        return value < 0 ? "--" : value + "%";
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        SharedPreferences.Editor editor = prefs(context).edit();
        for (int id : ids) {
            for (String key : new String[] {"name", "lat", "lon", "at"}) editor.remove(key + id);
        }
        editor.apply();
    }
}
