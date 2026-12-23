package com.tgwgroup.MiRearScreenSwitcher;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class RearChargeSettings {
    static java.util.List<String> visibleMetrics(Map<String, Object> profile) {
        Set<Object> selected = new java.util.HashSet<>();
        if (Boolean.TRUE.equals(profile.get("showPower"))) selected.add("power");
        selected.add(profile.get("slot1")); selected.add(profile.get("slot2"));
        if ("ring".equals(profile.get("layout")) && Boolean.TRUE.equals(profile.get("showRing"))) selected.add("level");
        for (String name : new String[]{"Current", "Voltage", "Peak", "Average", "Elapsed", "Eta"})
            if (Boolean.TRUE.equals(profile.get("show" + name))) selected.add(name.toLowerCase(Locale.ROOT));
        if (Boolean.TRUE.equals(profile.get("showPower")) && "3s".equals(profile.get("smoothing"))) selected.remove("average");
        java.util.List<String> result = new java.util.ArrayList<>();
        for (String name : new String[]{"power", "level", "temperature", "current", "voltage", "peak", "average", "elapsed", "eta"})
            if (selected.contains(name)) result.add(name);
        return result;
    }
    static final String PREFERENCES = "rear_charge_panel";
    static final String WATER_LEVEL_ENABLED = "waterLevelEnabled";
    static final String WATER_LEVEL_COLOR = "waterLevelColor";
    static final String CAMERA_RINGS_ENABLED = "cameraRingsEnabled";
    static final String COUNTDOWN_MINUTES = "rear_countdown_minutes";
    static final String[] LAYOUTS = {"classic", "trend", "ring"};
    private static final Pattern RGB = Pattern.compile("#[0-9A-Fa-f]{6}");
    private static final Set<String> METRICS = Set.of("none", "level", "temperature", "elapsed", "peak", "current", "voltage");
    private static final Map<String, Object> EFFECT_DEFAULTS = Map.ofEntries(
            Map.entry(WATER_LEVEL_ENABLED, false), Map.entry(WATER_LEVEL_COLOR, ""),
            Map.entry(CAMERA_RINGS_ENABLED, false), Map.entry("cameraRingsCustomPalette", false),
            Map.entry("cameraRingBatteryLow", "#FF6B66"), Map.entry("cameraRingBatteryMid", "#FFBD57"),
            Map.entry("cameraRingBatteryFull", "#50FA7B"), Map.entry("cameraRingTempCool", "#76DEF0"),
            Map.entry("cameraRingTempWarm", "#FFB65C"), Map.entry("cameraRingTempHot", "#FF6257"),
            Map.entry("cameraRingPower", "#BD93F9"));
    private static final Map<String, Set<String>> RING_SHADES = Map.of(
            "cameraRingBatteryFull", Set.of("#50FA7B", "#72F1A6", "#30D86B"),
            "cameraRingTempHot", Set.of("#FF6257", "#FF784B"),
            "cameraRingPower", Set.of("#BD93F9", "#D8B4FE", "#A987ED"));
    private static final Set<String> RING_PALETTE_KEYS = Set.of(
            "cameraRingsCustomPalette", "cameraRingBatteryLow", "cameraRingBatteryMid", "cameraRingBatteryFull",
            "cameraRingTempCool", "cameraRingTempWarm", "cameraRingTempHot", "cameraRingPower");

    static int storedCountdownMinutes(Object value) {
        return value instanceof Integer && (Integer) value > 0 ? (Integer) value : 10;
    }

    static int countdownMinutes(Object value) {
        if (!(value instanceof Integer) || (Integer) value <= 0)
            throw new IllegalArgumentException("Countdown must be a positive number of minutes");
        return (Integer) value;
    }

    private static String storedLayout(Map<String, ?> stored) {
        Object layout = stored.get("layout");
        if (isLayout(layout)) return (String) layout;
        // Independent effect saves leave the layout unset. Only an older profile
        // should opt a user into the legacy layout, even after camera calibration.
        for (String key : stored.keySet()) {
            if (!EFFECT_DEFAULTS.containsKey(key) && !key.startsWith("lens.")) return "classic";
        }
        return "trend";
    }

    static Map<String, Object> fromStored(Map<String, ?> stored) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("layout", storedLayout(stored));
        result.put("detailsEnabled", false);
        result.put("powerMultiplier", validMultiplier(stored.get("powerMultiplier")) ? stored.get("powerMultiplier") : "1.00");
        result.put("cellCount", validCells(stored.get("cellCount")) ? stored.get("cellCount") : "unknown");
        for (Map.Entry<String, Object> effect : EFFECT_DEFAULTS.entrySet()) {
            String key = effect.getKey();
            Object value = normalizeEffect(key, effect.getValue(), stored.get(key));
            result.put(key, value == null ? effect.getValue() : value);
        }
        for (String layout : LAYOUTS) {
            Map<String, Object> profile = defaults(layout);
            for (Map.Entry<String, Object> entry : profile.entrySet()) {
                String key = entry.getKey();
                Object value = stored.get(layout + "." + key);
                if (value == null) value = legacyValue(stored, key);
                Object normalized = normalize(key, entry.getValue(), value);
                if (normalized != null) entry.setValue(normalized);
            }
            if (!hasData(layout, profile)) profile.put("showPower", true);
            for (Map.Entry<String, Object> entry : profile.entrySet()) result.put(layout + "." + entry.getKey(), entry.getValue());
        }
        return result;
    }

    static Map<String, Object> validate(Object values) {
        if (!(values instanceof Map)) throw new IllegalArgumentException("Expected charge page settings");
        Map<?, ?> input = (Map<?, ?>) values;
        if (!isLayout(input.get("layout"))) throw new IllegalArgumentException("Invalid layout");
        if (!(input.get("detailsEnabled") instanceof Boolean) || !validMultiplier(input.get("powerMultiplier")) || !validCells(input.get("cellCount")))
            throw new IllegalArgumentException("Invalid calibration or detail settings");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("layout", input.get("layout"));
        result.put("detailsEnabled", false);
        result.put("powerMultiplier", input.get("powerMultiplier"));
        result.put("cellCount", input.get("cellCount"));
        for (Map.Entry<String, Object> effect : EFFECT_DEFAULTS.entrySet()) {
            String key = effect.getKey();
            if (!input.containsKey(key)) continue;
            Object value = normalizeEffect(key, effect.getValue(), input.get(key));
            if (value == null) throw new IllegalArgumentException("Invalid " + key);
            result.put(key, value);
        }
        for (String layout : LAYOUTS) {
            Map<String, Object> profile = defaults(layout);
            for (Map.Entry<String, Object> entry : profile.entrySet()) {
                Object value = normalize(entry.getKey(), entry.getValue(), input.get(layout + "." + entry.getKey()));
                if (value == null) throw new IllegalArgumentException("Invalid " + layout + "." + entry.getKey());
                entry.setValue(value);
                result.put(layout + "." + entry.getKey(), value);
            }
            if (!hasData(layout, profile)) throw new IllegalArgumentException("Show at least one metric in " + layout);
        }
        return result;
    }

    static Map<String, Object> validateLayout(Object values) {
        if (!(values instanceof Map)) throw new IllegalArgumentException("Expected charge page settings");
        // Older drafts may still include stale effect values. A layout save must
        // never validate or reapply them after a separate Apply operation.
        Map<?, ?> layout = new LinkedHashMap<>((Map<?, ?>) values);
        layout.keySet().removeAll(EFFECT_DEFAULTS.keySet());
        return validate(layout);
    }

    private static Map<String, Object> validateEffects(Object values, Set<String> keys) {
        if (!(values instanceof Map)) throw new IllegalArgumentException("Expected charge effect settings");
        Map<?, ?> input = (Map<?, ?>) values;
        Map<String, Object> result = new LinkedHashMap<>();
        for (String key : keys) {
            Object value = normalizeEffect(key, EFFECT_DEFAULTS.get(key), input.get(key));
            if (value == null) throw new IllegalArgumentException("Invalid " + key);
            result.put(key, value);
        }
        return result;
    }

    static Map<String, Object> validateWaterEffect(Object values) {
        return validateEffects(values, Set.of(WATER_LEVEL_ENABLED, WATER_LEVEL_COLOR));
    }

    static Map<String, Object> validateRingPalette(Object values) {
        return validateEffects(values, RING_PALETTE_KEYS);
    }

    static Map<String, Object> validateRingsEnabled(Object values) {
        return validateEffects(values, Set.of(CAMERA_RINGS_ENABLED));
    }

    static Map<String, Object> profile(Map<String, Object> settings) {
        String layout = (String) settings.get("layout");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("layout", layout);
        result.put("detailsEnabled", settings.get("detailsEnabled"));
        result.put("powerMultiplier", settings.get("powerMultiplier"));
        result.put("cellCount", settings.get("cellCount"));
        for (String key : defaults(layout).keySet()) result.put(key, settings.get(layout + "." + key));
        return result;
    }

    private static Object legacyValue(Map<String, ?> stored, String key) {
        if (key.equals("slot1") && stored.containsKey("showLevel")) return Boolean.FALSE.equals(stored.get("showLevel")) ? "none" : "level";
        if (key.equals("slot2") && stored.containsKey("showTemperature")) return Boolean.FALSE.equals(stored.get("showTemperature")) ? "none" : "temperature";
        if (key.equals("showRing")) return stored.get("showLevel");
        return stored.get(key);
    }

    private static Map<String, Object> defaults(String layout) {
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("showPower", true);
        options.put("showStatus", true);
        options.put("showChart", true);
        options.put("showRing", true);
        for (String name : new String[]{"Current", "Voltage", "Peak", "Average", "Elapsed", "Eta"}) options.put("show" + name, true);
        options.put("slot1", layout.equals("ring") ? "temperature" : "level");
        options.put("slot2", layout.equals("ring") ? "elapsed" : "temperature");
        options.put("textSize", "normal");
        options.put("smoothing", "instant");
        options.put("background", "#0A0B10");
        options.put("powerColor", "#BD93F9");
        options.put("levelColor", "#50FA7B");
        options.put("temperatureColor", "#8BE9FD");
        options.put("detailColor", "#F8F8F2");
        options.put("chartColor", "#8BE9FD");
        return options;
    }

    private static boolean isLayout(Object value) {
        return "classic".equals(value) || "trend".equals(value) || "ring".equals(value);
    }

    private static Object normalize(String key, Object fallback, Object value) {
        if (fallback instanceof Boolean) return value instanceof Boolean ? value : null;
        if (!(value instanceof String)) return null;
        String text = (String) value;
        if (key.startsWith("slot")) return METRICS.contains(text) ? text : null;
        if (key.equals("textSize")) return Set.of("small", "normal", "large").contains(text) ? text : null;
        if (key.equals("smoothing")) return Set.of("instant", "3s", "5s").contains(text) ? text : null;
        return RGB.matcher(text).matches() ? text.toUpperCase(Locale.ROOT) : null;
    }

    private static Object normalizeEffect(String key, Object fallback, Object value) {
        if (WATER_LEVEL_COLOR.equals(key) && "".equals(value)) return "";
        Object normalized = normalize(key, fallback, value);
        Set<String> shades = RING_SHADES.get(key);
        return normalized != null && (shades == null || shades.contains(normalized)) ? normalized : null;
    }

    private static boolean validMultiplier(Object value) {
        if (!(value instanceof String)) return false;
        try {
            double n = Double.parseDouble((String) value);
            return Double.isFinite(n) && n >= .1 && n <= 10;
        } catch (NumberFormatException error) { return false; }
    }
    private static boolean validCells(Object value) {
        return value instanceof String && Set.of("unknown", "1", "2", "3", "4").contains(value);
    }

    private static boolean hasData(String layout, Map<String, Object> p) {
        Map<String, Object> withLayout = new LinkedHashMap<>(p);
        withLayout.put("layout", layout);
        return !visibleMetrics(withLayout).isEmpty() || Boolean.TRUE.equals(p.get("showChart"));
    }
}
