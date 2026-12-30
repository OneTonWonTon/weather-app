package io.github.onetonwonton.weatherwidget;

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

/** Asks for the ZIP code of a new (or reconfigured) widget. */
public class SetupActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad);
        TextView message = new TextView(this);
        message.setTextSize(18);
        layout.addView(message);
        setContentView(layout);

        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            message.setText("To add the widget, touch and hold an empty spot on your home screen, "
                    + "choose Widgets, then Feels Like.");
            return;
        }

        // Backing out must leave no half-made widget behind.
        Intent result = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        setResult(RESULT_CANCELED, result);

        message.setText("ZIP code for this widget");
        EditText zip = new EditText(this);
        zip.setInputType(InputType.TYPE_CLASS_NUMBER);
        zip.setFilters(new InputFilter[] {new InputFilter.LengthFilter(5)});
        Button save = new Button(this);
        save.setText("Save");
        layout.addView(zip);
        layout.addView(save);

        save.setOnClickListener(view -> {
            String code = zip.getText().toString();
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
                            .remove("temp" + id).remove("feels" + id).remove("rain" + id).remove("at" + id)
                            .apply();
                    sendBroadcast(WeatherWidget.updateIntent(this, id));
                    setResult(RESULT_OK, result);
                    finish();
                });
            }).start();
        });
    }
}
