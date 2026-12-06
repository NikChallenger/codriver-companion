package dev.codriver.companion;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;

final class PairingStatus {
    // CoDriver currently expires pairing requests 120 seconds after creating them.
    static final long REQUEST_WINDOW_MS = 120_000;
    private static final String DEADLINE = "verification-deadline";
    private static final String BOOT_COUNT = "boot-count";

    private final Context context;
    private final SharedPreferences prefs;

    PairingStatus(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("pairing-status", Context.MODE_PRIVATE);
    }

    boolean keySent() {
        return prefs.contains(DEADLINE);
    }

    void recordDispatch(long requestReceivedAt) {
        prefs.edit()
                .putLong(DEADLINE, requestReceivedAt + REQUEST_WINDOW_MS)
                .putInt(BOOT_COUNT, bootCount())
                .apply();
    }

    long verificationRemaining() {
        int bootCount = bootCount();
        if (bootCount < 0 || bootCount != prefs.getInt(BOOT_COUNT, -1)) return 0;
        return Math.max(0, prefs.getLong(DEADLINE, 0) - SystemClock.elapsedRealtime());
    }

    private int bootCount() {
        return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
    }
}
