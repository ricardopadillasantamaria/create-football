package com.createfootball.app;

import android.app.*;
import android.content.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.Set;

/** Programa los avisos con el reloj de Android para que lleguen con la app cerrada. */
public class Alarms extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        show(c, i.getStringExtra("title"), i.getStringExtra("body"), i.getStringExtra("tag"), i.getStringExtra("mid"));
    }

    static void show(Context c, String title, String body, String tag, String mid) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("matches", "Avisos de partidos",
            NotificationManager.IMPORTANCE_HIGH));
        Intent open = new Intent(c, MainActivity.class).putExtra("mid", mid)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(c, tag.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(tag.hashCode(), new Notification.Builder(c, "matches")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(title).setContentText(body)
            .setStyle(new Notification.BigTextStyle().bigText(body))
            .setContentIntent(tap).setAutoCancel(true).build());
    }

    private static PendingIntent pending(Context c, int n, Intent i) {
        return PendingIntent.getBroadcast(c, n, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("alarms", 0); }

    static boolean planned(Context c, String mid) {
        return prefs(c).getStringSet("mids", new HashSet<>()).contains(mid);
    }

    static void cancel(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        int count = prefs(c).getInt("count", 0);
        for (int n = 0; n < count; n++) am.cancel(pending(c, n, new Intent(c, Alarms.class)));
        prefs(c).edit().clear().apply();
    }

    static void schedule(Context c, JSONArray list) {
        cancel(c);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        Set<String> mids = new HashSet<>();
        for (int n = 0; n < list.length(); n++) {
            JSONObject o = list.optJSONObject(n);
            if (o == null) continue;
            Intent i = new Intent(c, Alarms.class);
            for (String k : new String[]{"title", "body", "tag", "mid"}) i.putExtra(k, o.optString(k));
            mids.add(o.optString("mid"));
            long t = o.optLong("t");
            if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pending(c, n, i));
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pending(c, n, i));
        }
        prefs(c).edit().putInt("count", list.length()).putStringSet("mids", mids).apply();
    }
}
