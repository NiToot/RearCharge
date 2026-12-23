package android.content;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** A commit publishes to readers before its disk result is known. */
public class InMemoryPreferences implements SharedPreferences {
    private final Map<String, Object> values = new HashMap<>();

    @Override public Map<String, ?> getAll() { return new HashMap<>(values); }
    @Override public Editor edit() { return new MemoryEditor(); }

    protected void onChange() {}
    protected boolean writeToDisk() { return true; }

    private final class MemoryEditor implements Editor {
        private final Map<String, Object> changes = new HashMap<>();

        private Editor put(String key, Object value) { changes.put(key, value); return this; }
        @Override public Editor putBoolean(String key, boolean value) { return put(key, value); }
        @Override public Editor putInt(String key, int value) { return put(key, value); }
        @Override public Editor putLong(String key, long value) { return put(key, value); }
        @Override public Editor putFloat(String key, float value) { return put(key, value); }
        @Override public Editor putString(String key, String value) { return put(key, value); }
        @Override public Editor putStringSet(String key, Set<String> value) { return put(key, value); }
        @Override public Editor remove(String key) { return put(key, null); }
        @Override public boolean commit() {
            apply();
            return writeToDisk();
        }
        @Override public void apply() {
            changes.forEach((key, value) -> {
                if (value == null) values.remove(key);
                else values.put(key, value);
            });
            changes.clear();
            onChange();
        }
    }
}
