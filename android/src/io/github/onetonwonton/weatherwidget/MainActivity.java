package io.github.onetonwonton.weatherwidget;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.GeolocationPermissions;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** The full app: the published web app, shown inside this package. */
public class MainActivity extends Activity {
    static final String APP_URL = "https://onetonwonton.github.io/weather-app/";
    private static final int ASK_LOCATION = 1;

    private WebView web;
    private String locationOrigin;
    private GeolocationPermissions.Callback locationAnswer;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true); // ZIP tabs and ratings
        web.getSettings().setAllowFileAccess(false);

        web.setWebViewClient(new WebViewClient() {
            // Only the app itself stays inside; other links open in the browser.
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request.getUrl().toString().startsWith(APP_URL)) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, request.getUrl()));
                } catch (ActivityNotFoundException ignored) {
                    // no browser to open it with
                }
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (!request.isForMainFrame()) return;
                view.loadDataWithBaseURL(null,
                        "<body style='font:18px sans-serif;padding:32px;text-align:center'>"
                                + "<p>Couldn't open the app. Check your connection.</p>"
                                + "<p><a href='" + APP_URL + "'>Try again</a></p></body>",
                        "text/html", "UTF-8", null);
            }
        });

        // A WebChromeClient also makes the page's confirm boxes work.
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin,
                    GeolocationPermissions.Callback callback) {
                if (!Uri.parse(APP_URL).getHost().equals(Uri.parse(origin).getHost())) {
                    callback.invoke(origin, false, false);
                } else if (mayLocate()) {
                    callback.invoke(origin, true, false);
                } else {
                    locationOrigin = origin;
                    locationAnswer = callback;
                    requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, ASK_LOCATION);
                }
            }
        });

        setContentView(web);
        web.loadUrl(APP_URL);
    }

    private boolean mayLocate() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code != ASK_LOCATION || locationAnswer == null) return;
        locationAnswer.invoke(locationOrigin, mayLocate(), false);
        locationAnswer = null;
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
