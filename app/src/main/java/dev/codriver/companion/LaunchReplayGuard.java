package dev.codriver.companion;

import android.content.Context;

final class LaunchReplayGuard {
    private static final String PREFS = "codriver-v2-attempts";
    private static final int MAX_ATTEMPTS = 128;

    private LaunchReplayGuard() { }

    static synchronized boolean claim(Context context, ProtocolV2.Attempt attempt, long nowSeconds) {
        if (attempt.expiresAtSeconds() <= nowSeconds) return false;
        var preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        var edit = preferences.edit();
        int active = 0;
        for (var entry : preferences.getAll().entrySet()) {
            if (entry.getValue() instanceof Long expiry && expiry > nowSeconds) {
                if (entry.getKey().equals(attempt.id())) return false;
                active++;
            } else {
                edit.remove(entry.getKey());
            }
        }
        return active < MAX_ATTEMPTS && edit.putLong(attempt.id(), attempt.expiresAtSeconds()).commit();
    }
}
