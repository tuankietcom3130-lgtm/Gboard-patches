/* SPDX-License-Identifier: GPL-3.0-or-later
 * Experimental Xiaomi material backend for the upstream Frosted Glass runtime.
 * Preset words are extracted from MIUIFrequentPhrase.apk (LL2/d;, LL2/n;).
 * The upstream lifecycle, theme, navigation and ordinary blur remain in charge.
 */
package dev.jason.gboardpatches.extension.frostedglass;

import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.WindowManager;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;
import android.view.View;
import android.view.Window;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class GboardMiGlassBackend {
    static final String TAG = GboardMiGlassStatus.TAG;
    private static final int GLASS_MASK = 0x08;
    private static final int PASS_MASK = 0x01;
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
    private static boolean passEnabled(View view) throws ReflectiveOperationException {
        return Boolean.TRUE.equals(call(view, "getPassWindowBlurEnabled", new Class<?>[0]));
    }
    private static boolean setPassEnabled(View view, boolean enabled) throws ReflectiveOperationException {
        return Boolean.TRUE.equals(call(view, "setPassWindowBlurEnabled",
                new Class<?>[]{boolean.class}, enabled));
    }
    private static String textureState(Object viewRoot, View view) {
        try {
            Object map = getField(viewRoot, viewRoot.getClass(), "mTextureStateMap");
            boolean registered = map instanceof java.util.Map<?, ?> entries
                    && Boolean.TRUE.equals(entries.get(view));
            Object visible = getField(viewRoot, viewRoot.getClass(), "mTextureVis");
            Object sf = getField(viewRoot, viewRoot.getClass(), "mLastSfState");
            boolean textureReady = getField(viewRoot, viewRoot.getClass(), "mSurTex") != null;
            return ", registered=" + registered + ", textureVisible=" + visible
                    + ", sfState=" + sf + ", textureReady=" + textureReady;
        } catch (Throwable ignored) {
            return ", texture state unavailable";
        }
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
        private boolean windowBoundedAtApply;
        private View clipDecor;
        private Object clipNode;
        private GboardFrostedGlassShape clipShape;
        private int clipX, clipY;
        private boolean restoreBlurBehind;
        private int previousBackgroundMode, previousViewMode, previousWindowType;
        private boolean touched, touchedWindowType, touchedWindowBlur, touchedPassBlur, applied;
        private boolean previousPassBlur;
        private long generation;
        private View attemptedRoot;
        private IBinder attemptedToken;
        private boolean attemptedDark;
        private String decision = "MiGlass not attempted";

        String decision() { return decision; }
        private boolean refuse(Window window, String reason) {
            decision = "MiGlass fallback: " + reason;
            GboardMiGlassStatus.report(window.getContext(), decision);
            return false;
        }

        boolean apply(Window window, View root, GboardFrostedGlassShape shape,
                int radius, boolean rootBounded, boolean windowBounded, boolean crossWindowBlur) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return refuse(window, "Android API below 31");
            if (root == null || !root.isAttachedToWindow() || root.getWidth() <= 0 || root.getHeight() <= 0) {
                clear(window);
                return refuse(window, "keyboard root not attached or not measured");
            }
            IBinder currentToken = root.getWindowToken();
            boolean night = (root.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            if (shape == null || !rootBounded || !crossWindowBlur || currentToken == null || radius <= 0
                    || !"com.google.android.inputmethod.latin".equals(root.getContext().getPackageName())) {
                clear(window);
                return refuse(window, "rootBounded=" + rootBounded + ", windowBounded=" + windowBounded
                        + ", crossWindowBlur=" + crossWindowBlur
                        + ", attachedToken=" + (currentToken != null) + ", radius=" + radius
                        + ", package=" + root.getContext().getPackageName());
            }
            if (applied && target == root && token == currentToken && dark == night
                    && windowRadius == radius && windowBoundedAtApply == windowBounded) {
                try {
                    if (clipNode != null) updateClip(root, shape);
                    GboardMiGlassStatus.report(window.getContext(), decision);
                    return true;
                } catch (Throwable failure) {
                    release(window);
                    return refuse(window, "clip update: " + GboardMiGlassStatus.reason(failure));
                }
            }
            if (touched || applied) clear(window);
            if (attemptedRoot == root && attemptedToken == currentToken && attemptedDark == night) {
                GboardMiGlassStatus.report(window.getContext(), decision);
                return false;
            }
            attemptedRoot = root;
            attemptedToken = currentToken;
            attemptedDark = night;
            try {
                int mask = (Integer) call(root, "getMiSupportedMaterialTypes", new Class<?>[]{String.class},
                        root.getContext().getPackageName());
                Log.i(TAG, "material mask=0x" + Integer.toHexString(mask) + " dark=" + night);
                if ((mask & GLASS_MASK) == 0) {
                    return refuse(window, "material mask=0x" + Integer.toHexString(mask) + " lacks glass bit 0x08");
                }
                if ((mask & PASS_MASK) == 0
                        || !Boolean.TRUE.equals(call(root, "isPassWindowBlurWhitelisted",
                                new Class<?>[]{String.class}, root.getContext().getPackageName()))) {
                    return refuse(window, "material mask=0x" + Integer.toHexString(mask)
                            + " lacks pass_blur bit 0x01 or pass blur is not admitted");
                }
                // Do not replace a material already owned by another component; its shader cannot be read back.
                if (getInt(root, "mMaterialType") != 0 || getInt(root, "mGlassSmallRadius") != 0
                        || getInt(root, "mGlassBigRadius") != 0) {
                    return refuse(window, "root already has a material");
                }
                int bg = getMode(root, "getMiBackgroundBlurMode");
                int view = getMode(root, "getMiViewBlurMode");
                boolean pass = passEnabled(root);
                Object viewRoot = call(root, "getViewRootImpl", new Class<?>[0]);
                if (viewRoot == null) return refuse(window, "ViewRootImpl missing");
                int type = (Integer) getField(viewRoot, viewRoot.getClass(), "mMiBlurWinType");
                target = root;
                token = currentToken;
                dark = night;
                previousBackgroundMode = bg;
                previousViewMode = view;
                previousWindowType = type;
                previousPassBlur = pass;
                touched = true;
                // Register the measured keyboard View with Xiaomi's cross-window
                // backdrop producer, using the ROM's normal package admission API.
                // Do not use force-enable or modify the global filter.
                touchedWindowType = true;
                if (!setWindowType(root, 1)) throw new IllegalStateException("setMiBlurWinType rejected");
                if (!pass) {
                    touchedPassBlur = true;
                    if (!setPassEnabled(root, true) || !passEnabled(root))
                        throw new IllegalStateException("setPassWindowBlurEnabled rejected");
                }
                // Same material sequence as MIUI's popupview-glass helper.
                setInt(root, "setMiBackgroundBlurMode", 1);
                setInt(root, "setMiViewBlurMode", 1);
                setInt(root, "setMiViewMaterialType", 1);
                setRadii(root, SMALL, LARGE);
                setShader(root, profile(night));
                // Reuse the upstream Xiaomi RenderNode fallback's exact clipped
                // backdrop mechanism instead of a Window-wide unbounded blur.
                // Shader stays on the semantic keyboard root, not the full decor.
                if (!windowBounded) {
                    View decor = root.getRootView();
                    if (decor == null || decor == root
                            || decor.getWindowToken() != currentToken)
                        throw new IllegalStateException("no distinct IME decor for clip");
                    if (getMode(decor, "getMiBackgroundBlurMode") != 0
                            || getMode(decor, "getMiBackgroundBlurRadius") != 0
                            || getInt(decor, "mMaterialType") != 0)
                        throw new IllegalStateException("decor already owns blur/material");
                    clipDecor = decor;
                    clipNode = getField(decor, View.class, "mRenderNode");
                    if (clipNode == null) throw new IllegalStateException("decor RenderNode missing");
                    updateClip(root, shape);
                    nodeCall(clipNode, "setBackgroundBlurMode", int.class, 1);
                    nodeCall(clipNode, "setBackgroundBlurRadius", int.class, radius);
                    nodeCall(clipNode, "setBackgroundBlurScaleRatio", float.class, 0.5f);
                    clipDecor.invalidate();
                }
                restoreBlurBehind = (window.getAttributes().flags
                        & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0;
                if (restoreBlurBehind) window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                touchedWindowBlur = true;
                setWindowBlurRadius(window, radius);
                windowBoundedAtApply = windowBounded;
                windowRadius = radius;
                if (getInt(root, "mMaterialType") != 1 || getInt(root, "mGlassSmallRadius") != SMALL
                        || getInt(root, "mGlassBigRadius") != LARGE
                        || getMode(root, "getMiBackgroundBlurMode") != 1
                        || getMode(root, "getMiViewBlurMode") != 1 || !passEnabled(root)) {
                    throw new IllegalStateException("native state readback rejected");
                }
                root.invalidate();
                applied = true;
                final String accepted = "MiGlass native state accepted; mask=0x" + Integer.toHexString(mask)
                        + ", dark=" + night + ", radius=" + radius
                        + ", root=" + root.getWidth() + "x" + root.getHeight()
                        + ", windowBlur=true, clippedBackdrop=" + (clipNode != null)
                        + ", rootBackgroundAlpha=" + (root.getBackground() == null
                                ? "none" : root.getBackground().getAlpha())
                        + ", passBlur=true";
                decision = accepted + textureState(viewRoot, root);
                GboardMiGlassStatus.report(window.getContext(), decision);
                final long ticket = ++generation;
                // The SurfaceTexture may be delivered asynchronously by the compositor.
                // Recheck once after registration; never wait or block the first frame.
                root.postDelayed(() -> {
                    if (!applied || generation != ticket || target != root
                            || root.getWindowToken() != currentToken) return;
                    decision = accepted + textureState(viewRoot, root);
                    GboardMiGlassStatus.report(window.getContext(), decision);
                }, 180);
                return true;
            } catch (Throwable failure) {
                Log.w(TAG, "MiGlass unavailable; keeping upstream Frosted Glass", failure);
                release(window); // Keep failure cached for this root/token/theme.
                return refuse(window, GboardMiGlassStatus.reason(failure));
            }
        }

        private static Object nodeCall(Object node, String name, Class<?> type, Object value)
                throws ReflectiveOperationException {
            Method method = node.getClass().getDeclaredMethod(name, type);
            method.setAccessible(true);
            return method.invoke(node, value);
        }

        private void updateClip(View root, GboardFrostedGlassShape shape)
                throws ReflectiveOperationException {
            int[] keyboard = new int[2];
            int[] decor = new int[2];
            root.getLocationInWindow(keyboard);
            clipDecor.getLocationInWindow(decor);
            int x = keyboard[0] - decor[0], y = keyboard[1] - decor[1];
            Rect b = shape.bounds;
            if (b.isEmpty() || b.left < 0 || b.top < 0 || b.right > root.getWidth()
                    || b.bottom > root.getHeight() || x + b.left < 0 || y + b.top < 0
                    || x + b.right > clipDecor.getWidth() || y + b.bottom > clipDecor.getHeight())
                throw new IllegalStateException("keyboard clip outside decor");
            if (clipShape != null && clipShape.sameGeometry(shape) && clipX == x && clipY == y) return;
            Path path = shape.path(x, y);
            if (path.isEmpty() || !Boolean.TRUE.equals(nodeCall(clipNode,
                    "setMiBackgroundBlurPath", Path.class, path)))
                throw new IllegalStateException("native keyboard clip rejected");
            clipShape = shape;
            clipX = x;
            clipY = y;
            clipDecor.invalidate();
        }

        private void release(Window window) {
            ++generation;
            // Turn off the Window blur before dropping its clip.
            if (touchedWindowBlur) step(() -> setWindowBlurRadius(window, 0));
            if (restoreBlurBehind) step(() -> window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND));
            restoreBlurBehind = false;
            Object oldNode = clipNode;
            View oldDecor = clipDecor;
            if (oldNode != null) {
                step(() -> nodeCall(oldNode, "setBackgroundBlurRadius", int.class, 0));
                step(() -> nodeCall(oldNode, "setBackgroundBlurMode", int.class, 0));
                step(() -> nodeCall(oldNode, "setMiBackgroundBlurPath", Path.class, new Path()));
                step(() -> nodeCall(oldNode, "setBackgroundBlurScaleRatio", float.class, 1f));
                if (oldDecor != null) step(oldDecor::invalidate);
            }
            clipNode = null;
            clipDecor = null;
            clipShape = null;
            View old = target;
            if (old != null && touched) {
                // Xiaomi LR1/d;->y converts null to float[0] for resetting its shader.
                step(() -> setShader(old, new float[0]));
                step(() -> setRadii(old, 0, 0));
                step(() -> setInt(old, "setMiViewMaterialType", 0));
                step(() -> setInt(old, "setMiViewBlurMode", previousViewMode));
                step(() -> setInt(old, "setMiBackgroundBlurMode", previousBackgroundMode));
                if (touchedPassBlur) step(() -> setPassEnabled(old, previousPassBlur));
                if (touchedWindowType && old.getWindowToken() == token)
                    step(() -> setWindowType(old, previousWindowType));
                step(old::invalidate);
            }
            if (touched) Log.i(TAG, "MiGlass native state released");
            target = null;
            token = null;
            touched = touchedWindowType = touchedWindowBlur = touchedPassBlur = applied = false;
        }
        void clear(Window window) {
            release(window);
            attemptedRoot = null;
            attemptedToken = null;
        }
    }
}
