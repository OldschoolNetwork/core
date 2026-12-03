package com.oldschoolnetwork.core;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import org.json.JSONObject;

public final class PromptDeliveryService extends Service {
    private static final String STATUS = "on_prompt_listener";
    private static final String ALERTS = "on_signin_requests";
    private static final int LISTENER = 5171, ALERT = 5172;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean running;
    private long delay;
    private String last = "";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("phone_prompt_delivery", MODE_PRIVATE);
    }

    static boolean enabled(Context c) { return prefs(c).getBoolean("enabled", false); }

    private static void channels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager manager = (NotificationManager)c.getSystemService(NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel(STATUS, "Background sign-in checks", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel alerts = new NotificationChannel(ALERTS, "Sign-in requests", NotificationManager.IMPORTANCE_HIGH);
        alerts.enableVibration(true);
        alerts.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        manager.createNotificationChannel(alerts);
    }

    static boolean available(Context c) {
        if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT < 26) return true;
        NotificationChannel channel = ((NotificationManager)c.getSystemService(NOTIFICATION_SERVICE)).getNotificationChannel(ALERTS);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void startIfEnabled(Context c) {
        if (!enabled(c) || !new ONAccount(c).isLoggedIn() || !available(c)) return;
        Intent service = new Intent(c, PromptDeliveryService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(service);
        else c.startService(service);
    }

    static void configure(Activity a) {
        boolean active = enabled(a);
        AlertDialog.Builder dialog = new AlertDialog.Builder(a, android.R.style.Theme_Holo_Dialog)
            .setTitle("Sign-in alerts")
            .setMessage("ON Core can check for sign-in requests while other apps are open. Tap a request to review the service and match its number. Android shows a quiet notification while checks are running.")
            .setNegativeButton("Close", null);
        if (active) dialog.setNeutralButton("Turn off", (d,w) -> {
            prefs(a).edit().putBoolean("enabled", false).apply();
            a.stopService(new Intent(a, PromptDeliveryService.class));
        });
        if (!active || !available(a)) dialog.setPositiveButton(active ? "Notification settings" : "Enable alerts", (d,w) -> {
            prefs(a).edit().putBoolean("enabled", true).apply();
            channels(a);
            if (available(a)) startIfEnabled(a);
            else {
                Intent settings = Build.VERSION.SDK_INT >= 26 ?
                    new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID, ALERTS) :
                    new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName()));
                if (!NotificationManagerCompat.from(a).areNotificationsEnabled() && Build.VERSION.SDK_INT >= 26)
                    settings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName());
                a.startActivity(settings);
            }
        });
        dialog.show();
    }

    private PendingIntent open(Intent intent, int id) {
        return PendingIntent.getActivity(this, id, intent, PendingIntent.FLAG_UPDATE_CURRENT |
            (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        channels(this);
        startForeground(LISTENER, new NotificationCompat.Builder(this, STATUS)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock).setContentTitle("ON Account")
            .setContentText("Listening for sign-in requests").setOngoing(true).setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).setContentIntent(open(new Intent(this, DashboardActivity.class), LISTENER)).build());
        if (!enabled(this) || !new ONAccount(this).isLoggedIn() || !available(this)) {
            stopSelf(); return START_NOT_STICKY;
        }
        if (!running) { running = true; check(); }
        return START_STICKY;
    }

    private void check() {
        if (!running) return;
        if (!enabled(this) || !available(this)) { stopSelf(); return; }
        JSONObject data = new JSONObject();
        try { data.put("device", Build.MANUFACTURER + " " + Build.MODEL); }
        catch (org.json.JSONException invalid) { stopSelf(); return; }
        AccountApi.requestAsyncDetailed(this, "account_prompt_device", data, (reply,error) -> {
            if (!running) return;
            if (error instanceof AccountApi.SignInRequired) { stopSelf(); return; }
            NotificationManager manager = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            JSONObject prompt = reply == null ? null : reply.optJSONObject("prompt");
            if (reply != null && prompt == null) { last = ""; manager.cancel(ALERT); }
            if (prompt != null && !last.equals(prompt.optString("id"))) {
                last = prompt.optString("id");
                long remaining = prompt.optLong("expires") * 1000L - System.currentTimeMillis();
                if (remaining > 0) manager.notify(ALERT, new NotificationCompat.Builder(this, ALERTS)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_lock).setColor(0xff008198)
                    .setContentTitle("Are you trying to sign in?").setContentText("Review the request for " + prompt.optString("client_name", "ON Account"))
                    .setCategory(NotificationCompat.CATEGORY_EVENT).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPriority(NotificationCompat.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_VIBRATE)
                    .setAutoCancel(true).setTimeoutAfter(remaining).setContentIntent(open(PhonePromptActivity.show(this,prompt), ALERT)).build());
            }
            delay = error == null ? 15000 : Math.min(120000, Math.max(30000, delay * 2));
            handler.postDelayed(this::check, delay);
        });
    }

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(ALERT);
        stopForeground(true);
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}