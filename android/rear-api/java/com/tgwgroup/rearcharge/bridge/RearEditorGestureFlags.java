package com.tgwgroup.rearcharge.bridge;

import java.lang.reflect.Field;

/** Only for new, disposable editor panel attributes. No changes to the charging window. */
public final class RearEditorGestureFlags {
    private RearEditorGestureFlags() {}

    public static boolean enable(Object attrs) {
        try {
            Class<?> type = attrs.getClass();
            int mask = type.getField("MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP").getInt(null);
            if (Integer.bitCount(mask) != 1) return false;
            Field flags = type.getField("miuiFlags");
            flags.setInt(attrs, flags.getInt(attrs) | mask);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }
}
