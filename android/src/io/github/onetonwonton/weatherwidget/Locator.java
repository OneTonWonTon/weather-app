package io.github.onetonwonton.weatherwidget;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.SystemClock;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Where the phone is, for widgets that follow it. Call off the main thread. */
final class Locator {
    private static final long FRESH_NANOS = TimeUnit.MINUTES.toNanos(10);

    static boolean whileInUse(Context context) {
        return context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** "Allow all the time": needed to look while the app is closed. */
    static boolean allTheTime(Context context) {
        return whileInUse(context)
                && context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** A new fix if one comes quickly, otherwise the last one the phone had, otherwise null. */
    static Location find(Context context) {
        if (!whileInUse(context)) return null;
        LocationManager manager = context.getSystemService(LocationManager.class);
        Location best = null;
        try {
            for (String provider : manager.getProviders(true)) {
                Location last = manager.getLastKnownLocation(provider);
                if (last != null && (best == null
                        || last.getElapsedRealtimeNanos() > best.getElapsedRealtimeNanos())) {
                    best = last;
                }
            }
            if (best != null
                    && SystemClock.elapsedRealtimeNanos() - best.getElapsedRealtimeNanos() < FRESH_NANOS) {
                return best;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    && manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                Location[] found = new Location[1];
                CountDownLatch done = new CountDownLatch(1);
                CancellationSignal cancel = new CancellationSignal();
                manager.getCurrentLocation(LocationManager.NETWORK_PROVIDER, cancel, Runnable::run,
                        location -> {
                            found[0] = location;
                            done.countDown();
                        });
                if (!done.await(3, TimeUnit.SECONDS)) cancel.cancel();
                if (found[0] != null) return found[0];
            }
        } catch (SecurityException refused) {
            return null;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        return best;
    }

    /** The ZIP code at a spot, or null when the phone can't tell. */
    @SuppressWarnings("deprecation") // the replacement needs Android 13
    static String zip(Context context, double lat, double lon) {
        try {
            List<Address> found = new Geocoder(context, Locale.US).getFromLocation(lat, lon, 1);
            return found == null || found.isEmpty() ? null : found.get(0).getPostalCode();
        } catch (Exception unavailable) {
            return null;
        }
    }

    /** Saves the current spot for a widget. False when it couldn't be found. */
    static boolean remember(Context context, int id) {
        Location location = find(context);
        if (location == null) return false;
        String code = zip(context, location.getLatitude(), location.getLongitude());
        WeatherWidget.prefs(context).edit()
                .putString("name" + id, code == null ? "Here" : "Here " + code)
                .putString("lat" + id, String.valueOf(location.getLatitude()))
                .putString("lon" + id, String.valueOf(location.getLongitude()))
                .apply();
        return true;
    }
}
