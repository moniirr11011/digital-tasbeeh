package com.monirul.noor;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/** The app's main window. Shows the Ibadah 360 screens and connects them to Android (alarms, adhan, permissions). */
public class MainActivity extends Activity {
  static final String HOME = "https://moniirr11011.github.io/digital-tasbeeh/";
  static final int REQ_NOTIF = 11, REQ_LOC = 12, REQ_FILE = 13;
  private WebView web;
  Billing billing;
  private FrameLayout root;
  private boolean loaded, failed;
  private String pendingOpen;
  private String geoOrigin; private GeolocationPermissions.Callback geoCb;
  private ValueCallback<Uri[]> fileCb;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Notes.channels(this);
    root = new FrameLayout(this);
    root.setBackgroundColor(0xFF0F1F26);
    web = new WebView(this);
    root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    setContentView(root);
    // keep the page clear of the status bar, the navigation bar and the keyboard
    root.setOnApplyWindowInsetsListener((v, in) -> {
      if (Build.VERSION.SDK_INT >= 30) {
        android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
        v.setPadding(s.left, s.top, s.right, s.bottom);
        return WindowInsets.CONSUMED;      // the page must not add the same gaps a second time
      }
      v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
      return in.consumeSystemWindowInsets();
    });

    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setDatabaseEnabled(true);
    s.setGeolocationEnabled(true);
    s.setMediaPlaybackRequiresUserGesture(false);
    s.setTextZoom(100);
    s.setSupportMultipleWindows(false);
    s.setUserAgentString(s.getUserAgentString() + " Ibadah360Native/2");
    web.setOverScrollMode(View.OVER_SCROLL_NEVER);
    web.setBackgroundColor(0xFF0F1F26);
    web.addJavascriptInterface(new Bridge(this), "IbadahNative");
    try { billing = new Billing(this); } catch (Exception e) { billing = null; }   // no Play Store on this phone: the app still works

    web.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
        Uri u = r.getUrl();
        if (u.toString().startsWith(HOME)) return false;
        if (!r.isForMainFrame()) return false;
        try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { /* no app for this link */ }
        return true;
      }
      @Override public void onPageStarted(WebView v, String url, Bitmap f) { failed = false; }
      @Override public void onPageFinished(WebView v, String url) {
        if (failed) return;
        loaded = true;
        if (pendingOpen != null) { openView(pendingOpen); pendingOpen = null; }
        if (pendingToken != null) { final String tk = pendingToken; pendingToken = null; v.postDelayed(() -> sendToken(tk), 1500); }
      }
      @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
        if (!r.isForMainFrame()) return;
        failed = true; loaded = false;
        v.loadDataWithBaseURL(null, "<html><meta name=viewport content='width=device-width,initial-scale=1'><body style='margin:0;background:#0f1f26;color:#fff;font-family:sans-serif;display:flex;flex-direction:column;align-items:center;justify-content:center;height:100vh;text-align:center;padding:24px;box-sizing:border-box'>"
            + "<div style='font-size:56px'>🕌</div><h2>Ibadah 360</h2><p style='opacity:.8;line-height:1.6'>The first start needs the internet once.<br>প্রথমবার চালু করতে একবার ইন্টারনেট লাগবে।</p>"
            + "<button onclick=\"location.href='" + HOME + "index.html'\" style='margin-top:14px;padding:14px 28px;border:0;border-radius:16px;background:#13b3a6;color:#fff;font-size:17px'>Try again · আবার চেষ্টা</button></body></html>", "text/html", "utf-8", null);
      }
    });

    web.setWebChromeClient(new WebChromeClient() {
      @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) { cb.invoke(origin, true, false); return; }
        geoOrigin = origin; geoCb = cb;
        requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
      }
      @Override public void onPermissionRequest(PermissionRequest r) { r.deny(); }
      @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
        if (fileCb != null) fileCb.onReceiveValue(null);
        fileCb = cb;
        try { startActivityForResult(p.createIntent(), REQ_FILE); return true; }
        catch (Exception e) { fileCb = null; return false; }
      }
    });

    if (Build.VERSION.SDK_INT >= 33) {
      getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
    }

    String open = getIntent() == null ? null : getIntent().getStringExtra("open");
    if (b != null) web.restoreState(b);
    pendingToken = authToken(getIntent());
    if (b == null || web.getUrl() == null) web.loadUrl(HOME + "index.html" + (clean(open) != null ? "?open=" + clean(open) : ""));
    try { Scheduler.schedule(this); } catch (Exception e) { /* nothing stored yet */ }    selfTest(getIntent());
  }

  /** test builds only: `adb shell am start ... --es selftest '<event json>'` plays one alert, for the automatic check */
  private void selfTest(Intent i) {
    if (i == null || (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) return;
    String ev = i.getStringExtra("selftest");
    if (ev == null) return;
    if (i.getBooleanExtra("later", false)) { android.util.Log.i("Ibadah360", "selftest later armed=" + new Bridge(this).testLater(ev)); return; }
    try { AlarmReceiver.handle(this, ev, true); } catch (Exception e) { android.util.Log.e("Ibadah360", "selftest", e); }
  }

  private String pendingToken;
  /** ibadah360://auth?gt=<Google ID token> sent back by the Chrome sign-in page */
  private static String authToken(Intent i) {
    if (i == null || i.getData() == null) return null;
    Uri d = i.getData();
    if (!"ibadah360".equals(d.getScheme()) || !"auth".equals(d.getHost())) return null;
    String t = d.getQueryParameter("gt");
    if (t == null) t = i.getStringExtra("gt");
    return t != null && t.matches("[A-Za-z0-9._\\-]{20,4096}") ? t : null;
  }
  private void sendToken(String t) {
    web.evaluateJavascript("window.nativeGoogleLink&&window.nativeGoogleLink('" + t + "')", null);
  }

  private static String clean(String v) { return v != null && v.matches("[a-z]{1,20}") ? v : null; }

  private void openView(String v) {
    if (clean(v) == null) return;
    web.evaluateJavascript("window.nativeOpen&&window.nativeOpen('" + v + "')", null);
  }

  @Override protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    selfTest(i);
    String tok = authToken(i);
    if (tok != null) { if (loaded) sendToken(tok); else pendingToken = tok; return; }
    String open = i.getStringExtra("open");
    if (open == null) return;
    if (loaded) openView(open); else pendingOpen = open;
  }

  /** back: first let the page close a sheet or return to Home; then leave the app */
  private void goBack() {
    if (!loaded) { moveTaskToBack(true); return; }
    web.evaluateJavascript("(function(){try{return !!(window.nativeBack&&window.nativeBack())}catch(e){return false}})()", r -> {
      if (!"true".equals(r)) moveTaskToBack(true);
    });
  }
  @SuppressWarnings("deprecation")
  @Override public void onBackPressed() { goBack(); }

  boolean shouldAskNotif() {
    // Android shows its own question only the first two times; after that we must send the person to settings
    int n = Store.p(this).getInt("askN", 0);
    Store.p(this).edit().putInt("askN", n + 1).apply();
    return n < 2;
  }

  void applyTheme(boolean dark, String bg) {
    int c;
    try { c = Color.parseColor(bg); } catch (Exception e) { c = dark ? 0xFF0F1F26 : 0xFFE8F6FC; }
    root.setBackgroundColor(c);
    web.setBackgroundColor(c);
    View d = getWindow().getDecorView();
    int f = d.getSystemUiVisibility();
    int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    d.setSystemUiVisibility(dark ? (f & ~light) : (f | light));
  }

  @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
    super.onRequestPermissionsResult(req, perms, res);
    if (req == REQ_LOC && geoCb != null) {
      boolean ok = false;
      for (int r : res) ok |= r == PackageManager.PERMISSION_GRANTED;
      geoCb.invoke(geoOrigin, ok, false);
      geoCb = null;
    }
    if (req == REQ_NOTIF && loaded) web.evaluateJavascript("window.nativeChanged&&window.nativeChanged()", null);
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);
    if (req == REQ_FILE && fileCb != null) {
      fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
      fileCb = null;
    }
  }

  @Override protected void onResume() {
    super.onResume();
    web.onResume();
    if (loaded) web.evaluateJavascript("window.nativeChanged&&window.nativeChanged()", null);
    if (billing != null) billing.refresh();
  }
  void js(String code) { if (web != null && loaded) web.evaluateJavascript(code, null); }
  @Override protected void onPause() { web.onPause(); super.onPause(); }
  @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); web.saveState(out); }
  @Override protected void onDestroy() {
    if (billing != null) billing.end();
    if (web != null) { root.removeView(web); web.destroy(); }
    super.onDestroy();
  }
}
