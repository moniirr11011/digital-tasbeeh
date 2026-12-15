package com.monirul.noor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import org.json.JSONObject;

/** Builds the notifications. */
final class Notes {
  private Notes() {}
  static final String CH_AZAN = "azan_v1", CH_REM = "reminders_v1", CH_DAILY = "daily_v1";
  static final int ID_AZAN = 7001;

  static NotificationManager nm(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }

  static void channels(Context c) {
    NotificationManager nm = nm(c);
    NotificationChannel a = new NotificationChannel(CH_AZAN, "Adhan", NotificationManager.IMPORTANCE_HIGH);
    a.setDescription("Adhan at prayer time");
    a.setSound(null, null);                                   // the adhan recording itself is the sound
    a.enableVibration(true);
    a.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
    a.setBypassDnd(false);
    nm.createNotificationChannel(a);
    NotificationChannel r = new NotificationChannel(CH_REM, "Prayer reminders", NotificationManager.IMPORTANCE_HIGH);
    r.setDescription("Before and after each prayer");
    nm.createNotificationChannel(r);
    NotificationChannel d = new NotificationChannel(CH_DAILY, "Daily ayah, hadith and Quran", NotificationManager.IMPORTANCE_DEFAULT);
    nm.createNotificationChannel(d);
  }

  static int resOf(Context c, String voice) {
    int r = voice == null ? 0 : c.getResources().getIdentifier(voice.replace('-', '_'), "raw", c.getPackageName());
    return r != 0 ? r : R.raw.khalaf_1;
  }

  static PendingIntent open(Context c, String view, int req) {
    Intent i = new Intent(c, MainActivity.class).putExtra("open", view == null ? "home" : view)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  static Notification.Builder base(Context c, JSONObject o, String ch) {
    channels(c);
    String title = o.optString("title", "Ibadah 360"), body = o.optString("body", "");
    return new Notification.Builder(c, ch)
        .setSmallIcon(R.drawable.ic_stat)
        .setColor(0xFF13B3A6)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(new Notification.BigTextStyle().bigText(body))
        .setShowWhen(true)
        .setAutoCancel(true)
        .setContentIntent(open(c, o.optString("open", "home"), o.optInt("id", 1)));
  }

  /** an ordinary reminder */
  static void post(Context c, JSONObject o, String ch) {
    String tag = o.optString("tag", o.optString("k", "note"));
    nm(c).notify(tag, 1, base(c, o, ch).build());
  }

  /** shown while the adhan plays; also carries the full-screen request */
  static Notification azan(Context c, JSONObject o) {
    PendingIntent stop = PendingIntent.getService(c, 2, new Intent(c, AdhanService.class).setAction(AdhanService.STOP),
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    Notification.Builder b = base(c, o, CH_AZAN)
        .setCategory(Notification.CATEGORY_ALARM)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setOngoing(true).setAutoCancel(false)
        .setDeleteIntent(stop)
        .addAction(new Notification.Action.Builder(null, "bn".equals(o.optString("lang")) ? "বন্ধ করুন" : "Stop", stop).build());
    if ("full".equals(o.optString("mode"))) {
      Intent f = new Intent(c, AdhanActivity.class).putExtra("ev", o.toString())
          .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
      b.setFullScreenIntent(PendingIntent.getActivity(c, 3, f, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE), true);
    }
    return b.build();
  }

  /** the player could not start: let the notification itself ring with the chosen adhan */
  static void azanFallback(Context c, JSONObject o) {
    String voice = o.optString("voice", "khalaf-1").replace('-', '_');
    String ch = "azan_ring_" + voice;
    NotificationChannel a = new NotificationChannel(ch, "Adhan (" + voice.replace('_', ' ') + ")", NotificationManager.IMPORTANCE_HIGH);
    a.setSound(Uri.parse("android.resource://" + c.getPackageName() + "/" + resOf(c, voice)),
        new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
    a.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
    nm(c).createNotificationChannel(a);
    Notification.Builder b = base(c, o, ch).setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC);
    nm(c).notify("azan", 1, b.build());
  }

  static boolean canFullScreen(Context c) {
    return Build.VERSION.SDK_INT < 34 || nm(c).canUseFullScreenIntent();
  }
}
