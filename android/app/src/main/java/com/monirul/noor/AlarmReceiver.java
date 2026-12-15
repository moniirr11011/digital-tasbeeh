package com.monirul.noor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import org.json.JSONObject;

/** An alert's time has come. */
public class AlarmReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    try { handle(c, i.getStringExtra("ev"), false); } catch (Exception e) { /* never crash in the background */ }
    try { Scheduler.schedule(c); } catch (Exception e) { /* ignore */ }
  }

  static void handle(Context c, String ev, boolean test) throws Exception {
    if (ev == null) return;
    JSONObject o = new JSONObject(ev);
    long late = System.currentTimeMillis() - o.optLong("t");
    if (!test && late > 30 * 60000L) return;                      // phone was off: don't announce a prayer time long past
    String k = o.optString("k");
    if ("chk".equals(k)) {
      if (Store.prayed(c, o.optString("day"), o.optString("p"))) return;   // already ticked: stay quiet
      Notes.post(c, o, Notes.CH_REM);
    } else if ("azan".equals(k)) {
      String mode = o.optString("mode", "pop");
      if ("off".equals(mode)) { Notes.post(c, o, Notes.CH_REM); return; }
      Intent s = new Intent(c, AdhanService.class).putExtra("ev", ev);
      try {
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s); else c.startService(s);
      } catch (Exception e) {
        Notes.azanFallback(c, o);                                   // Android refused to start the player: ring through the notification instead
      }
    } else {
      Notes.post(c, o, "daily".equals(o.optString("ch")) ? Notes.CH_DAILY : Notes.CH_REM);
    }
  }
}
