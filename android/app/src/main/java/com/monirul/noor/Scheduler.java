package com.monirul.noor;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Hands the next alerts to Android's alarm clock. Called when the app opens, after every alert, and after a restart. */
final class Scheduler {
  private Scheduler() {}
  static final String ACTION = "com.monirul.noor.EVENT";
  private static final int AHEAD = 40;   // how many upcoming alerts are armed at a time

  static boolean exactAllowed(Context c) {
    AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
    return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
  }

  static PendingIntent pi(Context c, int id, String ev) {
    Intent i = new Intent(c, AlarmReceiver.class).setAction(ACTION).setData(Uri.parse("ib360://event/" + id));
    if (ev != null) i.putExtra("ev", ev);
    return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  static synchronized int schedule(Context c) {
    c = c.getApplicationContext();
    AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
    SharedPreferences sp = Store.p(c);
    for (String s : sp.getString("ids", "").split(",")) {
      if (s.isEmpty()) continue;
      try { am.cancel(pi(c, Integer.parseInt(s), null)); } catch (Exception e) { /* ignore */ }
    }
    JSONArray ev = Store.events(c);
    long now = System.currentTimeMillis();
    List<JSONObject> list = new ArrayList<>();
    for (int i = 0; i < ev.length(); i++) {
      JSONObject o = ev.optJSONObject(i);
      if (o != null && o.optLong("t") > now) list.add(o);
    }
    Collections.sort(list, (a, b) -> Long.compare(a.optLong("t"), b.optLong("t")));
    boolean exact = exactAllowed(c);
    StringBuilder ids = new StringBuilder();
    int n = 0;
    for (JSONObject o : list) {
      if (n >= AHEAD) break;
      int id = o.optInt("id", 0);
      if (id == 0) continue;
      PendingIntent p = pi(c, id, o.toString());
      long t = o.optLong("t");
      try {
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
      } catch (SecurityException e) {
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
      }
      ids.append(id).append(',');
      n++;
    }
    sp.edit().putString("ids", ids.toString()).apply();
    return n;
  }
}
