package com.tgwgroup.MiRearScreenSwitcher;

import java.util.Map;

final class RearCameraRingStyle {
    static final float SLOT_GAP = 5;
    static final float SLOT_SWEEP = 180 - 2 * SLOT_GAP;
    private static final double COOL_TEMPERATURE = 20;
    private static final double FULL_TEMPERATURE = 60;
    private static final double DEFAULT_WARNING = 45;

    private final int batteryLow, batteryMid, batteryFull, temperatureWarm, temperatureHot;
    final int temperatureCool, powerColor;
    private final double powerMultiplier;

    private RearCameraRingStyle(Map<String, Object> settings) {
        boolean custom = Boolean.TRUE.equals(settings.get("cameraRingsCustomPalette"));
        batteryLow = shade(settings, custom, "cameraRingBatteryLow", 0xFFFF6B66);
        batteryMid = shade(settings, custom, "cameraRingBatteryMid", 0xFFFFBD57);
        batteryFull = shade(settings, custom, "cameraRingBatteryFull", 0xFF50FA7B);
        temperatureCool = shade(settings, custom, "cameraRingTempCool", 0xFF76DEF0);
        temperatureWarm = shade(settings, custom, "cameraRingTempWarm", 0xFFFFB65C);
        temperatureHot = shade(settings, custom, "cameraRingTempHot", 0xFFFF6257);
        powerColor = shade(settings, custom, "cameraRingPower", 0xFFBD93F9);
        powerMultiplier = multiplier(settings.get("powerMultiplier"));
    }

    static RearCameraRingStyle from(Map<String, Object> settings) {
        return new RearCameraRingStyle(settings);
    }

    float batterySweep(int level) {
        return (float) (360 * fraction(level / 100.0));
    }

    int batteryColor(int level) {
        return level <= 50 ? interpolate(batteryLow, batteryMid, fraction(level / 50.0))
                : interpolate(batteryMid, batteryFull, fraction((level - 50) / 50.0));
    }

    float temperatureSweep(double temperature) {
        return Double.isFinite(temperature) ? (float) (SLOT_SWEEP * fraction(
                (temperature - COOL_TEMPERATURE) / (FULL_TEMPERATURE - COOL_TEMPERATURE))) : 0;
    }

    int temperatureColor(double temperature, double threshold) {
        double warning = TemperatureAlert.validThreshold(threshold) ? threshold : DEFAULT_WARNING;
        double cool = warning - 10;
        double warm = warning - 3;
        return temperature <= warm ? interpolate(temperatureCool, temperatureWarm, fraction(
                (temperature - cool) / (warm - cool)))
                : interpolate(temperatureWarm, temperatureHot, fraction((temperature - warm) / (warning - warm)));
    }

    float powerSweep(double watts) {
        return Double.isFinite(watts) ? (float) (SLOT_SWEEP * fraction(watts * (powerMultiplier / 100))) : 0;
    }

    static float powerStartAngle(float sweep) {
        // Anchor the positive Canvas sweep at the lower end as the lit arc grows upward.
        return 90 - SLOT_GAP - sweep;
    }

    private static int shade(Map<String, Object> settings, boolean custom, String key, int fallback) {
        Object value = settings.get(key);
        if (custom && value instanceof String && ((String) value).matches("#[0-9A-Fa-f]{6}")) {
            return 0xFF000000 | Integer.parseInt(((String) value).substring(1), 16);
        }
        return fallback;
    }

    private static double multiplier(Object value) {
        if (value instanceof String) {
            try {
                double number = Double.parseDouble((String) value);
                if (Double.isFinite(number) && number > 0) return number;
            } catch (NumberFormatException ignored) { }
        }
        return 1;
    }

    private static double fraction(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private static int interpolate(int from, int to, double progress) {
        int red = channel(from >> 16, to >> 16, progress);
        int green = channel(from >> 8, to >> 8, progress);
        int blue = channel(from, to, progress);
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    private static int channel(int from, int to, double progress) {
        int start = from & 0xFF;
        int end = to & 0xFF;
        return (int) Math.round(start + (end - start) * progress);
    }
}
