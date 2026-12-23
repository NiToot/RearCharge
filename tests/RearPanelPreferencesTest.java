package com.tgwgroup.MiRearScreenSwitcher;

import android.content.InMemoryPreferences;
import java.util.Map;

public final class RearPanelPreferencesTest {
    private static final class Panel extends InMemoryPreferences {
        // Simulate a rear display that reads preferences as soon as they change.
        Map<String, Object> displayed;
        boolean diskAvailable = true;

        @Override protected void onChange() { displayed = RearChargeSettings.fromStored(getAll()); }
        @Override protected boolean writeToDisk() { return diskAvailable; }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static Map<String, Object> water(boolean enabled, String color) {
        return RearChargeSettings.validateWaterEffect(Map.of(
                "waterLevelEnabled", enabled, "waterLevelColor", color));
    }

    private static void failedWaterWriteAndRetry() {
        Panel prefs = new Panel();
        Map<String, Object> custom = water(true, "#0da2ee");
        prefs.diskAvailable = false;
        check(!RearPanelPreferences.save(prefs, custom), "failed first save must be reported");
        check(prefs.getAll().isEmpty(), "failed first save must remove both new keys");
        check(Boolean.FALSE.equals(prefs.displayed.get("waterLevelEnabled")), "rear display turns water back off");
        prefs.diskAvailable = true;
        check(RearPanelPreferences.save(prefs, custom), "retry succeeds");
        check(prefs.getAll().equals(custom), "successful retry persists just the normalized water settings");
        prefs.diskAvailable = false;
        check(!RearPanelPreferences.save(prefs, water(false, "")), "failed reset must be reported");
        check(prefs.getAll().equals(custom) && "#0DA2EE".equals(prefs.displayed.get("waterLevelColor")),
                "failed reset restores the last successful save on both displays");
    }

    private static void ringResetThrows() {
        IllegalStateException diskError = new IllegalStateException("write failed");
        InMemoryPreferences prefs = new InMemoryPreferences() {
            @Override protected boolean writeToDisk() { throw diskError; }
        };
        prefs.edit().putBoolean("cameraRingsCustomPalette", true).putString("cameraRingPower", "#a987ed")
                .putInt("cameraRingTempCool", 42).putBoolean("cameraRingsEnabled", true)
                .putString("waterLevelColor", "#987654").apply();
        Map<String, ?> before = prefs.getAll();
        try {
            RearPanelPreferences.save(prefs, RearChargeSettings.validateRingPalette(
                    RearChargeSettings.fromStored(Map.of())));
            throw new AssertionError("a thrown commit must reach the channel's failure handler");
        } catch (IllegalStateException error) {
            check(error == diskError, "preserve original failure");
        }
        check(before.equals(prefs.getAll()), "restore raw types, absent fields and custom palette mode");
        check(RearCameraRingStyle.from(RearChargeSettings.fromStored(prefs.getAll())).powerColor == 0xFFA987ED,
                "rear renderer sees the last applied ring color");
    }

    private static void preserveNewerValues() {
        InMemoryPreferences prefs = new InMemoryPreferences() {
            @Override protected boolean writeToDisk() {
                edit().putString("waterLevelColor", "#CC3355").putInt("lens.v1.test.upperX", 158).apply();
                return false;
            }
        };
        prefs.edit().putBoolean("waterLevelEnabled", false).putString("waterLevelColor", "#778899").apply();
        check(!RearPanelPreferences.save(prefs, water(true, "#9321AA")), "write failure is reported");
        check(prefs.getAll().equals(Map.of("waterLevelEnabled", false, "waterLevelColor", "#CC3355",
                "lens.v1.test.upperX", 158)), "only revert attempted values still owned by this save");
    }

    private static void failedLayoutSave() {
        Panel prefs = new Panel();
        prefs.edit().putString("trend.powerColor", "#123456").putBoolean("cameraRingsEnabled", true).apply();
        Map<String, ?> before = prefs.getAll();
        prefs.diskAvailable = false;
        check(!RearPanelPreferences.save(prefs, RearChargeSettings.validateLayout(
                RearChargeSettings.fromStored(Map.of()))), "layout failure is reported");
        check(before.equals(prefs.getAll()), "restore layout colors without materializing defaults or touching rings");
    }

    public static void main(String[] args) {
        failedWaterWriteAndRetry();
        ringResetThrows();
        preserveNewerValues();
        failedLayoutSave();
        System.out.println("Rear panel preference rollback tests passed");
    }
}
