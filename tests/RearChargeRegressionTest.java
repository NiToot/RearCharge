package com.tgwgroup.MiRearScreenSwitcher;

import java.util.LinkedHashMap;
import java.util.Map;

public final class RearChargeRegressionTest {
    private static int assertions;

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    private static void rejects(Map<String, Object> settings, String message) {
        rejects(() -> RearChargeSettings.validate(settings), message);
    }

    private static void rejects(Runnable operation, String message) {
        try {
            operation.run();
            throw new AssertionError(message);
        } catch (IllegalArgumentException expected) {
            assertions++;
        }
    }

    private static void independentSettings() {
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.putAll(RearChargeSettings.validateWaterEffect(Map.of(
                "waterLevelEnabled", true, "waterLevelColor", "#645aff")));
        check("trend".equals(RearChargeSettings.fromStored(stored).get("layout")),
                "a first water save must not switch the default layout to classic");
        Map<String, Object> enabled = RearChargeSettings.validateRingsEnabled(Map.of(
                "cameraRingsEnabled", true, "trend.background", "invalid", "waterLevelEnabled", false));
        check(enabled.equals(Map.of("cameraRingsEnabled", true)), "ring switch isolates a single boolean");
        check("trend".equals(RearChargeSettings.fromStored(enabled).get("layout")),
                "a first ring toggle must preserve the fresh layout");
        rejects(() -> RearChargeSettings.validateRingsEnabled(Map.of("cameraRingsEnabled", "true")),
                "ring switch rejects string booleans");
        stored.putAll(enabled);
        stored.put("lens.v1.example.904x572.upperX", 151);
        check("trend".equals(RearChargeSettings.fromStored(stored).get("layout")),
                "alignment on top of effects still preserves the fresh layout");
        check("classic".equals(RearChargeSettings.fromStored(Map.of(
                "showPower", false, "waterLevelEnabled", true)).get("layout")),
                "legacy fields still select classic when effects are present");
        stored.put("layout", "ring");
        stored.put("powerMultiplier", "1.25");
        Map<String, Object> custom = new LinkedHashMap<>(Map.of(
                "cameraRingsCustomPalette", true, "cameraRingBatteryLow", "#e90020",
                "cameraRingBatteryMid", "#38bda9", "cameraRingBatteryFull", "#30d86b",
                "cameraRingTempCool", "#192733", "cameraRingTempWarm", "#f79234",
                "cameraRingTempHot", "#ff784b", "cameraRingPower", "#a987ed"));
        custom.put("trend.background", "invalid");
        custom.put("cameraRingsEnabled", false);
        custom.put("waterLevelColor", "");
        custom.put("layout", "classic");
        custom.put("powerMultiplier", "bad");
        custom.put("lens.v1.example.904x572.upperX", 0);
        Map<String, Object> palette = RearChargeSettings.validateRingPalette(custom);
        check(palette.size() == 8 && "#E90020".equals(palette.get("cameraRingBatteryLow"))
                && "#A987ED".equals(palette.get("cameraRingPower")), "palette saves only its own normalized fields");
        check("trend".equals(RearChargeSettings.fromStored(palette).get("layout")),
                "a first palette save preserves the default layout");
        stored.putAll(palette);
        Map<String, Object> read = RearChargeSettings.fromStored(stored);
        check(read.entrySet().containsAll(palette.entrySet()), "all seven colors and custom mode survive reload");
        check("ring".equals(read.get("layout")) && "#645AFF".equals(read.get("waterLevelColor"))
                && Boolean.TRUE.equals(read.get("cameraRingsEnabled")) && "1.25".equals(read.get("powerMultiplier"))
                && Integer.valueOf(151).equals(stored.get("lens.v1.example.904x572.upperX")),
                "palette saves cannot clobber alignment, layout, water, switch or calibration");
        RearCameraRingStyle style = RearCameraRingStyle.from(read);
        check(style.batteryColor(50) == 0xFF38BDA9 && style.temperatureColor(46, 45) == 0xFFFF784B
                && style.powerColor == 0xFFA987ED, "rear renderer receives saved colors");
        Map<String, Object> stale = RearChargeSettings.fromStored(Map.of("layout", "ring"));
        stale.put("cameraRingPower", "invalid");
        stored.putAll(RearChargeSettings.validateLayout(stale));
        check(stored.entrySet().containsAll(palette.entrySet()) && "#645AFF".equals(stored.get("waterLevelColor"))
                && Boolean.TRUE.equals(stored.get("cameraRingsEnabled")), "a later layout save preserves effects");
        stored.putAll(RearChargeSettings.validateRingPalette(RearChargeSettings.fromStored(Map.of())));
        read = RearChargeSettings.fromStored(stored);
        check(Boolean.FALSE.equals(read.get("cameraRingsCustomPalette"))
                && "#BD93F9".equals(read.get("cameraRingPower")) && "#FF6B66".equals(read.get("cameraRingBatteryLow")),
                "Apply after restoring defaults persists the default mode and shades");
        custom.put("cameraRingPower", "#ffffff");
        rejects(() -> RearChargeSettings.validateRingPalette(custom), "reject a disallowed power shade");
        custom.remove("cameraRingPower");
        rejects(() -> RearChargeSettings.validateRingPalette(custom), "reject a partial palette");
        custom.put("cameraRingPower", "#BD93F9");
        custom.put("cameraRingsCustomPalette", "false");
        rejects(() -> RearChargeSettings.validateRingPalette(custom), "reject a nonboolean palette mode");

        check(RearChargeSettings.storedCountdownMinutes(null) == 10
                && RearChargeSettings.storedCountdownMinutes(0) == 10
                && RearChargeSettings.storedCountdownMinutes(17) == 17,
                "a valid saved duration overrides the ten-minute default");
        check(RearChargeSettings.countdownMinutes(1) == 1 && RearChargeSettings.countdownMinutes(37) == 37,
                "the native countdown accepts arbitrary positive whole minutes");
        for (Object invalid : new Object[]{null, -1, 0, 1.5, "10", 2147483648L}) {
            rejects(() -> RearChargeSettings.countdownMinutes(invalid), "reject invalid minute count " + invalid);
        }
    }

    public static void main(String[] args) {
        check(Math.abs(RearChargeReadings.watts(4200, 3_000_000) - 12.6) < 0.0001,
                "millivolts and microamps must convert to watts");
        check(RearChargeReadings.watts(4000, -1_000_000) == -4.0,
                "net discharge must keep its sign");
        check(RearChargeReadings.watts(4200, 0) == 0, "zero current is a valid reading");
        check(Double.isNaN(RearChargeReadings.watts(4200, Long.MIN_VALUE)),
                "unsupported current must be unavailable");
        check(Double.isNaN(RearChargeReadings.watts(0, 3_000_000)),
                "missing voltage must be unavailable");
        check(RearChargeReadings.percent(3, 4) == 75, "level must respect the reported scale");
        check(RearChargeReadings.percent(4, 3) == -1, "corrupt level must be unavailable");
        check(RearChargeReadings.percent(0, 0) == -1, "missing scale must be unavailable");
        check(RearChargeReadings.celsius(374) == 37.4, "temperature is in tenths of a degree");
        check(RearChargeReadings.celsius(-31) == -3.1, "negative temperatures are valid");
        check(Double.isNaN(RearChargeReadings.celsius(Integer.MIN_VALUE)),
                "missing temperature must be unavailable");

        Map<String, Object> defaults = RearChargeSettings.fromStored(Map.of());
        check("trend".equals(defaults.get("layout")), "new installations default to the compact trend layout");
        check(Boolean.FALSE.equals(defaults.get("waterLevelEnabled"))
                && Boolean.FALSE.equals(defaults.get("cameraRingsEnabled"))
                && Boolean.FALSE.equals(defaults.get("cameraRingsCustomPalette")),
                "existing layouts start with optional effects off");
        Map<String, Object> migrated = RearChargeSettings.fromStored(Map.of(
                "showPower", false, "showLevel", true, "showTemperature", false,
                "background", "#112233", "powerColor", "#abcdef"));
        check(Boolean.FALSE.equals(migrated.get("classic.showPower"))
                && "level".equals(migrated.get("classic.slot1"))
                && "none".equals(migrated.get("classic.slot2")), "legacy visibility migrates");
        check("#112233".equals(migrated.get("classic.background"))
                && "#ABCDEF".equals(migrated.get("classic.powerColor")), "legacy palette migrates without reset");

        Map<String, Object> custom = new LinkedHashMap<>(defaults);
        custom.put("layout", "ring");
        custom.put("classic.background", "#102030");
        custom.put("trend.background", "#203040");
        custom.put("ring.background", "#ac80de");
        custom.put("ring.slot1", "elapsed");
        custom.put("ring.slot2", "current");
        Map<String, Object> saved = RearChargeSettings.validate(custom);
        Map<String, Object> roundtrip = RearChargeSettings.fromStored(saved);
        check("#102030".equals(roundtrip.get("classic.background"))
                && "#203040".equals(roundtrip.get("trend.background"))
                && "#AC80DE".equals(roundtrip.get("ring.background")), "profile colors remain independent on roundtrip");
        check("ring".equals(roundtrip.get("layout"))
                && "elapsed".equals(roundtrip.get("ring.slot1"))
                && "current".equals(roundtrip.get("ring.slot2")), "layout and custom slots persist");
        custom.put("ring.background", "#bad");
        rejects(custom, "invalid color input must not be committed");
        custom.put("ring.background", "#AC80DE");
        custom.put("ring.slot1", "made-up-metric");
        rejects(custom, "unknown metrics must not be committed");
        custom.put("ring.slot1", "none");
        custom.put("ring.slot2", "none");
        custom.put("ring.showPower", false);
        custom.put("ring.showRing", false);
        custom.put("ring.showChart", false);
        for (String field : new String[]{"Current", "Voltage", "Peak", "Average", "Elapsed", "Eta"}) custom.put("ring.show" + field, false);
        rejects(custom, "a settings write must leave one metric visible");
        check(Boolean.TRUE.equals(RearChargeSettings.fromStored(custom).get("ring.showPower")),
                "an all-hidden stored configuration falls back to showing power");
        check("#0A0B10".equals(RearChargeSettings.fromStored(Map.of("ring.background", "???"))
                .get("ring.background")), "corrupt persisted colors use the default");
        custom = new LinkedHashMap<>(defaults);
        custom.put("trend.textSize", "huge");
        rejects(custom, "invalid text scale must be rejected in inactive profiles too");
        custom = new LinkedHashMap<>(defaults);
        custom.remove("trend.slot2");
        rejects(custom, "partial writes must not silently reset an unrelated profile");
        custom = new LinkedHashMap<>(defaults);
        custom.put("powerMultiplier", "NaN");
        rejects(custom, "nonfinite calibration must not corrupt every reading");
        custom.put("powerMultiplier", "0");
        rejects(custom, "zero calibration must not hide current");
        custom.put("powerMultiplier", "1.25");
        custom.put("cellCount", "2");
        custom.put("detailsEnabled", false);
        saved = RearChargeSettings.validate(custom);
        check("1.25".equals(saved.get("powerMultiplier")) && "2".equals(saved.get("cellCount"))
                && Boolean.FALSE.equals(saved.get("detailsEnabled")), "manual calibration and details preference roundtrip");
        custom.put("waterLevelEnabled", true);
        custom.put("cameraRingsEnabled", true);
        custom.put("cameraRingsCustomPalette", true);
        custom.put("cameraRingBatteryLow", "#123abc");
        custom.put("cameraRingTempHot", "#ff784b");
        custom.put("trend.background", "#102030");
        saved = RearChargeSettings.fromStored(RearChargeSettings.validate(custom));
        check(Boolean.TRUE.equals(saved.get("waterLevelEnabled")) && Boolean.TRUE.equals(saved.get("cameraRingsEnabled"))
                && Boolean.TRUE.equals(saved.get("cameraRingsCustomPalette")), "both independent effects survive a settings round trip");
        check("#123ABC".equals(saved.get("cameraRingBatteryLow")) && "#FF784B".equals(saved.get("cameraRingTempHot"))
                && "#102030".equals(saved.get("trend.background")), "ring colors preserve the underlying layout and palette");
        check("".equals(saved.get("waterLevelColor")), "existing water settings keep the automatic color");
        custom.put("waterLevelColor", "#645aff");
        custom.put("waterLevelEnabled", false);
        saved = RearChargeSettings.fromStored(RearChargeSettings.validate(custom));
        check("#645AFF".equals(saved.get("waterLevelColor")) && Boolean.FALSE.equals(saved.get("waterLevelEnabled")),
                "turning off water retains the normalized color");
        custom.put("waterLevelColor", "");
        check("".equals(RearChargeSettings.validate(custom).get("waterLevelColor")), "resetting water selects automatic color");
        check(Map.of("waterLevelEnabled", true, "waterLevelColor", "#645AFF").equals(
                RearChargeSettings.validateWaterEffect(Map.of(
                        "waterLevelEnabled", true, "waterLevelColor", "#645aff", "trend.background", "invalid"))),
                "a dedicated water save normalizes just the effect and does not write unrelated drafts");
        custom.put("waterLevelColor", "#AB9");
        rejects(custom, "invalid custom water colors cannot be saved");
        check("".equals(RearChargeSettings.fromStored(Map.of("waterLevelColor", "#AB9")).get("waterLevelColor")),
                "malformed saved water colors fall back to automatic color");
        custom.remove("waterLevelColor");
        check(!RearChargeSettings.validate(custom).containsKey("waterLevelColor"), "old save payloads preserve the saved water color");
        custom.put("cameraRingPower", "#00AAFF");
        rejects(custom, "the power half stays in an allowed purple shade");
        custom.put("cameraRingPower", "#BD93F9");
        custom.put("waterLevelEnabled", "true");
        rejects(custom, "effect switches accept booleans only");
        custom.keySet().removeIf(key -> key.startsWith("cameraRing") || key.equals("waterLevelEnabled"));
        check(!RearChargeSettings.validate(custom).containsKey("cameraRingsEnabled"),
                "an older save payload does not overwrite appearance effects");
        check("#50FA7B".equals(RearChargeSettings.fromStored(Map.of("cameraRingBatteryFull", "#ff0000"))
                .get("cameraRingBatteryFull")), "invalid saved full-charge shades recover to green");

        independentSettings();
        System.out.println("PASS: " + assertions + " rear charge regression assertions");
    }
}
