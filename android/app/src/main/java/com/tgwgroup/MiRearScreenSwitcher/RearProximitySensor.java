package com.tgwgroup.MiRearScreenSwitcher;

import android.hardware.Sensor;
import android.hardware.SensorManager;
import java.util.Locale;

final class RearProximitySensor {
    private RearProximitySensor() {}

    static Sensor find(SensorManager manager) {
        if (manager == null) return null;
        Sensor fallback = null;
        for (Sensor sensor : manager.getSensorList(Sensor.TYPE_ALL)) {
            String name = sensor.getName().toLowerCase(Locale.ROOT);
            boolean rear = name.contains("back") || name.contains("rear");
            boolean proximity = sensor.getType() == Sensor.TYPE_PROXIMITY || name.contains("proximity");
            if (!rear || !proximity || sensor.getReportingMode() != Sensor.REPORTING_MODE_ON_CHANGE) continue;
            if (sensor.isWakeUpSensor()) return sensor;
            if (fallback == null) fallback = sensor;
        }
        return fallback;
    }

    static boolean isCovered(Sensor sensor, float distance) {
        return distance < sensor.getMaximumRange() * 0.2f;
    }
}
