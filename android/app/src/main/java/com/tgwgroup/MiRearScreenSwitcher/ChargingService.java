/*
 * Author: AntiOblivionis
 * QQ: 319641317
 * Github: https://github.com/GoldenglowSusie/
 * Bilibili: 罗德岛T0驭械术师澄闪
 * 
 * Chief Tester: 汐木泽
 * 
 * Co-developed with AI assistants:
 * - Cursor
 * - Claude-4.5-Sonnet
 * - GPT-5
 * - Gemini-2.5-Pro
 */

package com.tgwgroup.MiRearScreenSwitcher;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.IBinder;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import com.tgwgroup.rearcharge.bridge.IRearLink;

/**
 * 充电状态监听服务
 * 监听电源连接事件，插电后在背屏显示充电电量动画
 */
public class ChargingService extends Service implements SensorEventListener {
    private static final long PROXIMITY_WAKE_TIMEOUT_MS = 30000;
    private volatile boolean destroyed;
    private volatile boolean chargingConnected;
    private final RearChargeSession chargeSession = new RearChargeSession();
    private final RearChargeDisplayControls displayControls = new RearChargeDisplayControls();
    private RearCountdownStore countdownStore;
    private boolean powerStateKnown;
    private SensorManager sensors;
    private Sensor rearProximity;
    private boolean proximityListening;
    private volatile boolean waitingForProximity;
    private PowerManager.WakeLock proximityWakeLock;
    private long lastEstimateAt;
    private long connectionGeneration;
    private boolean telemetryInFlight;
    private final java.util.concurrent.ExecutorService telemetryWorker = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final RearChargeLaunchWindow launchWindow = new RearChargeLaunchWindow();
    private android.hardware.display.DisplayManager displays;
    private volatile String displayStatus = "idle";
    private boolean preparingTask;
    private Runnable finishBriefDisplay;
    private long briefSession = -1;
    private long visibleSession = -1;
    private final ITaskObserver taskObserver = new ITaskObserver.Stub() {
        @Override public void onTasksChanged() {
            sampleHandler.post(() -> {
                if (!destroyed && shouldDisplayCharging()
                        && !RearScreenChargingActivity.isSessionVisible(RearAnimationManager.getGeneration())) requestLockRecovery();
            });
        }
    };
    static String displayStatus() {
        ChargingService owner = instance;
        if (owner == null) return "service_stopped";
        if (owner.chargingConnected && owner.autoDisplayEnabled()) {
            RearChargeDisplayControls.Pause pause = owner.displayControls.pauseAt(SystemClock.elapsedRealtime());
            if (pause == RearChargeDisplayControls.Pause.TIMED_OUT) return "timer_expired";
            if (pause == RearChargeDisplayControls.Pause.COVERED) return "paused_covered";
        }
        if (RearScreenChargingActivity.isSessionVisible(RearAnimationManager.getGeneration())) return "visible";
        return owner.displayStatus.equals("visible") ? "requesting" : owner.displayStatus;
    }
    static void retryDisplay() {
        ChargingService owner = instance;
        if (owner == null || owner.destroyed) return;
        refreshPowerConnection();
        owner.displayControls.allowRetry();
        owner.startChargingPageIfReady();
        if (shouldDisplayCharging()) owner.requestLockRecovery(); else owner.prepareChargingTask();
    }
    private void cancelBriefDisplay() {
        if (finishBriefDisplay != null) sampleHandler.removeCallbacks(finishBriefDisplay);
        finishBriefDisplay = null;
        briefSession = -1;
    }

    static void beginAlignment() {
        ChargingService owner = instance;
        if (owner == null || owner.destroyed) return;
        owner.cancelBriefDisplay();
        owner.sampleHandler.removeCallbacks(owner.endManualPreview);
        owner.launchWindow.cancel();
        owner.sampleHandler.removeCallbacks(owner.reconcileChargingDisplay);
        owner.stopWakeupLoop();
        // Retire the previous page token so a pending callback can't dismiss the editor
        // or block the single decision made when editing ends. Keep telemetry and timing.
        RearAnimationManager.cancelCurrent(RearAnimationManager.AnimationType.CHARGING);
        owner.displayControls.takeEntrance();
        owner.updateProximityWakeLock();
    }

    static void endAlignment(boolean applied) {
        ChargingService owner = instance;
        if (owner == null || owner.destroyed) return;
        // A plug during editing belongs to the new connection, without a delayed logo.
        owner.displayControls.takeEntrance();
        if (!owner.chargingConnected) return;
        if (countdownRemainingMs() == 0) {
            owner.closeExpiredDisplay();
            return;
        }
        if (applied) owner.displayControls.applyAlignment(true, owner.autoDisplayEnabled(), SystemClock.elapsedRealtime());
        owner.updateProximityMonitoring();
        if (owner.displayControls.isManualPreview()) {
            owner.sampleHandler.postDelayed(owner.endManualPreview, 8000);
        }
        owner.startChargingPageIfReady();
    }

    private final Runnable endManualPreview = () -> {
        if (!displayControls.isManualPreview()) return;
        if (autoDisplayEnabled()) resumeAutomaticDisplay();
        else closeChargingPage();
    };

    private void resumeAutomaticDisplay() {
        displayControls.finishManualPreview();
        sampleHandler.removeCallbacks(endManualPreview);
        RearScreenChargingActivity.refreshCurrentSession();
    }

    static void chargingPageActivated(long session) {
        ChargingService owner = instance;
        if (owner == null || !shouldDisplayCharging()
                || !RearAnimationManager.isCurrent(RearAnimationManager.AnimationType.CHARGING, session)
                || !RearScreenChargingActivity.isSessionVisible(session)) return;
        owner.visibleSession = session;
        RearScreenChargingActivity.revealSession(session, owner.displayControls.takeEntrance());
        owner.displayControls.finishResume();
        owner.updateProximityWakeLock();
        owner.displayStatus = "visible";
        if (owner.displayControls.isManualPreview()) return;
        if (owner.chargingAlwaysOnEnabled) owner.startWakeupAndUpdateLoop();
        else if (owner.briefSession != session) {
            if (owner.finishBriefDisplay != null) owner.sampleHandler.removeCallbacks(owner.finishBriefDisplay);
            owner.briefSession = session;
            owner.finishBriefDisplay = () -> {
                if (!owner.destroyed && !owner.chargingAlwaysOnEnabled
                        && RearAnimationManager.isCurrent(RearAnimationManager.AnimationType.CHARGING, session)) {
                    owner.displayControls.dismissPage();
                    owner.closeChargingPage(true);
                }
            };
            owner.sampleHandler.postDelayed(owner.finishBriefDisplay, 8000);
        }
    }
    static boolean shouldDisplayCharging() {
        ChargingService owner = instance;
        return owner != null && owner.canShowChargingPage()
                && RearAnimationManager.getCurrentAnimation() == RearAnimationManager.AnimationType.CHARGING;
    }
    static void refreshPowerConnection() {
        ChargingService owner = instance;
        if (owner == null || owner.destroyed) return;
        Intent battery = owner.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null) owner.updateChargingConnection(battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
    }

    static long countdownRemainingMs() {
        ChargingService owner = instance;
        return owner == null || !owner.chargingConnected
                ? -1 : owner.displayControls.remainingMs(SystemClock.elapsedRealtime());
    }

    static void setDisplayCountdown(Integer minutes) {
        ChargingService owner = instance;
        if (owner == null || owner.destroyed) throw new IllegalStateException("Charging service is unavailable");
        refreshPowerConnection();
        if (!owner.chargingConnected) throw new IllegalStateException("Connect power to set a countdown");
        long now = SystemClock.elapsedRealtime();
        boolean wasExpired = owner.displayControls.pauseAt(now) == RearChargeDisplayControls.Pause.TIMED_OUT;
        if (minutes == null) {
            owner.clearCountdown();
        } else {
            owner.countdownStore.save(owner.displayControls.startCountdown(minutes, now));
            owner.scheduleCountdown();
        }
        owner.updateProximityMonitoring();
        if (wasExpired) {
            owner.displayControls.requestResume();
            owner.startChargingPageIfReady();
        }
    }

    static void refreshCoverSetting() {
        ChargingService owner = instance;
        if (owner == null || owner.destroyed) return;
        owner.displayControls.setCoverEnabled(owner.prefs.getBoolean(RearChargeDisplayControls.COVER_ENABLED_KEY, false));
        owner.updateProximityMonitoring();
        owner.resumePausedPage();
    }

    private boolean autoDisplayEnabled() {
        return !destroyed && prefs != null && prefs.getBoolean("charging_animation_enabled", true);
    }

    private boolean canShowChargingPage() {
        return !RearAlignmentSession.active() && chargingConnected && displayEnabled() && !waitingForProximity
                && displayControls.pauseAt(SystemClock.elapsedRealtime()) == RearChargeDisplayControls.Pause.NONE;
    }

    private boolean displayEnabled() {
        return autoDisplayEnabled() || (!destroyed && displayControls.isManualPreview());
    }

    private final Runnable countdownElapsed = this::closeExpiredDisplay;

    private void scheduleCountdown() {
        sampleHandler.removeCallbacks(countdownElapsed);
        long remaining = displayControls.remainingMs(SystemClock.elapsedRealtime());
        if (remaining > 0) sampleHandler.postDelayed(countdownElapsed, remaining);
        else if (remaining == 0) closeExpiredDisplay();
    }

    private void clearCountdown() {
        displayControls.clearCountdown();
        countdownStore.clear();
        sampleHandler.removeCallbacks(countdownElapsed);
    }

    private void closeExpiredDisplay() {
        if (displayControls.remainingMs(SystemClock.elapsedRealtime()) != 0) return;
        if (RearAlignmentSession.active()) return; // The original deadline stays authoritative.
        displayControls.takeEntrance();
        displayControls.finishResume();
        stopProximityMonitoring();
        if (RearAnimationManager.getCurrentAnimation() == RearAnimationManager.AnimationType.CHARGING
                || RearScreenChargingActivity.exiting()) closeChargingPage();
    }

    private final Runnable proximityTimeout = () -> {
        waitingForProximity = false;
        resumeAfterProximity();
    };

    private final Runnable proximityWakeCheck = this::updateProximityWakeLock;

    private void resumePausedPage() {
        if (displayControls.hasPendingResume()) startChargingPageIfReady();
    }

    private void resumeAfterProximity() {
        resumePausedPage();
        if (proximityWakeLock != null && proximityWakeLock.isHeld()) {
            // Allow the recovery request to reach the rear display before the CPU can suspend.
            sampleHandler.removeCallbacks(proximityWakeCheck);
            sampleHandler.postDelayed(proximityWakeCheck, 1500);
        }
    }

    private void updateProximityMonitoring() {
        if (((!chargingConnected || !displayEnabled()) && !RearScreenChargingActivity.exiting()) || rearProximity == null
                || !prefs.getBoolean(RearChargeDisplayControls.COVER_ENABLED_KEY, false)
                || displayControls.remainingMs(SystemClock.elapsedRealtime()) == 0) {
            stopProximityMonitoring();
        } else if (!proximityListening && chargingConnected && displayEnabled()) {
            proximityListening = sensors.registerListener(this, rearProximity, SensorManager.SENSOR_DELAY_NORMAL, sampleHandler);
            long session = RearAnimationManager.getGeneration();
            waitingForProximity = proximityListening && !RearScreenChargingActivity.isSessionVisible(session);
            if (waitingForProximity) {
                pauseRequestedChargingPage();
                sampleHandler.postDelayed(proximityTimeout, 1000);
            }
            updateProximityWakeLock();
        }
    }

    private void stopProximityMonitoring() {
        waitingForProximity = false;
        sampleHandler.removeCallbacks(proximityTimeout);
        displayControls.setCovered(false);
        boolean wasListening = proximityListening;
        proximityListening = false;
        updateProximityWakeLock();
        if (wasListening) sensors.unregisterListener(this, rearProximity);
    }

    private void updateProximityWakeLock() {
        sampleHandler.removeCallbacks(proximityWakeCheck);
        boolean needed = !RearAlignmentSession.active() && proximityListening && displayControls.needsCoverWakeLock(
                rearProximity.isWakeUpSensor(), waitingForProximity, SystemClock.elapsedRealtime());
        try {
            if (!needed) {
                if (proximityWakeLock != null && proximityWakeLock.isHeld()) proximityWakeLock.release();
                return;
            }
            if (proximityWakeLock == null) {
                PowerManager power = getSystemService(PowerManager.class);
                if (power == null) return;
                proximityWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RearCharge:Covered");
                proximityWakeLock.setReferenceCounted(false);
            }
            proximityWakeLock.acquire(PROXIMITY_WAKE_TIMEOUT_MS);
            sampleHandler.postDelayed(proximityWakeCheck, PROXIMITY_WAKE_TIMEOUT_MS / 2);
        } catch (RuntimeException error) {
            Log.w(TAG, "CPU wake lock update failed for rear proximity", error);
        }
    }

    private void pauseRequestedChargingPage() {
        if (RearAnimationManager.getCurrentAnimation() != RearAnimationManager.AnimationType.CHARGING) return;
        displayControls.requestResume();
        updateProximityWakeLock();
        closeChargingPage();
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!proximityListening || event.sensor != rearProximity || event.values.length == 0
                || !Float.isFinite(event.values[0]) || event.values[0] < 0) return;
        long now = SystemClock.elapsedRealtime();
        RearChargeDisplayControls.Pause previous = displayControls.pauseAt(now);
        boolean wasWaiting = waitingForProximity;
        sampleHandler.removeCallbacks(proximityTimeout);
        boolean covered = RearProximitySensor.isCovered(rearProximity, event.values[0]);
        displayControls.setCovered(covered);
        waitingForProximity = false;
        if (RearAlignmentSession.active()) return; // Observe only, never swap the panel.
        RearChargeDisplayControls.Pause next = displayControls.pauseAt(now);
        if (next == RearChargeDisplayControls.Pause.TIMED_OUT) closeExpiredDisplay();
        else if (covered && RearScreenChargingActivity.exiting()) closeChargingPage();
        else if (next == RearChargeDisplayControls.Pause.COVERED) {
            if (previous != next) pauseRequestedChargingPage();
        } else if (wasWaiting || previous == RearChargeDisplayControls.Pause.COVERED) {
            resumeAfterProximity();
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    private final TemperatureAlert temperatureAlert = new TemperatureAlert();
    private boolean temperatureNotificationPosted;
    private PowerManager.WakeLock temperatureWakeLock;
    static boolean temperatureAlertActive() {
        ChargingService owner = instance;
        return owner != null && !owner.destroyed && owner.chargingConnected && owner.temperatureAlert.isActive();
    }
    static void resetTemperatureAlert() {
        ChargingService owner = instance;
        if (owner == null) return;
        owner.temperatureAlert.reset();
        owner.temperatureNotificationPosted = false;
        owner.updateTemperatureWakeLock(0);
        TemperatureNotifications.cancel(owner);
    }
    private final Handler sampleHandler = new Handler(android.os.Looper.getMainLooper());
    private final Runnable sampleTelemetry = new Runnable() {
        @Override public void run() {
            if (destroyed || !chargingConnected) return;
            closeExpiredDisplay();
            if (!telemetryInFlight) {
                telemetryInFlight = true;
                final long connection = connectionGeneration;
                final boolean readEstimate = lastEstimateAt == 0 || android.os.SystemClock.elapsedRealtime() - lastEstimateAt >= 5000;
                telemetryWorker.execute(() -> {
                    try { sampleBattery(connection, readEstimate); }
                    catch (RuntimeException error) { Log.w(TAG, "Battery sample failed", error); }
                    finally { sampleHandler.post(() -> telemetryInFlight = false); }
                });
            }
            if (!destroyed && chargingConnected) sampleHandler.postDelayed(this, 1000);
        }
    };

    static RearChargeSession.Snapshot chargeSnapshot() {
        ChargingService owner = instance;
        return owner == null || owner.destroyed || !owner.chargingConnected ? null
                : owner.chargeSession.snapshot(android.os.SystemClock.elapsedRealtime());
    }

    private void sampleBattery(long connection, boolean readEstimate) {
        Intent battery = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = -1, millivolts = 0, status = BatteryManager.BATTERY_STATUS_UNKNOWN;
        double temperature = Double.NaN;
        if (battery != null) {
            level = RearChargeReadings.percent(battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                    battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1));
            millivolts = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
            temperature = RearChargeReadings.celsius(battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE));
            status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        }
        long current = Long.MIN_VALUE;
        BatteryManager manager = (BatteryManager) getSystemService(BATTERY_SERVICE);
        try { if (manager != null) current = manager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW); }
        catch (RuntimeException error) { Log.w(TAG, "Current reading failed", error); }
        long at = android.os.SystemClock.elapsedRealtime(), estimate = -1;
        String reason = "system_unavailable";
        if (readEstimate && manager != null && android.os.Build.VERSION.SDK_INT >= 28) {
            try {
                estimate = manager.computeChargeTimeRemaining();
                reason = estimate < 0 ? "system_unavailable" : "system_value";
            } catch (RuntimeException error) {
                reason = "system_error";
                Log.w(TAG, "System ETA read failed", error);
            }
        }
        final long sampleAt = at, rawEstimate = estimate;
        final String readReason = reason;
        final int batteryLevel = level, batteryStatus = status, voltage = millivolts;
        final double batteryTemperature = temperature, amperes = current == Long.MIN_VALUE ? Double.NaN : current / 1000000.0;
        final double power = RearChargeReadings.watts(millivolts, current);
        sampleHandler.post(() -> {
            if (destroyed || !chargingConnected || connectionGeneration != connection) return;
            chargeSession.add(sampleAt, power, batteryLevel, batteryTemperature, amperes,
                    voltage <= 0 ? Double.NaN : voltage / 1000.0, batteryStatus);
            if (readEstimate) {
                chargeSession.updateEstimate(batteryStatus == 2 ? rawEstimate : -1, sampleAt, readReason);
                lastEstimateAt = sampleAt;
                RearChargeSession.Snapshot snapshot = chargeSession.snapshot(android.os.SystemClock.elapsedRealtime());
                Log.d(TAG, "ETA rawMs=" + rawEstimate + " reason=" + snapshot.etaReason + " source=" + snapshot.etaSource);
            }
            updateTemperature(batteryTemperature);
        });
    }

    private void updateTemperature(double temperature) {
        if (destroyed || prefs == null) return;
        long now = android.os.SystemClock.elapsedRealtime();
        temperatureAlert.update(now, temperature, chargingConnected,
                prefs.getBoolean("temperature_alert_enabled", true),
                prefs.getFloat(TemperatureAlert.THRESHOLD_KEY, TemperatureAlert.DEFAULT_THRESHOLD));
        // Battery broadcasts wake detection; hold the CPU only to confirm a transition.
        updateTemperatureWakeLock(temperatureAlert.confirmationRemainingMs(now));
        if (!temperatureAlert.isActive()) {
            if (temperatureNotificationPosted) TemperatureNotifications.cancel(this);
            temperatureNotificationPosted = false;
        } else if (!temperatureNotificationPosted && Double.isFinite(temperature)) {
            temperatureNotificationPosted = TemperatureNotifications.post(this, temperature, false);
        }
    }

    private void updateTemperatureWakeLock(long remainingMs) {
        try {
            if (remainingMs <= 0) {
                if (temperatureWakeLock != null && temperatureWakeLock.isHeld()) temperatureWakeLock.release();
            } else {
                if (temperatureWakeLock == null) {
                    PowerManager manager = (PowerManager) getSystemService(POWER_SERVICE);
                    if (manager == null) return;
                    temperatureWakeLock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RearCharge:TemperatureConfirmation");
                    temperatureWakeLock.setReferenceCounted(false);
                }
                if (!temperatureWakeLock.isHeld()) temperatureWakeLock.acquire(Math.min(32000, remainingMs + 2000));
            }
        } catch (RuntimeException error) { Log.w(TAG, "Temperature confirmation wake lock unavailable", error); }
    }

    private static final String TAG = "ChargingService";
    private SharedPreferences prefs;
    private volatile RearControlConnection taskService;
    private PowerManager.WakeLock wakeLock;
    
    // 静态实例，供RearScreenChargingActivity访问
    private static volatile ChargingService instance;
    
    private boolean chargingAlwaysOnEnabled;

    public static ITaskService getTaskService() {
        ChargingService owner = instance;
        RearControlConnection current = owner == null ? null : owner.taskService;
        return current == null ? null : current.shizukuTasks();
    }

    static boolean mayRecoverCharging(long session) {
        ChargingService owner = instance;
        return owner != null && !owner.displayControls.isManualPreview() && owner.canShowChargingPage()
                && owner.prefs.getBoolean("charging_always_on_enabled", true)
                && RearAnimationManager.isCurrent(RearAnimationManager.AnimationType.CHARGING, session);
    }
    
    private final RearControlClient.Listener taskServiceConnection = service -> {
        if (destroyed || taskService == service) return;
        if (taskService != null) taskService.observe(taskObserver, false);
        // Invalidate queued launches without resetting this plug session, cover or deadline.
        launchWindow.cancel();
        sampleHandler.removeCallbacks(this.reconcileChargingDisplay);
        taskService = service;
        if (service == null) {
            displayStatus = "waiting_control";
            return;
        }
        if ("waiting_control".equals(displayStatus)) displayStatus = "idle";
        service.observe(taskObserver, true);
        ITaskService shell = service.shizukuTasks();
        if (shell != null) DisplayInfoCache.getInstance().initializeAsync(shell);
        startChargingPageIfReady();
        if (shouldDisplayCharging()) requestLockRecovery();
        else prepareChargingTask();
    };
    
    // V3.5: 设置变化广播接收器
    private BroadcastReceiver settingsReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Log.d(TAG, "收到设置变化广播");
            chargingAlwaysOnEnabled = prefs.getBoolean("charging_always_on_enabled", true);
            Log.d(TAG, "充电动画常亮: " + chargingAlwaysOnEnabled);
            if (!chargingAlwaysOnEnabled || !prefs.getBoolean("charging_animation_enabled", true)) {
                closeChargingPage(true);
            } else if (chargingConnected) {
                displayControls.allowRetry();
                if (RearAnimationManager.getCurrentAnimation() == RearAnimationManager.AnimationType.CHARGING) {
                    requestLockRecovery();
                } else {
                    startChargingPageIfReady();
                }
            }
        }
    };
    
    // V3.5: 恢复充电动画广播接收器
    private BroadcastReceiver resumeChargingReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if ("com.tgwgroup.MiRearScreenSwitcher.RESUME_CHARGING_ANIMATION".equals(intent.getAction())) {
                Log.d(TAG, "🔋 收到恢复充电动画广播，准备恢复");
                
                // 获取当前电量
                final long finishedSession = RearAnimationManager.getGeneration();
                
                // 延迟后重新启动充电动画
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    try {
                        if (!canShowChargingPage() || !chargingAlwaysOnEnabled
                                || RearAnimationManager.getGeneration() != finishedSession || RearAnimationManager.isAnimationPlaying()) return;
                        startChargingPageIfReady();
                    } catch (Exception e) {
                        Log.e(TAG, "恢复充电动画失败", e);
                    }
                }, 300);  // 300ms延迟，确保通知Activity完全销毁
            }
        }
    };
    
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                updateChargingConnection(intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
                updateTemperature(RearChargeReadings.celsius(intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE)));
            } else if (Intent.ACTION_POWER_CONNECTED.equals(action)) {
                updateChargingConnection(true);
            } else if (Intent.ACTION_POWER_DISCONNECTED.equals(action)) {
                updateChargingConnection(false);
            } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                RearAlignmentSession.screenChanged();
                refreshPowerConnection();
                if (shouldDisplayCharging()) requestLockRecovery(); else prepareChargingTask();
            } else if (Intent.ACTION_SCREEN_OFF.equals(action) || Intent.ACTION_DREAMING_STARTED.equals(action)) {
                if (RearAlignmentSession.active()) RearAlignmentSession.screenChanged();
                else requestLockRecovery();
            }
        }
    };

    private void updateChargingConnection(boolean connected) {
        // Restore before any launch, even if the first battery report is unplugged.
        if (!powerStateKnown) {
            powerStateKnown = true;
            displayControls.restoreCountdown(countdownStore.restore(connected));
        }
        if (chargingConnected == connected) return;
        chargingConnected = connected;
        connectionGeneration++;
        resetTemperatureAlert();
        sampleHandler.removeCallbacks(sampleTelemetry);
        chargeSession.start(android.os.SystemClock.elapsedRealtime());
        lastEstimateAt = 0;
        if (connected) {
            boolean interruptedExit = RearScreenChargingActivity.cancelExitForReconnect();
            displayControls.beginConnection(interruptedExit);
            scheduleCountdown();
            updateProximityMonitoring();
            startChargingPageIfReady();
            if (interruptedExit && !shouldDisplayCharging()) RearScreenChargingActivity.closeCurrent(-1, false);
            sampleTelemetry.run();
        } else {
            // Decide while the previous deadline and proximity state are still known.
            if (RearAlignmentSession.active()) displayControls.finishManualPreview();
            else closeChargingPage(true);
            clearCountdown();
            displayControls.finishResume();
            if (!RearScreenChargingActivity.exiting()) stopProximityMonitoring();
            prepareChargingTask();
        }
    }

    private void prepareChargingTask() {
        if (preparingTask || !canPrepareChargingTask() || taskService == null
                || RearScreenChargingActivity.isPrepared()) return;
        preparingTask = true;
        RearControlConnection service = taskService;
        RearAnimationManager.LAUNCHES.execute(() -> {
            try {
                if (!canPrepareChargingTask()) return;
                int foreground = service.foreground();
                if (foreground == IRearLink.EMPTY || foreground == IRearLink.OTHER) return;
                if (service != taskService || !canPrepareChargingTask()) return;
                android.os.Bundle extras = new android.os.Bundle();
                extras.putBoolean("standby", true);
                service.launch(extras);
            } catch (Exception error) { Log.w(TAG, "Rear task preparation unavailable", error); }
            finally { sampleHandler.post(() -> preparingTask = false); }
        });
    }

    private boolean canPrepareChargingTask() {
        return !RearAlignmentSession.active() && autoDisplayEnabled() && !primaryLocked()
                && (!chargingConnected || canShowChargingPage());
    }

    private void startChargingPageIfReady() {
        if (RearAlignmentSession.active() || !chargingConnected || !displayEnabled()
                || RearAnimationManager.getCurrentAnimation() == RearAnimationManager.AnimationType.CHARGING) return;
        RearChargeDisplayControls.Pause pause = displayControls.pauseAt(SystemClock.elapsedRealtime());
        if (pause == RearChargeDisplayControls.Pause.TIMED_OUT || pause == RearChargeDisplayControls.Pause.DISMISSED) return;
        if (pause == RearChargeDisplayControls.Pause.COVERED || waitingForProximity) {
            displayControls.deferBlockedStart();
            updateProximityWakeLock();
            return;
        }
        if (taskService == null) return;

        boolean resumeAfterPause = displayControls.hasPendingResume();
        RearAnimationManager.AnimationType interrupted =
                RearAnimationManager.startAnimation(RearAnimationManager.AnimationType.CHARGING);
        if (interrupted == RearAnimationManager.AnimationType.NOTIFICATION) {
            RearAnimationManager.sendInterruptBroadcast(this, interrupted);
        }
        showChargingOnRearScreen(resumeAfterPause);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "ChargingService created");
        
        // 保存实例
        instance = this;
        TemperatureNotifications.cancel(this);
        
        prefs = getSharedPreferences("mrss_settings", Context.MODE_PRIVATE);
        chargingAlwaysOnEnabled = prefs.getBoolean("charging_always_on_enabled", true);
        displayControls.setCoverEnabled(prefs.getBoolean(RearChargeDisplayControls.COVER_ENABLED_KEY, false));
        int bootCount = -1;
        try {
            bootCount = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (SecurityException unavailable) {
            Log.w(TAG, "Boot count unavailable, limiting countdown recovery to this process");
        }
        countdownStore = new RearCountdownStore(prefs, bootCount);
        // Older builds used unscoped deadlines. Never import them into a new session.
        if (prefs.contains("rear_countdown_deadline") || prefs.contains("rear_countdown_boot")) {
            prefs.edit().remove("rear_countdown_deadline").remove("rear_countdown_boot").apply();
        }
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        rearProximity = RearProximitySensor.find(sensors);
        startForeground(NOTIFICATION_ID, RearScreenKeeperService.createServiceNotification(this));
        
        displays = (android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE);
        if (displays != null) displays.registerDisplayListener(displayListener, sampleHandler);

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_DREAMING_STARTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);  // 监听拔电事件
        Intent battery = registerReceiver(batteryReceiver, filter);
        if (battery != null) {
            updateChargingConnection(battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
        }
        
        // V3.5: 注册设置变化广播接收器
        IntentFilter settingsFilter = new IntentFilter("com.tgwgroup.MiRearScreenSwitcher.RELOAD_CHARGING_SETTINGS");
        androidx.core.content.ContextCompat.registerReceiver(this, settingsReceiver, settingsFilter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        
        // V3.5: 注册恢复充电动画广播接收器
        IntentFilter resumeFilter = new IntentFilter("com.tgwgroup.MiRearScreenSwitcher.RESUME_CHARGING_ANIMATION");
        androidx.core.content.ContextCompat.registerReceiver(this, resumeChargingReceiver, resumeFilter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        
        // 绑定TaskService
        bindTaskService();
        
    }
    
    private static final int NOTIFICATION_ID = 1001; // 与其他Service共用ID

    private void acquireWakeLock(long timeoutMs) {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                if (wakeLock == null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MRSS:ChargingWake");
                    wakeLock.setReferenceCounted(false);
                }
                if (!wakeLock.isHeld()) {
                    wakeLock.acquire(timeoutMs);
                    Log.d(TAG, "🔒 PARTIAL_WAKE_LOCK acquired for " + timeoutMs + "ms");
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to acquire wakelock: " + t.getMessage());
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
                Log.d(TAG, "🔓 PARTIAL_WAKE_LOCK released");
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to release wakelock: " + t.getMessage());
        }
    }
    
    // The preference changes synchronously, but delivery of onStartCommand can
    // race the activity's next battery poll. Begin closing on the same UI turn.
    static void onAutoDisplayDisabled() {
        ChargingService owner = instance;
        if (owner == null || owner.destroyed || owner.autoDisplayEnabled()) return;
        owner.displayControls.finishResume();
        owner.closeChargingPage(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "ChargingService started");
        refreshPowerConnection();
        if (autoDisplayEnabled() && displayControls.isManualPreview()) resumeAutomaticDisplay();
        if (!displayEnabled()) onAutoDisplayDisabled();
        updateProximityMonitoring();
        if (autoDisplayEnabled()) startChargingPageIfReady();
        if (intent != null && intent.getBooleanExtra("retryDisplay", false)) retryDisplay();
        if (!chargingConnected) prepareChargingTask();
        
        // 确保TaskService已绑定
        if (taskService == null) {
            bindTaskService();
        }
        
        return START_STICKY;
    }
    
    private void bindTaskService() {
        if (!destroyed) RearControlClient.bind(this, taskServiceConnection);
    }
    
    private void closeChargingPage() {
        closeChargingPage(false);
    }

    private void closeChargingPage(boolean animate) {
        displayStatus = "idle";
        launchWindow.cancel();
        sampleHandler.removeCallbacks(reconcileChargingDisplay);
        cancelBriefDisplay();
        if (displayControls.isManualPreview()) {
            displayControls.finishManualPreview();
            sampleHandler.removeCallbacks(endManualPreview);
            if (!autoDisplayEnabled()) stopProximityMonitoring();
        }
        stopWakeupLoop();
        RearAnimationManager.clearChargingAlwaysOnFlag();
        // A pending launch may not have created an activity to release the session.
        long session = RearAnimationManager.cancelCurrent(RearAnimationManager.AnimationType.CHARGING);
        RearScreenChargingActivity.closeCurrent(session, animate && !waitingForProximity
                && displayControls.canAnimateExit(SystemClock.elapsedRealtime()));
        if (session >= 0) RearScreenKeeperService.resumeMonitoring();
    }

    // Continue observing an already-active proximity sensor until the last visible frame.
    static void exitFinished() {
        ChargingService owner = instance;
        if (owner != null && !owner.destroyed && (!owner.chargingConnected || !owner.autoDisplayEnabled())) {
            owner.stopProximityMonitoring();
        }
    }
    
    private void showChargingOnRearScreen(boolean resumeAfterPause) {
        displayStatus = "requesting";
        long session = RearAnimationManager.getGeneration();
        long now = SystemClock.elapsedRealtime();
        if (resumeAfterPause) launchWindow.resumeAfterPause(session, now);
        else launchWindow.start(session, now, false);
        RearScreenChargingActivity.refreshCurrentSession();
        Log.i(TAG, "Plug session requested rear page");
        scheduleDisplayCheck(0);
    }

    private boolean primaryLocked() {
        android.app.KeyguardManager keyguard = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        return keyguard != null && keyguard.isKeyguardLocked();
    }

    private final android.hardware.display.DisplayManager.DisplayListener displayListener =
            new android.hardware.display.DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { }
        @Override public void onDisplayRemoved(int id) {
            if (id == 1 && RearScreenChargingActivity.exiting()) closeChargingPage();
        }
        @Override public void onDisplayChanged(int id) {
            android.view.Display display = displays.getDisplay(id);
            if (id == 1 && display != null && display.getState() == android.view.Display.STATE_ON
                    && RearScreenChargingActivity.awaitingPresentation()) {
                chargingPageActivated(RearAnimationManager.getGeneration());
            }
            if (id == 1 && RearScreenChargingActivity.exiting()
                    && (display == null || display.getState() != android.view.Display.STATE_ON)) closeChargingPage();
            if ((id == 0 || id == 1) && display != null
                    && display.getState() != android.view.Display.STATE_ON) requestLockRecovery();
        }
    };

    static void chargingPagePaused(long session) {
        ChargingService owner = instance;
        if (owner != null && mayRecoverCharging(session)) owner.requestLockRecovery();
    }

    static void dismissChargingPage(long session) {
        ChargingService owner = instance;
        if (owner != null && RearAnimationManager.isCurrent(RearAnimationManager.AnimationType.CHARGING, session)) {
            owner.displayControls.dismissPage();
            owner.closeChargingPage(true);
        }
    }

    static boolean retainChargingSession(long session, boolean finishing) {
        ChargingService owner = instance;
        if (owner == null) return false;
        if (mayRecoverCharging(session) && (!finishing || owner.primaryLocked()
                || owner.launchWindow.active(session, android.os.SystemClock.elapsedRealtime()))) {
            owner.requestLockRecovery();
            return true;
        }
        if (RearAnimationManager.isCurrent(RearAnimationManager.AnimationType.CHARGING, session)) {
            owner.launchWindow.cancel();
            owner.stopWakeupLoop();
        }
        return false;
    }

    private void requestLockRecovery() {
        refreshPowerConnection();
        if (!shouldDisplayCharging()) return;
        long session = RearAnimationManager.getGeneration();
        long now = SystemClock.elapsedRealtime();
        if (displayControls.hasPendingResume()) {
            launchWindow.resumeAfterPause(session, now);
        } else if (visibleSession != session) {
            launchWindow.start(session, now, false);
        } else {
            if (!mayRecoverCharging(session)) return;
            launchWindow.start(session, now, true);
        }
        scheduleDisplayCheck(150);
    }

    private void scheduleDisplayCheck(long delay) {
        sampleHandler.removeCallbacks(reconcileChargingDisplay);
        sampleHandler.postDelayed(reconcileChargingDisplay, delay);
    }

    private final Runnable reconcileChargingDisplay = () -> {
        refreshPowerConnection();
        final long session = RearAnimationManager.getGeneration();
        if (!canShowChargingPage()
                || !RearAnimationManager.isCurrent(RearAnimationManager.AnimationType.CHARGING, session)) {
            launchWindow.cancel();
            stopWakeupLoop();
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        boolean visible = RearScreenChargingActivity.isSessionVisible(session);
        if (!launchWindow.active(session, now)) {
            if (!visible) {
                Log.w(TAG, "Rear page not confirmed; keeping plug session for a later task/unlock/connection event");
                displayStatus = "waiting_system";
                launchWindow.cancel();
                stopWakeupLoop();
            } else launchWindow.cancel();
            return;
        }
        if (visible) {
            displayStatus = "visible";
            Log.i(TAG, "Rear charging page started and visible");
            launchWindow.cancel();
            chargingPageActivated(session);
            return;
        }
        RearControlConnection service = taskService;
        final long ticket = launchWindow.ticket();
        if (service != null && launchWindow.claim(session, now, chargingConnected,
                displayEnabled(), chargingAlwaysOnEnabled, primaryLocked(), visible)) {
            final boolean recovery = launchWindow.isRecovery();
            final boolean requiresKeepOn = launchWindow.requiresKeepOn();
            RearAnimationManager.LAUNCHES.execute(() -> {
                try {
                    if (!launchWindow.enterWorker(session, ticket, android.os.SystemClock.elapsedRealtime())) return;
                    if (!launchAllowed(session, ticket)) return;
                    int foreground = service.foreground();
                    if (requiresKeepOn && !mayRecoverCharging(session)) return;
                    if (foreground == IRearLink.OTHER) {
                        sampleHandler.post(() -> {
                            if (launchAllowed(session, ticket)) {
                                displayStatus = "other_app";
                                launchWindow.cancel();
                                stopWakeupLoop();
                            }
                        });
                        return;
                    }
                    if (recovery && foreground == IRearLink.EMPTY) {
                        if (!requiresKeepOn) wakeSleepingRearForRecovery(service, session, ticket);
                        return;
                    }
                    if (!launchAllowed(session, ticket)) return;
                    android.os.Bundle extras = new android.os.Bundle();
                    RearChargeSession.Snapshot snapshot = chargeSnapshot();
                    extras.putInt("batteryLevel", snapshot == null ? -1 : snapshot.level);
                    extras.putLong("animationSession", session);
                    acquireWakeLock(10000);
                    boolean accepted = service.launch(extras);
                    Log.i(TAG, "Rear " + (recovery ? "recovery" : "launch") + " requestSubmitted=" + accepted
                            + "; waiting for visible confirmation");
                } catch (Exception error) {
                    Log.w(TAG, "Rear page launch failed", error);
                } finally {
                    releaseWakeLock();
                    launchWindow.finished(session, ticket, android.os.SystemClock.elapsedRealtime());
                }
            });
        }
        scheduleDisplayCheck(250);
    };

    private void wakeSleepingRearForRecovery(RearControlConnection service, long session, long ticket)
            throws android.os.RemoteException {
        int interactive = service.interactive();
        android.view.Display rear = displays == null ? null : displays.getDisplay(1);
        boolean asleep = interactive == 0 || (interactive < 0 && rear != null
                && rear.getState() == android.view.Display.STATE_OFF);
        if (asleep && launchAllowed(session, ticket)
                && launchWindow.claimRecoveryWake(session, ticket, SystemClock.elapsedRealtime())) {
            acquireWakeLock(10000);
            service.wake();
        }
    }

    private boolean launchAllowed(long session, long ticket) {
        return canShowChargingPage()
                && RearAnimationManager.isCurrent(RearAnimationManager.AnimationType.CHARGING, session)
                && launchWindow.active(session, ticket, android.os.SystemClock.elapsedRealtime());
    }

    @Override
    public void onDestroy() {
        resetTemperatureAlert();
        destroyed = true;
        sampleHandler.removeCallbacks(endManualPreview);
        connectionGeneration++;
        telemetryWorker.shutdownNow();
        if (taskService != null) taskService.observe(taskObserver, false);
        if (displays != null) displays.unregisterDisplayListener(displayListener);
        sampleHandler.removeCallbacks(sampleTelemetry);
        sampleHandler.removeCallbacks(countdownElapsed);
        stopProximityMonitoring();
        closeChargingPage();
        RearControlClient.unbind(taskServiceConnection);
        taskService = null;

        super.onDestroy();
        
        // 停止前台服务
        stopForeground(true);
        
        // 清除静态实例
        instance = null;
        
        try {
            unregisterReceiver(batteryReceiver);
        } catch (Exception e) {
            Log.e(TAG, "Error unregistering battery receiver", e);
        }
        
        // V3.5: 注销设置变化接收器
        try {
            unregisterReceiver(settingsReceiver);
        } catch (Exception e) {
            Log.e(TAG, "Error unregistering settings receiver", e);
        }
        
        // V3.5: 注销恢复充电动画接收器
        try {
            unregisterReceiver(resumeChargingReceiver);
        } catch (Exception e) {
            Log.e(TAG, "Error unregistering resume charging receiver", e);
        }
        
    }
    
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
    
    // V3.5: 启动唤醒和更新电量循环
    private void startWakeupAndUpdateLoop() {
        if (!shouldDisplayCharging()) return;
        RearWakeController.acquireKeepingBright(this, this, () -> shouldDisplayCharging()
                && prefs.getBoolean("charging_always_on_enabled", true));
    }
    
    // V3.5: 停止唤醒循环
    private void stopWakeupLoop() {
        RearWakeController.release(this);
    }
}

