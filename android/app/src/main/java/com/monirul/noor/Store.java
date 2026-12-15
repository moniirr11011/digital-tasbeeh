package com.monirul.noor;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;

/** Small on-phone store: the list of upcoming alerts the app worked out, and which prayers are ticked. */
final class Store {
  private Store() {}
  static SharedPreferences p(Context c) { return c.getApplicationContext().getSharedPreferences("ib360", Context.MODE_PRIVATE); }

  static JSONArray events(Context c) {
    try { return new JSONArray(p(c).getString("ev", "[]")); } catch (Exception e) { return new JSONArray(); }
  }
  static void setEvents(Context c, String json) {
    try { new JSONArray(json); } catch (Exception e) { return; }
    p(c).edit().putString("ev", json).apply();
  }
  /** csv like "fajr,dhuhr" for a day "2026-12-15" */
  static void setPrayed(Context c, String day, String csv) {
    p(c).edit().putString("pr_day", day == null ? "" : day).putString("pr_csv", "," + (csv == null ? "" : csv) + ",").apply();
  }
  static boolean prayed(Context c, String day, String prayer) {
    SharedPreferences s = p(c);
    return day != null && day.equals(s.getString("pr_day", "")) && s.getString("pr_csv", "").contains("," + prayer + ",");
  }
}
