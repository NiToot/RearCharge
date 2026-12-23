/* Rear Charge, derived from MRSS by AntiOblivionis, GPL-3.0. */
package com.tgwgroup.MiRearScreenSwitcher;

import android.Manifest;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import io.flutter.embedding.android.FlutterActivity;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.plugin.common.MethodChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

public class MainActivity extends FlutterActivity {
    private static final int NOTIFICATION_PERMISSION_REQUEST = 1001;
    private static final Executor SETTINGS_WRITER = Executors.newSingleThreadExecutor();
    private MethodChannel channel;
    private RearCameraAlignment editingAlignment;
    private final List<MethodChannel.Result> notificationPermissionRequests = new ArrayList<>();
    private final SupportCodeSaver supportCodeSaver = new SupportCodeSaver(this);
    private final RearControlClient.Listener controlListener = control -> {
        if (channel != null) channel.invokeMethod("onControlChanged", control != null);
    };
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        supportCodeSaver.restoreState(state);
        RearControlClient.bind(this, controlListener);
        // Removed MRSS utility services must not survive a configuration restored from an older release.
        getSharedPreferences("mrss_settings", MODE_PRIVATE).edit()
                .putBoolean("always_wakeup_enabled", false).putBoolean("notification_service_enabled", false).apply();
        stopService(new Intent(this, AlwaysWakeUpService.class));
        stopService(new Intent(this, NotificationService.class));
        stopService(new Intent(this, RearScreenKeeperService.class));
    }
    @Override protected void onStop() {
        if (editingAlignment != null) RearScreenChargingActivity.previewAlignment(null);
        super.onStop();
    }
    @Override public void onDestroy() {
        RearAlignmentSession.ownerDestroyed(this);
        if (editingAlignment != null) RearScreenChargingActivity.previewAlignment(null);
        RearControlClient.unbind(controlListener);
        finishNotificationPermission(false);
        if (channel != null) channel.setMethodCallHandler(null);
        channel = null;
        super.onDestroy();
    }
    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        supportCodeSaver.saveState(state);
    }
    @Override public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        supportCodeSaver.onActivityResult(requestCode, resultCode, data);
    }
    private void requestNotificationPermission(MethodChannel.Result result) {
        if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            result.success(true);
            return;
        }
        notificationPermissionRequests.add(result);
        if (notificationPermissionRequests.size() != 1) return;
        try {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    NOTIFICATION_PERMISSION_REQUEST);
        } catch (RuntimeException error) {
            notificationPermissionRequests.remove(result);
            throw error;
        }
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST) {
            finishNotificationPermission(grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED);
        }
    }
    private void finishNotificationPermission(boolean granted) {
        for (MethodChannel.Result result : notificationPermissionRequests) result.success(granted);
        notificationPermissionRequests.clear();
    }

    // Serialize Apply operations across Activity recreation. Report success only
    // after the preference file has been written, without blocking either display.
    private void persist(SharedPreferences.Editor editor, MethodChannel.Result result) {
        persist(editor::commit, result);
    }

    private void persist(BooleanSupplier commit, MethodChannel.Result result) {
        SETTINGS_WRITER.execute(() -> {
            try {
                if (!commit.getAsBoolean()) throw new IllegalStateException("Could not save settings");
            } catch (RuntimeException error) {
                runOnUiThread(() -> result.error("CHARGE_ERROR", error.getMessage(), null));
                return;
            }
            runOnUiThread(() -> result.success(true));
        });
    }

    void saveAlignment(RearCameraAlignment panel, Object arguments, java.util.function.Consumer<Boolean> done) {
        SharedPreferences prefs = getSharedPreferences(RearChargeSettings.PREFERENCES, MODE_PRIVATE);
        SETTINGS_WRITER.execute(() -> {
            boolean result;
            try { result = panel.save(prefs, arguments); }
            catch (RuntimeException error) {
                android.util.Log.w("RearAlignment", "Unable to save alignment", error);
                result = false;
            }
            boolean success = result;
            runOnUiThread(() -> done.accept(success));
        });
    }

    private void savePanel(Map<String, Object> values, MethodChannel.Result result) {
        SharedPreferences prefs = getSharedPreferences(RearChargeSettings.PREFERENCES, MODE_PRIVATE);
        persist(() -> RearPanelPreferences.save(prefs, values), result);
    }

    @Override public void configureFlutterEngine(FlutterEngine engine) {
        super.configureFlutterEngine(engine);
        channel = new MethodChannel(engine.getDartExecutor().getBinaryMessenger(), "com.display.switcher/task");
        channel.setMethodCallHandler((call, result) -> {
            try {
                SharedPreferences prefs = getSharedPreferences("mrss_settings", MODE_PRIVATE);
                switch (call.method) {
                    case "getControlState": result.success(RearControlClient.get(this).state()); break;
                    case "selectControlMode":
                        RearControlClient.get(this).select(call.argument("mode"), result::success); break;
                    case "requestNotificationPermission":
                        requestNotificationPermission(result); break;
                    case "getChargingControls": {
                        boolean legacy = getSharedPreferences("FlutterSharedPreferences", MODE_PRIVATE).getBoolean("flutter.charging_animation_enabled", true);
                        result.success(Map.of(
                                "versionName", BuildConfig.VERSION_NAME,
                                "enabled", prefs.getBoolean("charging_animation_enabled", legacy),
                                "alwaysOn", prefs.getBoolean("charging_always_on_enabled", true),
                                "coverPauseEnabled", prefs.getBoolean(RearChargeDisplayControls.COVER_ENABLED_KEY, false),
                                "coverPauseSupported", RearProximitySensor.find(
                                        (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE)) != null,
                                "countdownMinutes", RearChargeSettings.storedCountdownMinutes(
                                        prefs.getAll().get(RearChargeSettings.COUNTDOWN_MINUTES))));
                        break;
                    }
                    case "getTemperatureSettings":
                        result.success(Map.of("enabled", prefs.getBoolean("temperature_alert_enabled", true),
                                "threshold", prefs.getFloat(TemperatureAlert.THRESHOLD_KEY, TemperatureAlert.DEFAULT_THRESHOLD),
                                "notificationsAllowed", TemperatureNotifications.allowed(this))); break;
                    case "setTemperatureSettings": {
                        Object enabled = call.argument("enabled"), threshold = call.argument("threshold");
                        if (!(enabled instanceof Boolean) || !(threshold instanceof Number)
                                || !TemperatureAlert.validThreshold(((Number) threshold).doubleValue()))
                            throw new IllegalArgumentException("Invalid temperature reminder setting");
                        boolean changed = prefs.getBoolean("temperature_alert_enabled", true) != (Boolean) enabled
                                || prefs.getFloat(TemperatureAlert.THRESHOLD_KEY, TemperatureAlert.DEFAULT_THRESHOLD) != ((Number) threshold).floatValue();
                        prefs.edit().putBoolean("temperature_alert_enabled", (Boolean) enabled)
                                .putFloat(TemperatureAlert.THRESHOLD_KEY, ((Number) threshold).floatValue()).apply();
                        if (changed) ChargingService.resetTemperatureAlert();
                        result.success(true); break;
                    }
                    case "testTemperatureNotification": result.success(TemperatureNotifications.post(this, 0, true)); break;
                    case "openTemperatureNotificationSettings":
                        TemperatureNotifications.createChannel(this);
                        startActivity(new Intent(android.os.Build.VERSION.SDK_INT >= 26 ? android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS : android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(android.os.Build.VERSION.SDK_INT >= 26 ? null : android.net.Uri.parse("package:" + getPackageName()))
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())
                                .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, TemperatureNotifications.CHANNEL));
                        result.success(null); break;
                    case "toggleChargingService": {
                        boolean enabled = Boolean.TRUE.equals(call.argument("enabled"));
                        Intent service = new Intent(this, ChargingService.class);
                        boolean previous = prefs.getBoolean("charging_animation_enabled", true);
                        prefs.edit().putBoolean("charging_animation_enabled", enabled).apply();
                        if (enabled && !previous) service.putExtra("retryDisplay", true);
                        // The switch controls rear visibility, not the battery-monitoring session.
                        try { ContextCompat.startForegroundService(this, service); }
                        catch (RuntimeException error) {
                            prefs.edit().putBoolean("charging_animation_enabled", previous).apply();
                            throw error;
                        }
                        if (previous && !enabled) ChargingService.onAutoDisplayDisabled();
                        result.success(true); break;
                    }
                    case "setChargingAlwaysOnEnabled": {
                        boolean enabled = Boolean.TRUE.equals(call.argument("enabled"));
                        prefs.edit().putBoolean("charging_always_on_enabled", enabled).apply();
                        sendBroadcast(new Intent("com.tgwgroup.MiRearScreenSwitcher.RELOAD_CHARGING_SETTINGS").setPackage(getPackageName()));
                        result.success(true); break;
                    }
                    case "setRearCoverPauseEnabled": {
                        Object enabled = call.argument("enabled");
                        if (!(enabled instanceof Boolean)) throw new IllegalArgumentException("Invalid cover pause setting");
                        prefs.edit().putBoolean(RearChargeDisplayControls.COVER_ENABLED_KEY, (Boolean) enabled).apply();
                        ChargingService.refreshCoverSetting();
                        result.success(true); break;
                    }
                    case "setRearCountdownDefault": {
                        int minutes = RearChargeSettings.countdownMinutes(call.argument("minutes"));
                        persist(prefs.edit().putInt(RearChargeSettings.COUNTDOWN_MINUTES, minutes), result);
                        break;
                    }
                    case "setRearCountdown": {
                        Object minutes = call.argument("minutes");
                        ChargingService.setDisplayCountdown(minutes == null ? null : RearChargeSettings.countdownMinutes(minutes));
                        result.success(true); break;
                    }
                    case "saveSupportCode":
                        supportCodeSaver.save(call.arguments, result); break;
                    case "getChargePanelSettings": {
                        SharedPreferences panel = getSharedPreferences(RearChargeSettings.PREFERENCES, MODE_PRIVATE);
                        Map<String, Object> settings = RearChargeSettings.fromStored(panel.getAll());
                        settings.put("cameraRingGeometry", RearCameraAlignment.forDevice(this).current(panel));
                        result.success(settings); break;
                    }
                    case "startRearAlignment":
                        if (editingAlignment != null) {
                            RearScreenChargingActivity.previewAlignment(null);
                            editingAlignment = null;
                        }
                        RearAlignmentSession.start(this, result, RearControlClient.get(this).connected());
                        break;
                    case "cancelRearAlignment":
                        result.success(RearAlignmentSession.cancel(this));
                        break;
                    case "switchRearAlignmentToMain":
                        RearAlignmentSession.switchToMain(this, result);
                        break;
                    case "getCameraAlignment":
                        if (RearAlignmentSession.active()) {
                            result.error("REAR_BUSY", "Rear alignment in progress", null);
                            break;
                        }
                        editingAlignment = RearCameraAlignment.forDevice(this);
                        result.success(editingAlignment.describe(
                                getSharedPreferences(RearChargeSettings.PREFERENCES, MODE_PRIVATE),
                                RearScreenChargingActivity.canPreviewAlignment()));
                        break;
                    case "previewCameraAlignment":
                        if (RearAlignmentSession.active()) { result.success(false); break; }
                        if (editingAlignment == null) editingAlignment = RearCameraAlignment.forDevice(this);
                        result.success(RearScreenChargingActivity.previewAlignment(
                                RearCameraRingGeometry.validate(editingAlignment.defaults, call.arguments)));
                        break;
                    case "saveCameraAlignment":
                        if (RearAlignmentSession.active()) { result.success(false); break; }
                        saveAlignment(RearCameraAlignment.forDevice(this), call.arguments, saved -> {
                            if (saved) {
                                RearScreenChargingActivity.previewAlignment(null);
                                editingAlignment = null;
                            }
                            result.success(saved);
                        });
                        break;
                    case "cancelCameraAlignment":
                        RearScreenChargingActivity.previewAlignment(null);
                        editingAlignment = null;
                        result.success(null);
                        break;
                    case "setChargePanelSettings":
                        savePanel(RearChargeSettings.validateLayout(call.arguments), result); break;
                    case "setRearWaterEffect":
                        savePanel(RearChargeSettings.validateWaterEffect(call.arguments), result); break;
                    case "setRearRingPalette":
                        savePanel(RearChargeSettings.validateRingPalette(call.arguments), result); break;
                    case "setRearRingsEnabled":
                        savePanel(RearChargeSettings.validateRingsEnabled(call.arguments), result); break;
                    case "retryRearDisplay":
                        ContextCompat.startForegroundService(this, new Intent(this, ChargingService.class).putExtra("retryDisplay", true));
                        result.success(null); break;
                    case "openAppSettings":
                        startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:" + getPackageName())));
                        result.success(null); break;
                    case "getBatteryDashboard": result.success(dashboard()); break;
                    default: result.notImplemented();
                }
            } catch (Exception error) { result.error("CHARGE_ERROR", error.getMessage(), null); }
        });
    }

    private static Double finite(double n) { return Double.isFinite(n) ? n : null; }
    private Map<String, Object> dashboard() {
        Map<String, Object> values = new LinkedHashMap<>();
        Intent battery = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = -1, millivolts = 0, status = 1;
        double temperature = Double.NaN;
        boolean connected = false;
        if (battery != null) {
            level = RearChargeReadings.percent(battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1));
            millivolts = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
            status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, 1);
            temperature = RearChargeReadings.celsius(battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE));
            connected = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        }
        long current = Long.MIN_VALUE;
        try { current = ((BatteryManager) getSystemService(BATTERY_SERVICE)).getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW); }
        catch (RuntimeException ignored) { }
        Map<String, Object> profile = RearChargeSettings.profile(RearChargeSettings.fromStored(getSharedPreferences(RearChargeSettings.PREFERENCES, MODE_PRIVATE).getAll()));
        double multiplier = Double.parseDouble((String) profile.get("powerMultiplier"));
        int average = profile.get("smoothing").equals("5s") ? 5 : profile.get("smoothing").equals("3s") ? 3 : 0;
        RearChargeSession.Snapshot session = connected ? ChargingService.chargeSnapshot() : null;
        double power = session == null ? RearChargeReadings.watts(millivolts, current) : session.displayWatts(average);
        values.put("watts", finite(RearChargeReadings.magnitude(power) * multiplier));
        values.put("amps", current == Long.MIN_VALUE ? null : finite(Math.abs(current / 1000000.0)));
        values.put("volts", millivolts <= 0 ? null : millivolts / 1000.0);
        values.put("temperature", finite(temperature)); values.put("level", level);
        values.put("temperatureAlert", connected && ChargingService.temperatureAlertActive());
        values.put("connected", connected);
        values.put("rearDisplayStatus", ChargingService.displayStatus());
        values.put("rearCountdownRemainingMs", ChargingService.countdownRemainingMs());
        values.put("rearTaskPrepared", RearScreenChargingActivity.isPrepared());
        values.put("state", status == 2 ? "charging" : status == 5 ? "full" : status == 3 ? "discharging" : status == 4 ? "paused" : "unknown");
        values.put("peak", session == null ? null : finite(session.peak * multiplier));
        values.put("elapsedMs", session == null ? null : session.elapsedMs);
        values.put("etaSource", session == null ? "unavailable" : session.etaSource);
        values.put("etaReason", session == null ? "service_unavailable" : session.etaReason);
        values.put("etaMs", session == null || session.etaMs < 0 ? null : session.etaMs);
        return values;
    }
}
