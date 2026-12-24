package com.monirul.noor;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import org.json.JSONObject;

/** What the app's screens can ask Android to do. Exposed to the page as window.IbadahNative. */
final class Bridge {
  private final MainActivity a;
  Bridge(MainActivity a) { this.a = a; }

  /** {v, sdk, notif, exact, fsi, playing} */
  @JavascriptInterface public String info() {
    JSONObject o = new JSONObject();
    try {
      o.put("v", a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName);
      o.put("sdk", Build.VERSION.SDK_INT);
      o.put("notif", Build.VERSION.SDK_INT < 33 ? Notes.nm(a).areNotificationsEnabled()
          : a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED && Notes.nm(a).areNotificationsEnabled());
      o.put("exact", Scheduler.exactAllowed(a));
      o.put("fsi", Notes.canFullScreen(a));
      o.put("playing", AdhanService.playing);
      o.put("batt", ((android.os.PowerManager) a.getSystemService(android.content.Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(a.getPackageName()));
    } catch (Exception e) { /* partial info is fine */ }
    return o.toString();
  }

  /** the full list of upcoming alerts; returns how many were armed */
  @JavascriptInterface public int schedule(String json) {
    Store.setEvents(a, json);
    try { return Scheduler.schedule(a); } catch (Exception e) { return -1; }
  }

  /** Premium through Google Play: state as JSON, the Play payment sheet, and Play's own subscription page */
  @JavascriptInterface public String proState() { return a.billing == null ? "{\"active\":false,\"ready\":false,\"err\":\"noplay\"}" : a.billing.state(); }
  @JavascriptInterface public void buyPro() { if (a.billing != null) a.billing.buy(); }
  @JavascriptInterface public void proRefresh() { if (a.billing != null) a.billing.refresh(); }
  @JavascriptInterface public void manageSub() {
    open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions?sku=" + Billing.PRODUCT + "&package=" + a.getPackageName())));
  }

  @JavascriptInterface public void googleSignIn() { GSignIn.start(a); }
  /** opens the app's own Google sign-in page in Chrome (fallback when Android's sign-in fails) */
  @JavascriptInterface public void googleSignInChrome() {
    try { a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(MainActivity.HOME + "applogin.html"))); } catch (Exception ignored) {}
  }
  @JavascriptInterface public void setPrayed(String day, String csv) { Store.setPrayed(a, day, csv); }

  @JavascriptInterface public void askNotif() {
    a.runOnUiThread(() -> {
      if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
          && a.shouldAskNotif()) a.requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, MainActivity.REQ_NOTIF);
      else open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
    });
  }

  @JavascriptInterface public void askExact() {
    if (Build.VERSION.SDK_INT >= 31) open(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + a.getPackageName())));
  }

  @JavascriptInterface public void askFullScreen() {
    if (Build.VERSION.SDK_INT >= 34) open(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + a.getPackageName())));
  }

  /** Android's own one-tap question: "let this app run in the background without battery limits?" */
  @JavascriptInterface public void askBattery() {
    open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + a.getPackageName())));
  }

  @JavascriptInterface public void appSettings() {
    open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
  }

  /** play one alert right now, exactly as it would arrive */
  @JavascriptInterface public void test(String ev) {
    try { AlarmReceiver.handle(a, ev, true); } catch (Exception e) { /* ignore */ }
  }

  /** arm one alert on its own alarm (kept apart from the daily list, so a refresh of the list cannot remove it) */
  @JavascriptInterface public boolean testLater(String ev) {
    try {
      JSONObject o = new JSONObject(ev);
      android.app.AlarmManager am = (android.app.AlarmManager) a.getSystemService(android.content.Context.ALARM_SERVICE);
      android.app.PendingIntent p = Scheduler.pi(a, o.optInt("id", 999001), ev);
      long t = o.optLong("t", System.currentTimeMillis() + 10000);
      Scheduler.arm(a, am, o.optString("k"), t, p, Scheduler.exactAllowed(a));
      return true;
    } catch (Exception e) { return false; }
  }

  @JavascriptInterface public void stopAdhan() {
    try { a.startService(new Intent(a, AdhanService.class).setAction(AdhanService.STOP)); } catch (Exception e) { /* ignore */ }
  }

  @JavascriptInterface public void share(String title, String text) {
    Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text);
    a.runOnUiThread(() -> { try { a.startActivity(Intent.createChooser(s, title)); } catch (Exception e) { /* ignore */ } });
  }

  @JavascriptInterface public void theme(boolean dark, String bg) { a.runOnUiThread(() -> a.applyTheme(dark, bg)); }

  private void open(Intent i) {
    a.runOnUiThread(() -> {
      try { a.startActivity(i); }
      catch (Exception e) { try { a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName()))); } catch (Exception x) { /* ignore */ } }
    });
  }
}
