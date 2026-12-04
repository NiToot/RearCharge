package com.tgwgroup.MiRearScreenSwitcher;

import java.util.Map;

public final class RearCameraRingStyleTest {
    private static int assertions;

    private static void near(double expected, double actual, String message) {
        assertions++;
        if (!(Math.abs(expected - actual) < 0.001)) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    private static void color(int expected, int actual, String message) {
        assertions++;
        if (expected != actual) {
            throw new AssertionError(message + ": expected " + Integer.toHexString(expected) + ", got " + Integer.toHexString(actual));
        }
    }

    public static void main(String[] args) {
        RearCameraRingStyle plain = RearCameraRingStyle.from(Map.of());
        near(0, plain.batterySweep(-1), "missing level leaves the battery track dim");
        near(90, plain.batterySweep(25), "a quarter charge lights a quarter turn");
        near(180, plain.batterySweep(50), "half charge lights a half turn");
        near(360, plain.batterySweep(100), "a full battery closes the ring");
        near(360, plain.batterySweep(105), "battery sweep is bounded at a full turn");
        color(0xFFFF6B66, plain.batteryColor(0), "empty battery is coral");
        color(0xFFFF945F, plain.batteryColor(25), "battery hue interpolates before half charge");
        color(0xFFFFBD57, plain.batteryColor(50), "half charge is amber");
        color(0xFFEEC35B, plain.batteryColor(55), "battery hue interpolates after half charge");
        color(0xFF50FA7B, plain.batteryColor(100), "full battery is green");

        near(0, plain.temperatureSweep(15), "the temperature scale begins at 20 degrees");
        near(42.5, plain.temperatureSweep(30), "warming a quarter of the scale lights a quarter of the slot");
        near(85, plain.temperatureSweep(40), "warming halfway lights half the slot");
        near(63.75, plain.temperatureSweep(35), "cooling shortens the lit arc");
        near(170, plain.temperatureSweep(60), "60 degrees lights the complete available slot");
        near(170, plain.temperatureSweep(78), "high temperatures stay within their slot");
        near(0, plain.temperatureSweep(Double.NaN), "unavailable temperature leaves only the track");
        near(0, plain.temperatureSweep(Double.POSITIVE_INFINITY), "nonfinite temperature leaves only the track");
        color(0xFF76DEF0, plain.temperatureColor(20, 45), "the cool end is cyan");
        color(0xFF76DEF0, plain.temperatureColor(35, 45), "temperatures ten degrees below warning stay cyan");
        color(0xFF9DD3C6, plain.temperatureColor(37, 45), "a typical reading interpolates between cool and warm");
        color(0xFFFFB65C, plain.temperatureColor(42, 45), "the warm stop is three degrees below warning");
        color(0xFFFF6257, plain.temperatureColor(45, 45), "the warning hue starts at the threshold");
        color(0xFFFF6257, plain.temperatureColor(50, 45), "temperatures above the threshold stay red");
        color(0xFF76DEF0, plain.temperatureColor(42, 53), "raising the threshold shifts the cool and warm stops");
        color(0xFFB1CDB1, plain.temperatureColor(46, 53), "the ramp interpolates against the raised threshold");
        color(0xFFFF6257, plain.temperatureColor(53, 53), "red begins at the raised threshold");
        color(0xFFFF6257, plain.temperatureColor(45, Double.NaN), "invalid thresholds use the normal warning point");

        near(53.21, plain.powerSweep(31.3), "31.3 W lights 31.3 percent of the power slot");
        near(170, plain.powerSweep(100), "100 W lights the complete available slot");
        near(170, plain.powerSweep(800), "power does not extend beyond its slot");
        near(0, plain.powerSweep(-31.3), "discharge leaves only the power track");
        near(0, plain.powerSweep(Double.NaN), "unavailable instantaneous power leaves only the track");

        RearCameraRingStyle builtIn = RearCameraRingStyle.from(Map.of(
                "cameraRingsCustomPalette", false, "cameraRingBatteryMid", "#32C5FF", "powerMultiplier", "2.0"));
        color(0xFFFFBD57, builtIn.batteryColor(50), "the fixed palette ignores saved custom colors");
        near(106.42, builtIn.powerSweep(31.3), "power uses the global multiplier with either palette");

        RearCameraRingStyle custom = RearCameraRingStyle.from(Map.of(
                "cameraRingsCustomPalette", true, "cameraRingBatteryMid", "#32C5FF",
                "cameraRingTempHot", "#FF784B", "cameraRingPower", "#D8B4FE"));
        color(0xFF32C5FF, custom.batteryColor(50), "the custom battery shade takes effect");
        color(0xFFFF784B, custom.temperatureColor(45, 45), "the custom warning shade takes effect");
        color(0xFFD8B4FE, custom.powerColor, "the custom power shade applies to the power slot");
        System.out.println("PASS: " + assertions + " camera ring style assertions");
    }
}
