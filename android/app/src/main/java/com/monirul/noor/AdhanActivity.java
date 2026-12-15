package com.monirul.noor;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

/** The full-screen adhan page. Appears over the lock screen while the adhan plays. */
public class AdhanActivity extends Activity {
  private final BroadcastReceiver done = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent i) { finish(); }
  };

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    JSONObject o;
    try { o = new JSONObject(getIntent().getStringExtra("ev")); } catch (Exception e) { o = new JSONObject(); }
    boolean bn = "bn".equals(o.optString("lang"));

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setGravity(Gravity.CENTER);
    int pad = dp(28);
    root.setPadding(pad, pad * 2, pad, pad * 2);
    root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xFF0B3B46, 0xFF0F1F26, 0xFF132A22}));
    root.setFitsSystemWindows(true);

    root.addView(text("🕌", 72, Color.WHITE, false));
    root.addView(space(18));
    root.addView(text(o.optString("fsTitle", o.optString("title", "Adhan")), 34, Color.WHITE, true));
    root.addView(space(8));
    root.addView(text(o.optString("fsSub", o.optString("body", "")), 18, 0xFFBFE9E4, false));
    root.addView(space(10));
    String ar = o.optString("ar", "حَيَّ عَلَى الصَّلَاةِ • حَيَّ عَلَى الْفَلَاحِ");
    root.addView(text(ar, 24, 0xFFFFE6A3, false));
    root.addView(space(44));

    Button stop = button(bn ? "নামাজে যাই" : "Pray now", 0xFF13B3A6, Color.WHITE);
    stop.setOnClickListener(v -> { stopAdhan(); finish(); });
    root.addView(stop, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58)));
    root.addView(space(14));
    Button open = button(bn ? "অ্যাপ খুলুন" : "Open the app", 0x33FFFFFF, Color.WHITE);
    open.setOnClickListener(v -> {
      stopAdhan();
      if (Build.VERSION.SDK_INT >= 26) {
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (km != null) km.requestDismissKeyguard(this, null);
      }
      startActivity(new Intent(this, MainActivity.class).putExtra("open", "namaz")
          .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP));
      finish();
    });
    root.addView(open, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));
    setContentView(root);

    IntentFilter f = new IntentFilter(AdhanService.DONE);
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(done, f, Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(done, f);
  }

  private void stopAdhan() {
    try { startService(new Intent(this, AdhanService.class).setAction(AdhanService.STOP)); } catch (Exception e) { /* already stopped */ }
  }

  @Override protected void onDestroy() {
    try { unregisterReceiver(done); } catch (Exception e) { /* ignore */ }
    super.onDestroy();
  }

  private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }
  private View space(int h) { View v = new View(this); v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h))); return v; }
  private TextView text(String s, int sp, int color, boolean bold) {
    TextView t = new TextView(this);
    t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color); t.setGravity(Gravity.CENTER);
    if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
    return t;
  }
  private Button button(String s, int bg, int fg) {
    Button b = new Button(this);
    b.setText(s); b.setAllCaps(false); b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19); b.setTextColor(fg);
    GradientDrawable d = new GradientDrawable(); d.setColor(bg); d.setCornerRadius(dp(18));
    b.setBackground(d); b.setStateListAnimator(null);
    return b;
  }
}
