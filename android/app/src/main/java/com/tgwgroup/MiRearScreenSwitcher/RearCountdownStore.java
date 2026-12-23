package com.tgwgroup.MiRearScreenSwitcher;

import android.content.SharedPreferences;
import java.util.Map;
import java.util.UUID;

/** An elapsed-realtime deadline is meaningful only within one boot and one plug session. */
final class RearCountdownStore {
    private static final String DEADLINE = "rear_countdown_deadline_elapsed";
    private static final String BOOT = "rear_countdown_boot_id";
    // If a ROM hides BOOT_COUNT, only trust restarts within this process.
    private static final String PROCESS = UUID.randomUUID().toString();
    private final SharedPreferences prefs;
    private final String boot;

    RearCountdownStore(SharedPreferences prefs, int bootCount) {
        this.prefs = prefs;
        boot = bootCount >= 0 ? Integer.toString(bootCount) : PROCESS;
    }

    void save(long deadline) {
        prefs.edit().putLong(DEADLINE, deadline).putString(BOOT, boot).apply();
    }

    void clear() {
        prefs.edit().remove(DEADLINE).remove(BOOT).apply();
    }

    long restore(boolean plugged) {
        Map<String, ?> saved = prefs.getAll();
        Object value = saved.get(DEADLINE);
        if (plugged && boot.equals(saved.get(BOOT)) && value instanceof Long && (Long) value > 0) {
            return (Long) value;
        }
        if (saved.containsKey(DEADLINE) || saved.containsKey(BOOT)) clear();
        return 0;
    }
}
