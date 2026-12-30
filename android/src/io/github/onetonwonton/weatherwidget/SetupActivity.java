package io.github.onetonwonton.weatherwidget;

import android.Manifest;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Sets up a new (or reconfigured) widget: follow the phone, or keep one ZIP code. */
public class SetupActivity extends Activity {
    private static final int ASK_WHILE_IN_USE = 1, ASK_ALL_THE_TIME = 2;

    private int id;
    private Intent result;
    private TextView message;
    private Button follow;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad);
        message = new TextView(this);
        message.setTextSize(18);
        layout.addView(message);
        setContentView(layout);

        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish(); // only used for setting up a widget
            return;
        }

        // Backing out must leave no half-made widget behind.
        result = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        setResult(RESULT_CANCELED, result);

        message.setText("The widget can follow where you are. When asked, choose "
                + "\"Allow all the time\" so it can update while the app is closed.");
        follow = new Button(this);
        follow.setText("Follow my location");
        TextView or = new TextView(this);
        or.setText("Or keep one ZIP code:");
        or.setPadding(0, pad, 0, 0);
        EditText zip = new EditText(this);
        zip.setInputType(InputType.TYPE_CLASS_NUMBER);
        zip.setFilters(new InputFilter[] {new InputFilter.LengthFilter(5)});
        Button save = new Button(this);
        save.setText("Use this ZIP");
        layout.addView(follow);
        layout.addView(or);
        layout.addView(zip);
        layout.addView(save);

        follow.setOnClickListener(view -> askForLocation());
        save.setOnClickListener(view -> useZip(zip.getText().toString(), save));
    }

    private void askForLocation() {
        if (!Locator.whileInUse(this)) {
            requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, ASK_WHILE_IN_USE);
        } else if (!Locator.allTheTime(this)) {
            // Android only allows this as a second, separate question.
            requestPermissions(new String[] {Manifest.permission.ACCESS_BACKGROUND_LOCATION},
                    ASK_ALL_THE_TIME);
        } else {
            useLocation();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (results.length == 0) return; // interrupted
        if (!Locator.whileInUse(this)) {
            message.setText("Location wasn't allowed. Allow it in the app's settings, "
                    + "or use a ZIP code below.");
        } else if (code == ASK_WHILE_IN_USE && !Locator.allTheTime(this)) {
            askForLocation();
        } else {
            useLocation(); // without "all the time" the widget says so
        }
    }

    private void useLocation() {
        follow.setEnabled(false);
        message.setText("Finding you…");
        WeatherWidget.prefs(this).edit()
                .putString("name" + id, "Here")
                .putBoolean("follow" + id, true)
                .remove("lat" + id).remove("lon" + id).remove("at" + id)
                .apply();
        new Thread(() -> {
            Locator.remember(this, id);
            runOnUiThread(this::done);
        }).start();
    }

    private void useZip(String code, Button save) {
        if (!code.matches("\\d{5}")) {
            message.setText("A ZIP code is 5 digits.");
            return;
        }
        save.setEnabled(false);
        message.setText("Looking up ZIP code…");
        new Thread(() -> {
            Weather.Place place = null;
            String problem = null;
            try {
                place = Weather.lookup(code);
                if (place == null) problem = "ZIP code " + code + " was not found.";
            } catch (Exception error) {
                problem = "Couldn't look up that ZIP code. Check your connection.";
            }
            Weather.Place found = place;
            String failed = problem;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (failed != null) {
                    message.setText(failed);
                    save.setEnabled(true);
                    return;
                }
                WeatherWidget.prefs(this).edit()
                        .putString("name" + id, found.name + " " + code)
                        .putString("lat" + id, String.valueOf(found.lat))
                        .putString("lon" + id, String.valueOf(found.lon))
                        .putBoolean("follow" + id, false)
                        .remove("at" + id)
                        .apply();
                done();
            });
        }).start();
    }

    private void done() {
        if (isFinishing() || isDestroyed()) return;
        sendBroadcast(WeatherWidget.updateIntent(this, id));
        setResult(RESULT_OK, result);
        finish();
    }
}
