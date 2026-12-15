package com.monirul.noor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a restart, an app update or a clock change Android forgets alarms — arm them again. */
public class BootReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    try { Scheduler.schedule(c); } catch (Exception e) { /* nothing to arm */ }
  }
}
