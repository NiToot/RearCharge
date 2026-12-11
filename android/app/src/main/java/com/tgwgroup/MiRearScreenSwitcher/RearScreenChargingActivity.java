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

import android.app.Activity;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.FrameLayout;
import java.util.Map;

/** Reusable rear task. Parking hides the page without discarding its task identity. */
public class RearScreenChargingActivity extends Activity {
    private static final String TAG = "RearScreenChargingActivity";
    private static RearScreenChargingActivity currentInstance;
    private long animationSession = -1;
    private boolean contentInitialized, chargingPageStarted, receiverRegistered, activityStarted;
    private SharedPreferences panelPreferences, chargingPreferences;
    private RearChargePanelView panelView;
    private RearChargeWaterView waterView;
    private RearCameraRingsView cameraRingsView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable activate = this::activateOrPark;
    private final SharedPreferences.OnSharedPreferenceChangeListener panelSettingsListener = (p,k) -> applyPanelSettings();
    private final Runnable sampleBattery = new Runnable() {
        @Override public void run() {
            if (!chargingPageStarted || !ensureRearDisplay()) return;
            ChargingService.refreshPowerConnection();
            if (!ChargingService.shouldDisplayCharging()) { park(); return; }
            refreshBatteryReadings();
            handler.postDelayed(this, 1000);
        }
    };
    private final BroadcastReceiver finishReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!ChargingService.shouldDisplayCharging()) park();
        }
    };
    static boolean isSessionVisible(long session) {
        RearScreenChargingActivity a = currentInstance;
        return a != null && a.animationSession == session && a.chargingPageStarted
                && !a.isFinishing() && !a.isDestroyed() && a.rearDisplay() != null
                && a.rearDisplay().getDisplayId() == 1 && a.rearDisplay().getState() == Display.STATE_ON
                && a.panelView != null && a.panelView.isShown();
    }
    static boolean isPrepared() {
        RearScreenChargingActivity a = currentInstance;
        return a != null && a.contentInitialized && !a.isFinishing() && !a.isDestroyed();
    }
    static void parkCurrent() {
        RearScreenChargingActivity a = currentInstance;
        if (a != null) a.handler.post(() -> { if (!ChargingService.shouldDisplayCharging()) a.park(); });
    }
    static void refreshCurrentSession() {
        RearScreenChargingActivity a = currentInstance;
        if (a != null && a.activityStarted) {
            a.handler.removeCallbacks(a.activate);
            a.handler.post(a.activate);
        }
    }
    private Display rearDisplay() { return getWindowManager().getDefaultDisplay(); }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (rearDisplay() == null || rearDisplay().getDisplayId() != 1) { finish(); return; }
        currentInstance = this;
        // A restored task may be the first component after process recreation.
        chargingPreferences = getSharedPreferences("mrss_settings", MODE_PRIVATE);
        if (chargingPreferences.getBoolean("charging_animation_enabled", true)) {
            try { androidx.core.content.ContextCompat.startForegroundService(this, new Intent(this, ChargingService.class)); }
            catch (RuntimeException error) { Log.w(TAG, "Charge monitoring could not restart", error); }
        }
        forceRearScreenDensityBeforeInflate();
        setContentView(R.layout.activity_rear_screen_charging);
        View container = findViewById(R.id.charging_container);
        container.setVisibility(View.INVISIBLE);
        panelView = findViewById(R.id.charging_panel);
        waterView = findViewById(R.id.charging_water_effect);
        cameraRingsView = findViewById(R.id.charging_camera_rings);
        container.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> applySafeArea(panelView,r-l,b-t));
        panelPreferences = getSharedPreferences(RearChargeSettings.PREFERENCES, MODE_PRIVATE);
        panelPreferences.registerOnSharedPreferenceChangeListener(panelSettingsListener);
        applyPanelSettings();
        IntentFilter filter = new IntentFilter("com.tgwgroup.MiRearScreenSwitcher.FINISH_CHARGING_ANIMATION");
        filter.addAction("com.tgwgroup.MiRearScreenSwitcher.INTERRUPT_CHARGING_ANIMATION");
        androidx.core.content.ContextCompat.registerReceiver(this, finishReceiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        receiverRegistered = contentInitialized = true;
    }
    @Override protected void onStart() {
        super.onStart();
        activityStarted = true;
        refreshCurrentSession();
    }
    @Override protected void onResume() { super.onResume(); refreshCurrentSession(); }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        refreshCurrentSession();
    }
    private void activateOrPark() {
        if (!activityStarted || !contentInitialized || isFinishing() || isDestroyed() || !ensureRearDisplay()) return;
        ChargingService.refreshPowerConnection();
        if (!ChargingService.shouldDisplayCharging()) { park(); return; }
        animationSession = RearAnimationManager.getGeneration();
        chargingPageStarted = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        findViewById(R.id.charging_container).setVisibility(View.VISIBLE);
        handler.removeCallbacks(sampleBattery);
        sampleBattery.run();
        waterView.setActive(chargingPageStarted);
        ChargingService.chargingPageActivated(animationSession);
        Log.i(TAG, "Rear task visible session=" + animationSession + " task=" + getTaskId());
    }
    private boolean ensureRearDisplay() {
        if (rearDisplay() != null && rearDisplay().getDisplayId() == 1) return true;
        if (contentInitialized) {
            waterView.setActive(false);
            findViewById(R.id.charging_container).setVisibility(View.INVISIBLE);
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(false);
        finish(); return false;
    }
    private void park() {
        if (!contentInitialized || isFinishing() || isDestroyed()) return;
        chargingPageStarted = false;
        waterView.setActive(false);
        handler.removeCallbacks(sampleBattery);
        findViewById(R.id.charging_container).setVisibility(View.INVISIBLE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(false);
        moveTaskToBack(true);
        Log.i(TAG, "Rear task parked=" + getTaskId());
    }
    @Override protected void onPause() { super.onPause(); ChargingService.chargingPagePaused(animationSession); }
    @Override protected void onStop() {
        activityStarted = false;
        chargingPageStarted = false;
        if (waterView != null) waterView.setActive(false);
        handler.removeCallbacks(activate);
        handler.removeCallbacks(sampleBattery);
        super.onStop(); ChargingService.chargingPagePaused(animationSession);
    }
    @Override public void onBackPressed() { ChargingService.dismissChargingPage(animationSession); park(); }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (contentInitialized && ensureRearDisplay()) {
            View container = findViewById(R.id.charging_container);
            applySafeArea(panelView, container.getWidth(), container.getHeight());
        }
    }
    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (receiverRegistered) unregisterReceiver(finishReceiver);
        if (panelPreferences != null) panelPreferences.unregisterOnSharedPreferenceChangeListener(panelSettingsListener);
        if (currentInstance == this) currentInstance = null;
        super.onDestroy();
        ChargingService.chargingPagePaused(animationSession);
    }
    private void forceRearScreenDensityBeforeInflate() {
        try {
            // 从缓存获取背屏DPI（适配所有小米双屏设备）
            RearDisplayHelper.RearDisplayInfo info = DisplayInfoCache.getInstance().getCachedInfo(this);
            int rearScreenDpi = info.densityDpi;
            
            // DisplayManager provides live metrics; never sleep or query a shell on the UI thread.
            if (rearScreenDpi <= 0) return;

            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            int currentDpi = metrics.densityDpi;
            
            Log.d(TAG, String.format("🔧 inflate前 - 当前DPI=%d, 背屏DPI=%d", currentDpi, rearScreenDpi));
            
            metrics.densityDpi = rearScreenDpi;
            metrics.density = rearScreenDpi / 160f;
            metrics.scaledDensity = metrics.density;
            
            android.content.res.Configuration config = new android.content.res.Configuration(getResources().getConfiguration());
            config.densityDpi = rearScreenDpi;
            
            getResources().updateConfiguration(config, metrics);
            
            Log.d(TAG, String.format("✅ inflate前已强制应用背屏DPI: %d", metrics.densityDpi));
                
        } catch (Exception e) {
            Log.e(TAG, "❌ inflate前应用DPI失败", e);
        }
    }
    
    private void applyPanelSettings() {
        Map<String, Object> settings = RearChargeSettings.fromStored(panelPreferences.getAll());
        Map<String, Object> profile = RearChargeSettings.profile(settings);
        int background = Color.parseColor((String) profile.get("background"));
        findViewById(R.id.charging_container).setBackgroundColor(background);
        panelView.setProfile(profile);
        waterView.setEffect(Boolean.TRUE.equals(settings.get(RearChargeSettings.WATER_LEVEL_ENABLED)), background,
                (String) settings.get(RearChargeSettings.WATER_LEVEL_COLOR));
        cameraRingsView.setEffect(Boolean.TRUE.equals(settings.get(RearChargeSettings.CAMERA_RINGS_ENABLED)), settings);
    }

    private void refreshBatteryReadings() {
        RearChargeSession.Snapshot snapshot = ChargingService.chargeSnapshot();
        panelView.setSnapshot(snapshot);
        waterView.setLevel(snapshot == null ? -1 : snapshot.level);
        cameraRingsView.setSnapshot(snapshot,
                chargingPreferences.getFloat(TemperatureAlert.THRESHOLD_KEY, TemperatureAlert.DEFAULT_THRESHOLD));
    }
    private void applySafeArea(View panel, int width, int height) {
        RearDisplayHelper.RearDisplayInfo info = DisplayInfoCache.getInstance().getCachedInfo(this);
        android.graphics.Rect safe = info == null ? new android.graphics.Rect() : info.cutout;
        int left = safe.left;
        // The 17 Pro's two cameras are at the left in landscape.
        if (left == 0 && safe.top == 0 && safe.right == 0 && safe.bottom == 0 && width > height) left = Math.round(width * 0.30f);
        cameraRingsView.setCameraAreaWidth(left);
        FrameLayout.LayoutParams margins = (FrameLayout.LayoutParams) panel.getLayoutParams();
        if (margins.leftMargin == left && margins.topMargin == safe.top
                && margins.rightMargin == safe.right && margins.bottomMargin == safe.bottom) return;
        margins.setMargins(left, safe.top, safe.right, safe.bottom);
        panel.setLayoutParams(margins);
    }
}
