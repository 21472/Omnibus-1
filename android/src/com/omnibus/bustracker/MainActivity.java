package com.omnibus.bustracker;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.webkit.GeolocationPermissions;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.InputStream;
import java.net.URLEncoder;
import java.util.Properties;

/**
 * Thin native shell around the Omnibus web app (assets/omnibus.html).
 * All bus-tracker logic (event sourcing, recipients, state) lives in that
 * file untouched; this class only bridges WebView <-> Android APIs that
 * the page needs but a browser tab wouldn't: runtime location permission
 * for the driver's live GPS share, and handing "Open in Maps" / external
 * links off to the system instead of loading them inside the app.
 */
public class MainActivity extends Activity {

    private WebView webView;
    private static final int LOCATION_PERMISSION_REQUEST = 4201;

    // Pending geolocation prompt, answered once the runtime permission
    // result comes back from the user.
    private String pendingGeoOrigin;
    private GeolocationPermissions.Callback pendingGeoCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        webView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setGeolocationEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleExternalUrl(url);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (hasLocationPermission()) {
                    callback.invoke(origin, true, false);
                    return;
                }
                pendingGeoOrigin = origin;
                pendingGeoCallback = callback;
                requestPermissions(
                        new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION},
                        LOCATION_PERMISSION_REQUEST);
            }
        });

        setContentView(webView);
        webView.loadUrl(buildLoadUrl());
    }

    // Reads assets/server-config.properties (bundled by build.sh from either
    // server-config.properties or the committed .example, which ships with
    // API_BASE empty) and turns it into the query params the web app's own
    // storage shim understands. No server configured -> same single-device
    // localStorage mode as before this existed.
    private String buildLoadUrl() {
        String apiBase = "";
        String apiToken = "";
        try (InputStream in = getAssets().open("server-config.properties")) {
            Properties props = new Properties();
            props.load(in);
            apiBase = props.getProperty("API_BASE", "").trim();
            apiToken = props.getProperty("API_TOKEN", "").trim();
        } catch (Exception e) {
            // no config file, or unreadable — fall back to single-device mode
        }

        StringBuilder url = new StringBuilder("file:///android_asset/omnibus.html?native=1");
        if (!apiBase.isEmpty()) {
            url.append("&api=").append(urlEncode(apiBase));
            if (!apiToken.isEmpty()) {
                url.append("&token=").append(urlEncode(apiToken));
            }
        }
        return url.toString();
    }

    private static String urlEncode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST && pendingGeoCallback != null) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            pendingGeoCallback.invoke(pendingGeoOrigin, granted, false);
            pendingGeoCallback = null;
            pendingGeoOrigin = null;
        }
    }

    // Anything that isn't our own bundled asset — the OpenStreetMap tile/
    // page links, the geo: "Open in Maps" link, Google Fonts — should be
    // handed to the system (browser or a real maps app), not loaded
    // inside this single-purpose WebView.
    private boolean handleExternalUrl(String url) {
        if (url == null || url.startsWith("file:///android_asset/")) {
            return false; // let the WebView load our own page normally
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            // no app can handle it (e.g. no maps app installed) — ignore rather than crash
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && webView.canGoBack()) {
            webView.goBack();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
