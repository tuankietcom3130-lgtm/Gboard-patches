/* SPDX-License-Identifier: GPL-3.0-or-later
 * Experimental Xiaomi material backend for the upstream Frosted Glass runtime.
 * Preset words are extracted from MIUIFrequentPhrase.apk (LL2/d;, LL2/n;).
 * The upstream lifecycle, theme, navigation and ordinary blur remain in charge.
 */
package dev.jason.gboardpatches.extension.frostedglass;

import android.content.res.Configuration;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;
import android.view.View;
import android.view.Window;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class GboardMiGlassBackend {
    static final String TAG = "GboardMiGlass3";
    private static final int GLASS_MASK = 0x08;
    private static final int SMALL = 60, LARGE = 200;
    private static final int[] LIGHT = {
        0x3f800000, 0x3f800000, 0x3f333333, 0x3f800000, 0x3e99999a, 0x40200000, 0x3e99999a,
        0x3e051eb8, 0xba83126f, 0x00000000, 0x00000000, 0x3f666666, 0x3f666666, 0x3f666666,
        0x3f333333, 0x00000000, 0x3f19999a, 0x3f333333, 0x3f800000, 0x42100000, 0x40333333,
        0x42800000, 0x43c80000, 0x3f800000, 0x3f4ccccd, 0xbf000000, 0x3f000000, 0xbf4ccccd,
        0x4019999a, 0x400ccccd, 0x3f800000, 0x3f970a3d, 0x40400000, 0x00000000, 0x00000000,
        0x3f800000, 0x00000000, 0x00000000, 0x00000000, 0x00000000, 0x00000000, 0x00000000
     };
    private static final int[] DARK = {
        0x3f800000, 0x3f800000, 0x00000000, 0x3f800000, 0x3e4ccccd, 0x40000000, 0x00000000,
        0x00000000, 0x3ecccccd, 0x3f4ccccd, 0x00000000, 0x3e23d70a, 0x3e23d70a, 0x3e23d70a,
        0x3e4ccccd, 0x00000000, 0x3e4ccccd, 0x3f99999a, 0x3f800000, 0x42400000, 0x40266666,
        0x42a00000, 0x43c80000, 0x3f800000, 0x3ecccccd, 0xbf000000, 0x3f000000, 0xbf4ccccd,
        0x3fb33333, 0x3f99999a, 0x3f800000, 0x3f970a3d, 0x40400000, 0x00000000, 0x00000000,
        0x3f800000, 0x00000000, 0x00000000, 0x00000000, 0x00000000, 0x00000000, 0x00000000
     };
    private static float[] profile(boolean dark) {
        int[] bits = dark ? DARK : LIGHT;
        float[] values = new float[bits.length];
        for (int i = 0; i < bits.length; i++) values[i] = Float.intBitsToFloat(bits[i]);
        return values;
    }
    private static Object call(View view, String name, Class<?>[] params, Object... args)
            throws ReflectiveOperationException {
        Method method = View.class.getDeclaredMethod(name, params);
        method.setAccessible(true);
        return method.invoke(view, args);
    }
    private static Object getField(Object instance, Class<?> owner, String name)
            throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(instance);
    }
    private static int getInt(View view, String name) throws ReflectiveOperationException {
        return (Integer) getField(view, View.class, name);
    }
    private static void setInt(View view, String name, int value) throws ReflectiveOperationException {
        call(view, name, new Class<?>[]{int.class}, value);
    }
    private static void setRadii(View view, int small, int large) throws ReflectiveOperationException {
        call(view, "setMiGlassBlurRadius", new Class<?>[]{int.class, int.class}, small, large);
    }
    private static void setShader(View view, float[] values) throws ReflectiveOperationException {
        call(view, "setMiGlass", new Class<?>[]{float[].class}, (Object) values);
    }
    private static int getMode(View view, String name) throws ReflectiveOperationException {
        return (Integer) call(view, name, new Class<?>[0]);
    }
    private static boolean setWindowType(View view, int type) throws ReflectiveOperationException {
        return Boolean.TRUE.equals(call(view, "setMiBlurWinType", new Class<?>[]{int.class}, type));
    }
    private static void setWindowBlurRadius(Window window, int radius) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setBackgroundBlurRadius(radius);
        }
    }
    private static void step(ThrowingAction action) {
        try { action.run(); } catch (Throwable failure) { Log.w(TAG, "cleanup step failed", failure); }
    }
    private interface ThrowingAction { void run() throws Exception; }

    /** One instance per upstream Window State. No listeners or background work of its own. */
    static final class Session {
        private View target;
        private IBinder token;
        private boolean dark;
        private int windowRadius;
        private int previousBackgroundMode, previousViewMode, previousWindowType;
        private boolean touched, touchedWindowType, touchedWindowBlur, applied;
        private View attemptedRoot;
        private IBinder attemptedToken;
        private boolean attemptedDark;

        boolean apply(Window window, View root, int radius, boolean bounded, boolean crossWindowBlur) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false;
            if (root == null || !root.isAttachedToWindow() || root.getWidth() <= 0 || root.getHeight() <= 0) {
                clear(window);
                return false;
            }
            IBinder currentToken = root.getWindowToken();
            boolean night = (root.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            if (!bounded || !crossWindowBlur || currentToken == null || radius <= 0
                    || !"com.google.android.inputmethod.latin".equals(root.getContext().getPackageName())) {
                clear(window);
                return false;
            }
            if (applied && target == root && token == currentToken && dark == night && windowRadius == radius) {
                return true;
            }
            if (touched || applied) clear(window);
            if (attemptedRoot == root && attemptedToken == currentToken && attemptedDark == night) return false;
            attemptedRoot = root;
            attemptedToken = currentToken;
            attemptedDark = night;
            try {
                int mask = (Integer) call(root, "getMiSupportedMaterialTypes", new Class<?>[]{String.class},
                        root.getContext().getPackageName());
                Log.i(TAG, "material mask=0x" + Integer.toHexString(mask) + " dark=" + night);
                if ((mask & GLASS_MASK) == 0) {
                    Log.w(TAG, "MiGlass not admitted; keeping upstream Frosted Glass");
                    return false;
                }
                // Do not replace a material already owned by another component; its shader cannot be read back.
                if (getInt(root, "mMaterialType") != 0 || getInt(root, "mGlassSmallRadius") != 0
                        || getInt(root, "mGlassBigRadius") != 0) {
                    Log.w(TAG, "existing material; keeping upstream Frosted Glass");
                    return false;
                }
                int bg = getMode(root, "getMiBackgroundBlurMode");
                int view = getMode(root, "getMiViewBlurMode");
                Object viewRoot = call(root, "getViewRootImpl", new Class<?>[0]);
                if (viewRoot == null) return false;
                int type = (Integer) getField(viewRoot, viewRoot.getClass(), "mMiBlurWinType");
                target = root;
                token = currentToken;
                dark = night;
                previousBackgroundMode = bg;
                previousViewMode = view;
                previousWindowType = type;
                touched = true;
                // Same material sequence as MIUI's popupview-glass helper.
                setInt(root, "setMiBackgroundBlurMode", 1);
                setInt(root, "setMiViewBlurMode", 1);
                setInt(root, "setMiViewMaterialType", 1);
                setRadii(root, SMALL, LARGE);
                setShader(root, profile(night));
                touchedWindowType = true;
                if (!setWindowType(root, 1)) throw new IllegalStateException("setMiBlurWinType rejected");
                // Upstream Xiaomi RenderNode fallback also activates the Window compositor blur.
                touchedWindowBlur = true;
                setWindowBlurRadius(window, radius);
                windowRadius = radius;
                if (getInt(root, "mMaterialType") != 1 || getInt(root, "mGlassSmallRadius") != SMALL
                        || getInt(root, "mGlassBigRadius") != LARGE
                        || getMode(root, "getMiBackgroundBlurMode") != 1
                        || getMode(root, "getMiViewBlurMode") != 1) {
                    throw new IllegalStateException("native state readback rejected");
                }
                root.invalidate();
                applied = true;
                Log.i(TAG, "MiGlass state accepted; compositor output requires device verification");
                return true;
            } catch (Throwable failure) {
                Log.w(TAG, "MiGlass unavailable; keeping upstream Frosted Glass", failure);
                release(window); // Keep failure cached for this root/token/theme.
                return false;
            }
        }

        private void release(Window window) {
            View old = target;
            if (old != null && touched) {
                // Xiaomi LR1/d;->y converts null to float[0] for resetting its shader.
                step(() -> setShader(old, new float[0]));
                step(() -> setRadii(old, 0, 0));
                step(() -> setInt(old, "setMiViewMaterialType", 0));
                step(() -> setInt(old, "setMiViewBlurMode", previousViewMode));
                step(() -> setInt(old, "setMiBackgroundBlurMode", previousBackgroundMode));
                if (touchedWindowType && old.getWindowToken() == token)
                    step(() -> setWindowType(old, previousWindowType));
                step(old::invalidate);
            }
            if (touchedWindowBlur) step(() -> setWindowBlurRadius(window, 0));
            if (touched) Log.i(TAG, "MiGlass native state released");
            target = null;
            token = null;
            touched = touchedWindowType = touchedWindowBlur = applied = false;
        }
        void clear(Window window) {
            release(window);
            attemptedRoot = null;
            attemptedToken = null;
        }
    }
}
