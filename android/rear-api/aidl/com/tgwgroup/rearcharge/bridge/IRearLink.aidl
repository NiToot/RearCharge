package com.tgwgroup.rearcharge.bridge;

// Only the built-in rear display and RearCharge's own charging page are addressable.
interface IRearLink {
    const int UNKNOWN = -1;
    const int EMPTY = 0;
    const int LAUNCHER = 1;
    const int OWN = 2;
    const int OTHER = 3;

    boolean available();
    int foreground();
    boolean launch(boolean standby, long session, int batteryLevel);
    int interactive();
    boolean wake();
    boolean keepAwake(IBinder owner, boolean enabled);
    void close();
    // Required for protected ring editing. Null means unsupported by the ROM.
    android.view.WindowManager.LayoutParams newEditorPanel();
}
