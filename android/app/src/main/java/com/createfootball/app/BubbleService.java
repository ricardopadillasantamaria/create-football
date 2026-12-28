package com.createfootball.app;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

public class BubbleService extends Service {
    static BubbleService instance;

    private WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Bubble> bubbles = new HashMap<>();

    private static class Bubble {
        LinearLayout view;
        WindowManager.LayoutParams lp;
        boolean open;
        String last = "";
        JSONObject data;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            MainActivity a = MainActivity.instance;
            if (a == null || !Settings.canDrawOverlays(BubbleService.this)) { stopSelf(); return; }
            a.readPins(pins -> {
                if (instance == null) return;
                if (pins.length() == 0) stopSelf(); else show(pins);
            });
            handler.postDelayed(this, 1000);
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("pins", "Partidos fijados", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "pins")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Partidos fijados")
            .setContentText("Siguiendo el marcador")
            .setContentIntent(open)
            .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
        handler.post(tick);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_NOT_STICKY; }

    @Override public void onTaskRemoved(Intent root) { stopSelf(); }

    @Override public void onDestroy() {
        instance = null;
        handler.removeCallbacksAndMessages(null);
        for (Bubble b : bubbles.values()) wm.removeView(b.view);
        bubbles.clear();
        super.onDestroy();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void show(JSONArray pins) {
        Set<String> alive = new HashSet<>();
        for (int i = 0; i < pins.length(); i++) {
            JSONObject d = pins.optJSONObject(i);
            if (d == null) continue;
            String id = d.optString("id");
            alive.add(id);
            Bubble b = bubbles.get(id);
            if (b == null) { b = create(id, i); bubbles.put(id, b); }
            b.data = d;
            // Dentro de la app ya están las burbujas de la web
            b.view.setVisibility(MainActivity.visible ? View.GONE : View.VISIBLE);
            String now = d.toString() + b.open;
            if (!now.equals(b.last)) { b.last = now; draw(id, b); }
        }
        Iterator<Map.Entry<String, Bubble>> it = bubbles.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Bubble> e = it.next();
            if (!alive.contains(e.getKey())) { wm.removeView(e.getValue().view); it.remove(); }
        }
    }

    private Bubble create(String id, int index) {
        Bubble b = new Bubble();
        b.view = new LinearLayout(this);
        b.view.setOrientation(LinearLayout.VERTICAL);
        b.view.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2171C22);
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), 0x33FFFFFF);
        b.view.setBackground(bg);
        b.lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        b.lp.gravity = Gravity.TOP | Gravity.START;
        b.lp.x = dp(8);
        b.lp.y = dp(120 + index * 62);
        drag(b.view, b, () -> { b.open = !b.open; b.last = ""; draw(id, b); });
        wm.addView(b.view, b.lp);
        return b;
    }

    /** Arrastrar mueve y pega al borde; tocar sin mover ejecuta la acción. */
    private void drag(View v, Bubble b, Runnable tap) {
        v.setOnTouchListener(new View.OnTouchListener() {
            float x, y; int sx, sy; boolean moved;
            @Override public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = e.getRawX(); y = e.getRawY(); sx = b.lp.x; sy = b.lp.y; moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getRawX() - x) + Math.abs(e.getRawY() - y) > dp(8)) moved = true;
                        if (moved) {
                            b.lp.x = sx + (int) (e.getRawX() - x);
                            b.lp.y = sy + (int) (e.getRawY() - y);
                            wm.updateViewLayout(b.view, b.lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) {
                            int w = getResources().getDisplayMetrics().widthPixels;
                            b.lp.x = b.lp.x + b.view.getWidth() / 2 > w / 2 ? w - b.view.getWidth() - dp(8) : dp(8);
                            wm.updateViewLayout(b.view, b.lp);
                        } else tap.run();
                        return true;
                }
                return false;
            }
        });
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(dp(5), 0, dp(5), 0);
        return t;
    }

    private View crest(JSONObject team) {
        String img = team.optString("img");
        if (!img.isEmpty()) {
            try {
                byte[] raw = Base64.decode(img.substring(img.indexOf(',') + 1), Base64.DEFAULT);
                Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length);
                if (bmp != null) {
                    ImageView v = new ImageView(this);
                    v.setImageBitmap(bmp);
                    v.setLayoutParams(new LinearLayout.LayoutParams(dp(26), dp(26)));
                    return v;
                }
            } catch (IllegalArgumentException ignored) { }
        }
        TextView t = text(team.optString("n"), 11, Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setShadowLayer(3, 0, 1, Color.BLACK);
        t.setPadding(0, 0, 0, 0);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        try { g.setColor(Color.parseColor(team.optString("c"))); }
        catch (IllegalArgumentException e) { g.setColor(Color.GRAY); }
        t.setBackground(g);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(30), dp(30)));
        return t;
    }

    private void draw(String id, Bubble b) {
        JSONObject d = b.data;
        b.view.removeAllViews();
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.addView(text(d.optString("time"), 12, 0xFF6EE7A0));
        row.addView(crest(d.optJSONObject("home")));
        TextView score = text(d.optString("score"), 16, Color.WHITE);
        score.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(score);
        row.addView(crest(d.optJSONObject("away")));
        TextView close = text("✕", 15, 0xFFAAB2BD);
        close.setPadding(dp(10), dp(4), dp(2), dp(4));
        close.setOnClickListener(v -> { if (MainActivity.instance != null) MainActivity.instance.unpin(id); });
        row.addView(close);
        b.view.addView(row);
        if (!b.open) return;

        LinearLayout goals = new LinearLayout(this);
        goals.setPadding(0, dp(8), 0, dp(4));
        String gh = d.optString("gh"), ga = d.optString("ga");
        if (gh.isEmpty() && ga.isEmpty()) goals.addView(text("Todavía no hay goles", 12, 0xFFAAB2BD));
        else {
            TextView left = text(gh, 12, Color.WHITE);
            TextView right = text(ga, 12, Color.WHITE);
            right.setGravity(Gravity.END);
            left.setMaxWidth(dp(140));
            right.setMaxWidth(dp(140));
            goals.addView(left);
            goals.addView(text("⚽", 12, Color.WHITE));
            goals.addView(right);
        }
        goals.setGravity(Gravity.CENTER_HORIZONTAL);
        b.view.addView(goals);
        TextView go = text("Ver partido", 13, 0xFF6EE7A0);
        go.setGravity(Gravity.CENTER);
        go.setPadding(0, dp(6), 0, dp(6));
        go.setOnClickListener(v -> {
            b.open = false;
            if (MainActivity.instance != null) MainActivity.instance.openMatch(id);
        });
        b.view.addView(go, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }
}
