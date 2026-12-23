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
        xiaomi17ProGeometry();
        manualAlignment();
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
        near(85, RearCameraRingStyle.powerStartAngle(0), "power starts at the bottom of the right-hand slot");
        near(31.79, RearCameraRingStyle.powerStartAngle(plain.powerSweep(31.3)), "partial power fills upward from the bottom");
        near(-85, RearCameraRingStyle.powerStartAngle(plain.powerSweep(100)), "full power extends to the top gap");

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

    private static void manualAlignment() {
        Map<String, Integer> base = RearCameraRingGeometry.defaults("Xiaomi 17 Pro Max", 976, 596);
        near(156, base.get("upperX"), "Max upper x from the estimated profile");
        near(443, base.get("lowerY"), "Max lower y from the estimated profile");
        near(144, base.get("upperRingRadius"), "Max upper radius");
        near(151, RearCameraRingGeometry.defaults("Xiaomi 18 Pro", 912, 596).get("upperX"), "18 Pro estimate");
        near(142, RearCameraRingGeometry.defaults("Xiaomi 18 Pro Max", 976, 596).get("lowerRingRadius"), "18 Pro Max estimate");
        near(150, RearCameraRingGeometry.defaults("25098PN5AC", 904, 572).get("upperX"), "measured center unchanged");
        Map<String, Integer> edit = new java.util.HashMap<>(base);
        edit.put("upperX", 151);
        edit.put("lowerRingRadius", 149);
        edit.put("lowerY", 447);
        edit.put("upperLensX", 400);
        Map<String, Integer> saved = RearCameraRingGeometry.validate(base, edit);
        near(156, saved.get("upperLensX"), "alignment cannot move the physical camera");
        near(151, saved.get("upperX"), "upper x is editable");
        near(447, saved.get("lowerY"), "lower y is editable");
        near(149, saved.get("lowerRingRadius"), "lower radius is independent");
        near(144, saved.get("upperRingRadius"), "upper radius is intact");
        near(443, base.get("lowerY"), "editing does not mutate defaults");
        for (String key : new String[]{"upperX", "height", "lowerRingRadius", "lowerY"}) {
            Map<String, Integer> invalid = new java.util.HashMap<>(saved);
            invalid.put(key, key.equals("lowerRingRadius") ? 0 : 5000);
            try {
                RearCameraRingGeometry.validate(base, invalid);
                throw new AssertionError("Invalid " + key + " accepted");
            } catch (IllegalArgumentException expected) { assertions++; }
        }
        for (int turns = 0; turns < 4; turns++) {
            int w = turns % 2 == 0 ? 976 : 596;
            int h = turns % 2 == 0 ? 596 : 976;
            float[] point = RearCameraRingGeometry.rotate(151, 447, turns, w, h);
            float[] panel = RearCameraRingGeometry.rotate(point[0], point[1], (4 - turns) % 4, 976, 596);
            near(151, panel[0], "x survives rotation " + turns);
            near(447, panel[1], "y survives rotation " + turns);
        }
    }

    private static void xiaomi17ProGeometry() {
        near(976, RearCameraRingGeometry.drawingWidth(976, 293, true),
                "a reported lens can draw past the cutout inset without clipping its stroke");
        near(976, RearCameraRingGeometry.drawingWidth(976, 0, true),
                "reported geometry does not require a left inset");
        near(293, RearCameraRingGeometry.drawingWidth(976, 293, false),
                "guessed lens positions stay inside the allotted camera area");
        near(1, RearCameraRingGeometry.isXiaomi17Pro("25098PN5AC") ? 1 : 0, "the measured product model is supported");
        near(0, RearCameraRingGeometry.isXiaomi17Pro("Xiaomi 17 Pro Max") ? 1 : 0, "the Max uses different rear geometry");
        Map<String, Integer> geometry = RearCameraRingGeometry.preview();
        float upperRadius = geometry.get("upperRingRadius");
        float lowerRadius = geometry.get("lowerRingRadius");
        float halfStroke = geometry.get("strokeWidth") / 2f;
        near(1, upperRadius - halfStroke > 134 ? 1 : 0, "the entire upper stroke clears the photographed 134 px boundary");
        near(1, lowerRadius - halfStroke > 133 ? 1 : 0, "the entire lower stroke clears the photographed 133 px boundary");
        near(134, geometry.get("upperLensRadius"), "preview shows the measured upper lens footprint");
        near(133, geometry.get("lowerLensRadius"), "preview shows the measured lower lens footprint");
        near(150, geometry.get("upperX"), "calibrated upper lens x");
        near(144, geometry.get("upperY"), "calibrated upper lens y");
        near(147, geometry.get("lowerX"), "calibrated lower lens x");
        near(425, geometry.get("lowerY"), "calibrated lower lens y");
        float upperOuter = upperRadius + halfStroke;
        float lowerOuter = lowerRadius + halfStroke;
        near(1, upperOuter < geometry.get("upperY") && lowerOuter + geometry.get("lowerY") < 572 ? 1 : 0,
                "both outlines stay inside the rear display vertically");
        float upperX = geometry.get("upperX"), lowerX = geometry.get("lowerX");
        near(1, upperOuter < upperX && upperX + upperOuter < 296
                        && lowerOuter < lowerX && lowerX + lowerOuter < 296 ? 1 : 0,
                "both outlines stay in the camera column outside the original data area");
        double gapAngle = Math.toRadians(RearCameraRingStyle.SLOT_GAP);
        double cameraSpacing = geometry.get("lowerY") - geometry.get("upperY");
        double offsetToNearestCap = Math.abs(Math.abs(upperX - lowerX) - lowerRadius * Math.sin(gapAngle));
        double lowerCapDistance = Math.hypot(offsetToNearestCap, cameraSpacing - lowerRadius * Math.cos(gapAngle));
        near(1, lowerCapDistance - halfStroke - upperOuter > .75 ? 1 : 0,
                "the complete battery ring clears both rounded ends of the lower ring");

        float[] upper = RearCameraRingGeometry.windowPoint(150, 144, 0, 904, 572, 9, 6);
        near(141, upper[0], "subtract the rear window x origin");
        near(138, upper[1], "subtract the rear window y origin");
        upper = RearCameraRingGeometry.windowPoint(150, 144, 0, 452, 286, 0, 0);
        near(75, upper[0], "scale the lens center with the real display width");
        near(72, upper[1], "scale the lens center with the real display height");
        near(.5, RearCameraRingGeometry.scale(0, 452, 286), "scale the ring with the same viewport");

        int turns = RearCameraRingGeometry.clockwiseTurns(572, 904, 0, 296, 0, 0, 1);
        float[] lower = RearCameraRingGeometry.windowPoint(lowerX, geometry.get("lowerY"), turns, 572, 904, 0, 0);
        near(147, lower[0], "top edge profile follows the rotated lens x");
        near(147, lower[1], "top edge profile follows the rotated lens y");
        turns = RearCameraRingGeometry.clockwiseTurns(904, 572, 0, 0, 296, 0, 2);
        lower = RearCameraRingGeometry.windowPoint(lowerX, geometry.get("lowerY"), turns, 904, 572, 0, 0);
        near(757, lower[0], "right edge profile follows the rotated lens x");
        near(147, lower[1], "right edge profile follows the rotated lens y");
        turns = RearCameraRingGeometry.clockwiseTurns(572, 904, 0, 0, 0, 296, 3);
        lower = RearCameraRingGeometry.windowPoint(lowerX, geometry.get("lowerY"), turns, 572, 904, 0, 0);
        near(425, lower[0], "bottom edge profile follows the rotated lens x");
        near(757, lower[1], "bottom edge profile follows the rotated lens y");
    }
}
