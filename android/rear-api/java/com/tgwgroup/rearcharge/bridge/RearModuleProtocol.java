package com.tgwgroup.rearcharge.bridge;

/** Shared by the app and the copy of its embedded module loaded in Rear Screen Center. */
public final class RearModuleProtocol {
    private RearModuleProtocol() {}

    // Never fall back to V1. A standalone module may still be loaded in the same host UID.
    public static final String BIND_SUFFIX = ".BIND_REAR_V2";
    public static final String PERMISSION_SUFFIX = ".permission.BIND_REAR";
}
