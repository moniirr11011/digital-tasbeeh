package com.monirul.noor;

import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import org.json.JSONObject;

/** Plays the adhan recording, app open or closed. */
public class AdhanService extends Service {
  static final String STOP = "com.monirul.noor.STOP_ADHAN", DONE = "com.monirul.noor.ADHAN_DONE";
  static volatile boolean playing;
  private MediaPlayer mp;
  private JSONObject ev = new JSONObject();

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public int onStartCommand(Intent i, int flags, int startId) {
    if (i == null || STOP.equals(i.getAction())) {
      // a stop may arrive before anything started: still satisfy Android's "must show a notification" rule
      if (!playing) { try { foreground(); } catch (Exception e) { /* ignore */ } }
      finish(false);
      return START_NOT_STICKY;
    }
    try { ev = new JSONObject(i.getStringExtra("ev")); } catch (Exception e) { ev = new JSONObject(); }
    try { foreground(); } catch (Exception e) { Notes.azanFallback(this, ev); stopSelf(); return START_NOT_STICKY; }
    play();
    return START_NOT_STICKY;
  }

  private void foreground() {
    if (Build.VERSION.SDK_INT >= 29) startForeground(Notes.ID_AZAN, Notes.azan(this, ev), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
    else startForeground(Notes.ID_AZAN, Notes.azan(this, ev));
  }

  private void play() {
    release();
    try {
      mp = new MediaPlayer();
      mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
          .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
      AssetFileDescriptor afd = getResources().openRawResourceFd(Notes.resOf(this, ev.optString("voice", "khalaf-1")));
      mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
      afd.close();
      mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
      mp.setOnCompletionListener(m -> finish(true));
      mp.setOnErrorListener((m, a, b) -> { finish(true); return true; });
      mp.prepare();
      mp.start();
      playing = true;
    } catch (Exception e) {
      finish(true);
    }
  }

  private void release() {
    if (mp != null) { try { mp.stop(); } catch (Exception e) { /* ignore */ } try { mp.release(); } catch (Exception e) { /* ignore */ } mp = null; }
  }

  /** @param keepNote leave a quiet "Maghrib · 5:11 PM" line in the shade after the adhan ends by itself */
  private void finish(boolean keepNote) {
    release();
    playing = false;
    sendBroadcast(new Intent(DONE).setPackage(getPackageName()));
    try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception e) { /* ignore */ }
    if (keepNote && ev.has("title")) { try { Notes.post(this, ev, Notes.CH_DAILY); } catch (Exception e) { /* ignore */ } }
    stopSelf();
  }

  @Override public void onDestroy() { release(); playing = false; super.onDestroy(); }
}
