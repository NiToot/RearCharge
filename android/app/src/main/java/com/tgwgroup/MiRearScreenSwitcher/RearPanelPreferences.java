package com.tgwgroup.MiRearScreenSwitcher;

import android.content.SharedPreferences;
import java.util.Map;
import java.util.Set;

final class RearPanelPreferences {
    private RearPanelPreferences() {}

    // Take the snapshot on SETTINGS_WRITER so it includes all preceding saves.
    static boolean save(SharedPreferences prefs, Map<String, Object> changes) {
        Map<String, ?> before = prefs.getAll();
        SharedPreferences.Editor edit = prefs.edit();
        changes.forEach((key, value) -> put(edit, key, value));
        boolean saved = false;
        try {
            saved = edit.commit();
            return saved;
        } finally {
            if (!saved) restore(prefs, changes, before);
        }
    }

    // A failed commit can already have published its values. apply() restores
    // memory synchronously and notifies the rear panel's preference listener.
    private static void restore(SharedPreferences prefs, Map<String, Object> changes, Map<String, ?> before) {
        Map<String, ?> current = prefs.getAll();
        SharedPreferences.Editor rollback = null;
        for (Map.Entry<String, Object> entry : changes.entrySet()) {
            String key = entry.getKey();
            Object attempted = entry.getValue();
            if (!attempted.equals(current.get(key)) || attempted.equals(before.get(key))) continue;
            if (rollback == null) rollback = prefs.edit();
            put(rollback, key, before.get(key));
        }
        if (rollback != null) rollback.apply();
    }

    // Preserve the raw type of older preferences and remove previously absent keys.
    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor edit, String key, Object value) {
        if (value == null) edit.remove(key);
        else if (value instanceof String) edit.putString(key, (String) value);
        else if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) edit.putInt(key, (Integer) value);
        else if (value instanceof Long) edit.putLong(key, (Long) value);
        else if (value instanceof Float) edit.putFloat(key, (Float) value);
        else edit.putStringSet(key, (Set<String>) value);
    }
}
