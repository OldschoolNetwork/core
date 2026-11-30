package com.oldschoolnetwork.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicBoolean;

final class CoreDiagnostics {
    private static final AtomicBoolean sending = new AtomicBoolean();

    private CoreDiagnostics() {}

    // Called from the existing account-sync worker, after the server confirms consent.
    static void recordLaunch(Context context, String token) {
        SharedPreferences marker = context.getSharedPreferences("on_diagnostics", Context.MODE_PRIVATE);
        long day = System.currentTimeMillis() / 86400000L;
        if (marker.getLong("reported_utc_day", -1) >= day || !sending.compareAndSet(false, true)) return;
        try {
            if (marker.getLong("reported_utc_day", -1) >= day) return;
            int api = Build.VERSION.SDK_INT;
            String band;
            if (api <= 20) band = "4.x";
            else if (api <= 25) band = "5–7";
            else if (api <= 29) band = "8–10";
            else if (api <= 33) band = "11–13";
            else band = "14+";
            JSONObject response = CoreSession.request("ecosystem.php?action=core_diagnostics",
                    new JSONObject().put("token", token).put("android", band));
            if (response.optBoolean("recorded")) marker.edit().putLong("reported_utc_day", day).apply();
        } catch (Exception ignored) {
            // The next successful account sync can try again. Nothing is queued on disk.
        } finally {
            sending.set(false);
        }
    }
}
