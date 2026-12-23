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
import androidx.core.view.OneShotPreDrawListener;
import java.util.Map;

/** Reusable rear task. Parking hides the page without discarding its task identity. */
public class RearScreenChargingActivity extends Activity {
    private static final String TAG = "RearScreenChargingActivity";
    private static RearScreenChargingActivity currentInstance;
    // Preview is process-local. Never wake or launch a parked rear task for calibration.
    private static Map<String, Integer> alignmentPreview;

    static boolean canPreviewAlignment() {
        return ChargingService.shouldDisplayCharging() && isSessionVisible(RearAnimationManager.getGeneration());
    }

    static boolean previewAlignment(Map<String, Integer> geometry) {
        alignmentPreview = geometry;
        RearScreenChargingActivity activity = currentInstance;
        if (activity != null && activity.cameraRingsView != null) {
            if (geometry != null && activity.chargingPageStarted) activity.transition.cancel();
            activity.cameraRingsView.previewAlignment(geometry);
        }
        return geometry != null && canPreviewAlignment();
    }
    private long animationSession = -1;
    private boolean contentInitialized, chargingPageStarted, receiverRegistered, activityStarted;
    private SharedPreferences panelPreferences, chargingPreferences;
    private FrameLayout container;
    private RearChargePanelView panelView;
    private RearChargeWaterView waterView;
    private RearCameraRingsView cameraRingsView;
    private RearAlignmentSession editorSession;
    private RearAlignmentView editor;
    private boolean editorInPanel;
    private Runnable removeBackCallback;
    private RearChargeTransition transition;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable activate = this::activateOrPark;
    private final SharedPreferences.OnSharedPreferenceChangeListener panelSettingsListener = (p,k) -> applyPanelSettings();
    private final Runnable sampleBattery = new Runnable() {
        @Override public void run() {
            // A queued sample can run between accepting an edit and drawing its first frame.
            if (RearAlignmentSession.active() || !chargingPageStarted || !ensureRearDisplay()) return;
            ChargingService.refreshPowerConnection();
            if (!chargingPageStarted) return; // Refresh may have started an unplug transition.
            if (!ChargingService.shouldDisplayCharging()) { park(); return; }
            refreshBatteryReadings();
            handler.postDelayed(this, 1000);
        }
    };
    private final BroadcastReceiver finishReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!RearAlignmentSession.active() && !ChargingService.shouldDisplayCharging()) park();
        }
    };
    static boolean isSessionVisible(long session) {
        RearScreenChargingActivity a = currentInstance;
        return a != null && a.animationSession == session && a.chargingPageStarted
                && !a.isFinishing() && !a.isDestroyed() && a.rearDisplay() != null
                && a.rearDisplay().getDisplayId() == 1 && a.rearDisplay().getState() == Display.STATE_ON
                && a.panelView != null && a.panelView.isShown() && a.panelView.getWindowVisibility() == View.VISIBLE;
    }
    static boolean isPrepared() {
        RearScreenChargingActivity a = currentInstance;
        return a != null && a.contentInitialized && !a.isFinishing() && !a.isDestroyed();
    }
    static boolean editorAttached(RearAlignmentSession session) {
        RearScreenChargingActivity a = currentInstance;
        return a != null && a.activityStarted && a.editorSession == session && a.editor != null
                && !a.isFinishing() && !a.isDestroyed() && a.rearDisplay() != null
                && a.rearDisplay().getDisplayId() == 1;
    }

    static boolean editorVisible(RearAlignmentSession session) {
        RearScreenChargingActivity a = currentInstance;
        return editorAttached(session) && a.editor.isShown() && a.editor.isLaidOut()
                && a.editor.getWindowVisibility() == View.VISIBLE && a.rearDisplay().getState() == Display.STATE_ON;
    }

    static void updateEditor(RearAlignmentSession session) {
        if (editorAttached(session)) currentInstance.refreshEditor();
    }

    private void refreshEditor() {
        if (editorSession.update(editor)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    // HyperOS checks the double-tap option on focus change. A child panel gives the
    // editor its own focus lifetime and never changes the charging window's flags.
    private void attachEditorPanel() {
        if (editorInPanel || editor == null) return;
        WindowManager.LayoutParams params = editorSession.editorPanel();
        IBinder token = getWindow().getDecorView().getWindowToken();
        if (params == null || token == null) return;
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
        params.token = token;
        params.width = params.height = WindowManager.LayoutParams.MATCH_PARENT;
        params.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        if (Build.VERSION.SDK_INT >= 30) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            params.setFitInsetsTypes(0);
        }
        params.setTitle("RearCharge.RingEditor");
        if (editor.getParent() == container) container.removeView(editor);
        try {
            getWindowManager().addView(editor, params);
            editorInPanel = true;
            Log.i(TAG, "Rear editor panel attached");
        } catch (RuntimeException rejected) {
            Log.w(TAG, "Rear editor using inline layout", rejected);
        }
    }

    @android.annotation.TargetApi(33)
    private void registerRearBack() {
        android.window.OnBackInvokedDispatcher dispatcher = getOnBackInvokedDispatcher();
        android.window.OnBackInvokedCallback callback = this::handleRearBack;
        dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
        removeBackCallback = () -> dispatcher.unregisterOnBackInvokedCallback(callback);
    }

    private void showEditor(RearAlignmentSession session) {
        if (editorSession == session) {
            attachEditorPanel();
            if (!editorInPanel && editor.getParent() == null) container.addView(editor);
            refreshEditor();
            return;
        }
        hideContent(true);
        RearCameraAlignment panel = new RearCameraAlignment(rearDisplay());
        editor = new RearAlignmentView(this, panel, session.draft, values -> {
            if (currentInstance == this && editorSession == session) session.apply(values);
        });
        editorSession = session;
        refreshEditor();
        panelView.setVisibility(View.INVISIBLE);
        cameraRingsView.setVisibility(View.INVISIBLE);
        waterView.setVisibility(View.INVISIBLE);
        attachEditorPanel();
        if (!editorInPanel) container.addView(editor, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        container.setVisibility(View.VISIBLE);
        OneShotPreDrawListener.add(editor, () -> {
            if (editorVisible(session) && RearAlignmentSession.current() == session) RearAlignmentSession.screenChanged();
        });
    }

    static void detachEditor(RearAlignmentSession session) {
        RearScreenChargingActivity a = currentInstance;
        if (a == null || a.editorSession != session) return;
        a.removeEditor();
    }

    private void removeEditor() {
        if (editor == null) return;
        editor.stopInteraction();
        container.setVisibility(View.INVISIBLE);
        if (editorInPanel) {
            editorInPanel = false;
            getWindowManager().removeViewImmediate(editor);
            Log.i(TAG, "Rear editor panel removed");
        } else {
            container.removeView(editor);
        }
        editor = null;
        editorSession = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        panelView.setVisibility(View.VISIBLE);
        cameraRingsView.setVisibility(View.VISIBLE);
        waterView.setVisibility(View.VISIBLE);
        applyPanelSettings();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (RearAlignmentSession.active() && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (editor != null) editor.stopInteraction();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (!RearAlignmentSession.active()) return super.dispatchTouchEvent(event);
        // Never route touches from the editor to the ordinary page, including between frames.
        if (editor != null && editorSession == RearAlignmentSession.current()) super.dispatchTouchEvent(event);
        return true;
    }
    static boolean awaitingPresentation() {
        RearScreenChargingActivity a = currentInstance;
        return a != null && a.chargingPageStarted && a.container.getAlpha() == 0f;
    }

    static void revealSession(long session, boolean animate) {
        RearScreenChargingActivity a = currentInstance;
        if (a == null || a.animationSession != session || !a.chargingPageStarted) return;
        if (animate && alignmentPreview == null) {
            Log.i(TAG, "Rear logo entrance session=" + session);
            a.transition.enter();
        }
        a.container.setAlpha(1f);
    }

    static boolean exiting() {
        RearScreenChargingActivity a = currentInstance;
        return a != null && a.transition != null && a.transition.exiting();
    }

    static boolean cancelExitForReconnect() {
        if (!exiting()) return false;
        // Suppress the old pixels until a new proximity check permits showing data.
        currentInstance.hideContent(false);
        return true;
    }

    static void closeCurrent(long session, boolean animate) {
        if (RearAlignmentSession.active()) return;
        RearScreenChargingActivity a = currentInstance;
        if (a == null || !a.contentInitialized || a.isFinishing() || a.isDestroyed()) return;
        if (animate && exiting()) return;
        if (animate && session >= 0 && a.activityStarted && isSessionVisible(session) && !awaitingPresentation()) {
            a.chargingPageStarted = false;
            a.handler.removeCallbacks(a.sampleBattery);
            a.waterView.setActive(false);
            Log.i(TAG, "Rear logo exit session=" + session);
            a.transition.exit(() -> {
                if (currentInstance == a && session == a.animationSession && !ChargingService.shouldDisplayCharging()) {
                    a.park();
                }
                ChargingService.exitFinished();
            });
        } else if (!ChargingService.shouldDisplayCharging()) {
            if (a.activityStarted) a.park();
            else a.hideContent(true);
        }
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
        if (Build.VERSION.SDK_INT >= 33) registerRearBack();
        // A restored task may be the first component after process recreation.
        chargingPreferences = getSharedPreferences("mrss_settings", MODE_PRIVATE);
        if (chargingPreferences.getBoolean("charging_animation_enabled", true)) {
            try { androidx.core.content.ContextCompat.startForegroundService(this, new Intent(this, ChargingService.class)); }
            catch (RuntimeException error) { Log.w(TAG, "Charge monitoring could not restart", error); }
        }
        forceRearScreenDensityBeforeInflate();
        setContentView(R.layout.activity_rear_screen_charging);
        container = findViewById(R.id.charging_container);
        container.setVisibility(View.INVISIBLE);
        panelView = findViewById(R.id.charging_panel);
        waterView = findViewById(R.id.charging_water_effect);
        cameraRingsView = findViewById(R.id.charging_camera_rings);
        transition = new RearChargeTransition(container, panelView, waterView, cameraRingsView);
        cameraRingsView.previewAlignment(alignmentPreview);
        container.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> applySafeArea(panelView,r-l,b-t));
        panelPreferences = getSharedPreferences(RearChargeSettings.PREFERENCES, MODE_PRIVATE);
        panelPreferences.registerOnSharedPreferenceChangeListener(panelSettingsListener);
        applyPanelSettings();
        IntentFilter filter = new IntentFilter("com.tgwgroup.MiRearScreenSwitcher.INTERRUPT_CHARGING_ANIMATION");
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
        RearAlignmentSession sessionEditor = RearAlignmentSession.current();
        if (sessionEditor != null) {
            showEditor(sessionEditor);
            return;
        }
        ChargingService.refreshPowerConnection();
        if (!ChargingService.shouldDisplayCharging()) {
            if (!transition.exiting()) park();
            return;
        }
        long session = RearAnimationManager.getGeneration();
        if (animationSession != session || !chargingPageStarted) {
            transition.cancel();
            // The window can be attached before the rear display has power.
            // Keep the readings masked until the first frame has been staged.
            container.setAlpha(0f);
        }
        animationSession = session;
        chargingPageStarted = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        container.setVisibility(View.VISIBLE);
        handler.removeCallbacks(sampleBattery);
        sampleBattery.run();
        if (!chargingPageStarted) return;
        waterView.setActive(true);
        if (isSessionVisible(session)) ChargingService.chargingPageActivated(session);
        else OneShotPreDrawListener.add(panelView, () -> ChargingService.chargingPageActivated(session));
        Log.i(TAG, "Rear task visible session=" + animationSession + " task=" + getTaskId());
    }
    private boolean ensureRearDisplay() {
        if (rearDisplay() != null && rearDisplay().getDisplayId() == 1) return true;
        if (contentInitialized) hideContent(true);
        finish(); return false;
    }
    private void hideContent(boolean releaseWindow) {
        chargingPageStarted = false;
        waterView.setActive(false);
        handler.removeCallbacks(sampleBattery);
        container.setVisibility(View.INVISIBLE);
        container.setAlpha(1f);
        boolean interruptedExit = transition.exiting();
        transition.cancel();
        if (interruptedExit) ChargingService.exitFinished();
        if (!releaseWindow) return;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(false);
    }
    private void park() {
        if (RearAlignmentSession.active() || !contentInitialized || isFinishing() || isDestroyed()) return;
        hideContent(true);
        moveTaskToBack(true);
        Log.i(TAG, "Rear task parked=" + getTaskId());
    }
    @Override protected void onPause() {
        if (editor != null) editor.stopInteraction();
        super.onPause();
        ChargingService.chargingPagePaused(animationSession);
    }
    @Override protected void onStop() {
        activityStarted = false;
        removeEditor();
        // Preserve the lock-screen flags during an ordinary task interruption.
        if (contentInitialized) hideContent(!ChargingService.shouldDisplayCharging());
        handler.removeCallbacks(activate);
        super.onStop(); ChargingService.chargingPagePaused(animationSession);
    }
    @Override public void onBackPressed() { handleRearBack(); }

    private void handleRearBack() {
        if (RearAlignmentSession.active()) {
            if (editor != null) editor.stopInteraction();
            return;
        }
        if (exiting()) return;
        ChargingService.dismissChargingPage(animationSession);
        if (!exiting() && chargingPageStarted) park();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (contentInitialized && ensureRearDisplay()) {
            applySafeArea(panelView, container.getWidth(), container.getHeight());
        }
    }
    @Override protected void onDestroy() {
        if (removeBackCallback != null) removeBackCallback.run();
        removeEditor();
        if (transition != null) transition.cancel();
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
        transition.setBackground(background);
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
