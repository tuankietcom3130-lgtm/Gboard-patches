/* SPDX-License-Identifier: GPL-3.0-or-later
 * Experimental Xiaomi material backend for the upstream Frosted Glass runtime.
 * Preset words are extracted from MIUIFrequentPhrase.apk (LL2/d;, LL2/n;).
 * The upstream lifecycle, theme, navigation and ordinary blur remain in charge.
 */
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.drawable.ColorDrawable;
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
    // Preserve the Xiaomi preset at 100% strength; scale the two radii together.
    static int scaledRadius(int preset, int radiusPx) {
        return Math.max(1, Math.round(preset * Math.min(160, Math.max(1, radiusPx)) / 160f));
    }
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
    private static void step(ThrowingAction action) {
        try { action.run(); } catch (Throwable failure) { Log.w(TAG, "cleanup step failed", failure); }
    }
    private interface ThrowingAction { void run() throws Exception; }

    /** One instance per upstream Window State. No listeners or background work of its own. */
    static final class Session {
        private View target;
        private IBinder token;
        private boolean dark;
        private int localRadius;
        private int previousBackgroundMode, previousBackgroundRadius, previousViewMode, previousWindowType;
        private boolean touched, touchedWindowType, touchedPassBlur, applied;
        private boolean previousPassBlur;
        private long generation;
        private View attemptedRoot;
        private IBinder attemptedToken;
        private boolean attemptedDark;
        private String decision = "MiGlass not attempted";
        private String scope = "";
        private final GboardMiGlassCornerClip corners = new GboardMiGlassCornerClip();
        private float[] roundedRadiiDp;
        private String cornerStatus = "corners=stock";
        private final GboardMiuixGlassEdge.Shell miuixShell = new GboardMiuixGlassEdge.Shell();
        private int miuixShellStrength;
        private String miuixShellStatus = "miuixEdge=off";
        private String miuixKeysStatus = "miuixKeys=off";
        void setMiuixStrength(int value) { miuixShellStrength = Math.max(0, Math.min(100, value)); }
        void setMiuixKeysStatus(String value) { miuixKeysStatus = value; }
        private void updateMiuixEdge(View view, boolean night, boolean ownedBacking) {
            try {
                miuixShellStatus = miuixShell.apply(view, roundedRadiiDp, night, miuixShellStrength,
                        ownedBacking && view.getClass() == View.class && view.getClipToOutline()
                                && cornerStatus.startsWith("cornersDp="));
            } catch (Throwable failure) {
                step(miuixShell::clear);
                miuixShellStatus = "miuixEdge=stock";
            }
        }
        private String toolbarStatus = "toolbarInset=stock";
        private int lightTintPercent, darkTintPercent;
        private String requestedAdaptive="off", activeAdaptive="off";
        private int activeStrength=-1;
        private String adaptiveStatus="adaptive=off";
        void setAdaptiveMode(String mode) { requestedAdaptive=mode; }
        private void updateShader(View view,boolean night) throws ReflectiveOperationException {
            String mode=GboardMiGlassAdaptive.mode(Build.VERSION.SDK_INT,requestedAdaptive);
            int strength=GboardMiGlassAdaptive.strength(mode,night?darkTintPercent:lightTintPercent);
            if (activeAdaptive.equals(mode)&&activeStrength==strength) return;
            float[] stock=profile(night);
            try {
                setShader(view,GboardMiGlassAdaptive.profile(stock,night,mode,strength));
                activeAdaptive=mode;activeStrength=strength;
                adaptiveStatus="off".equals(mode)
                        ? ("off".equals(requestedAdaptive)?"adaptive=off":"adaptive=stock (unverified shader ABI)")
                        : "adaptive=native-inverse/"+mode+"; palette="+(night?"dark":"light")
                                +"; strength="+strength+"; profile-sent";
            } catch (ReflectiveOperationException failure) {
                if ("off".equals(mode)) throw failure;
                setShader(view,stock);
                activeAdaptive="off";activeStrength=0;
                adaptiveStatus="adaptive=stock (native profile rejected)";
            }
            view.invalidate();
        }
        private View tintTarget;
        private ColorDrawable tintFill;
        private String tintStatus = "contrastTint=off";
        void setContrastTints(int light, int dark) {
            lightTintPercent = Math.max(0, Math.min(100, light));
            darkTintPercent = Math.max(0, Math.min(100, dark));
        }
        boolean hasStrongDarkTint() {
            return applied && dark && tintTarget == target && tintFill != null
                    && target != null && target.getForeground() == tintFill
                    && (tintFill.getColor() >>> 24) >= 140;
        }
        private void clearTint() {
            View old = tintTarget;
            ColorDrawable fill = tintFill;
            tintTarget = null;
            tintFill = null;
            tintStatus = "contrastTint=off";
            if (old != null && fill != null && old.getForeground() == fill) {
                old.setForeground(null);
                old.invalidate();
            }
        }
        /** The synthetic backing is an empty View behind all key and OEM content.
         * Never attach a foreground to the actual keyboard root or popup. */
        private void updateTint(View backing, boolean night, boolean ownedBacking) {
            try {
                // The native shader now owns contrast. A fixed foreground would
                // conceal the response of the shared backing to its backdrop.
                if (!"off".equals(activeAdaptive)) {
                    clearTint();
                    tintStatus="contrastTint=native-tone-map";
                    return;
                }
                boolean palette=night;
                int percent=palette?darkTintPercent:lightTintPercent;
                if (!ownedBacking || backing.getClass() != View.class || percent == 0) {
                    clearTint();
                    if (!ownedBacking && percent != 0) tintStatus = "contrastTint=stock (no isolated backing)";
                    return;
                }
                if (tintTarget != backing) clearTint();
                if (backing.getForeground() != tintFill) {
                    clearTint();
                    if (backing.getForeground() != null) {
                        tintStatus = "contrastTint=stock (foreground already owned)";
                        return;
                    }
                }
                int rgb = palette ? 0x000000 : 0xa0a0a0;
                int argb = (Math.round(percent * 255f / 100f) << 24) | rgb;
                if (tintFill == null) {
                    tintTarget = backing;
                    tintFill = new ColorDrawable(argb);
                    backing.setForeground(tintFill);
                } else if (tintFill.getColor() != argb) {
                    tintFill.setColor(argb);
                    backing.invalidate();
                }
                tintStatus = "contrastTint=" + (palette ? "dark:" : "light:") + percent
                        + "%/#" + Integer.toHexString(argb);
            } catch (Throwable failure) {
                step(this::clearTint);
                tintStatus = "contrastTint=stock; " + GboardMiGlassStatus.reason(failure);
            }
        }
        void setToolbarStatus(String value) { toolbarStatus = value; }

        void setRoundedRadii(float[] radii) {
            roundedRadiiDp = radii == null ? null : radii.clone();
        }
        private void updateCorners(View view) {
            try { cornerStatus = corners.apply(view, roundedRadiiDp); }
            catch (Throwable failure) {
                step(corners::clear);
                cornerStatus = "corners=stock; " + GboardMiGlassStatus.reason(failure);
            }
        }
        private final boolean ownsWindowType;
        private final boolean publishesStatus;

        Session() { this(true, true); }
        Session(boolean ownsWindowType, boolean publishesStatus) {
            this.ownsWindowType = ownsWindowType;
            this.publishesStatus = publishesStatus;
        }
        void report(Window window) {
            if (publishesStatus) GboardMiGlassStatus.report(window.getContext(), decision());
        }

        boolean isActive() { return applied; }
        boolean isDark() { return dark; }
        boolean owns(View view) { return view != null && target == view; }
        void setScope(String value) { scope = value; }
        String decision() { return decision + (scope.isEmpty() ? "" : "; " + scope)
                + "; " + cornerStatus + "; " + toolbarStatus + "; " + tintStatus + "; " + adaptiveStatus
                + "; " + miuixShellStatus + "; " + miuixKeysStatus; }
        private boolean refuse(Window window, String reason) {
            decision = "MiGlass fallback: " + reason;
            report(window);
            return false;
        }

        boolean apply(Window window, View root, int radius, boolean rootBounded,
                boolean crossWindowBlur, boolean night, String themeSource) {
            return applyInternal(window, root, radius, rootBounded, crossWindowBlur, night, themeSource, false, false);
        }

        boolean applyBacking(Window window, View backing, int radius, boolean rootBounded,
                boolean crossWindowBlur, boolean night, String themeSource) {
            return applyInternal(window, backing, radius, rootBounded, crossWindowBlur,
                    night, themeSource, false, true);
        }

        boolean applyPopup(Window window, View root, int radius, boolean crossWindowBlur,
                boolean night, String themeSource) {
            // Caller verifies exact Xiaomi class, content identity, bounds and independent token.
            return applyInternal(window, root, radius, true, crossWindowBlur, night, themeSource, true, false);
        }

        private boolean applyInternal(Window window, View root, int radius, boolean rootBounded,
                boolean crossWindowBlur, boolean night, String themeSource, boolean oemPopup,
                boolean ownedBacking) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return refuse(window, "Android API below 31");
            if (root == null || !root.isAttachedToWindow() || root.getWidth() <= 0 || root.getHeight() <= 0) {
                clear(window);
                return refuse(window, "keyboard root not attached or not measured");
            }
            IBinder currentToken = root.getWindowToken();
            if (!rootBounded || !crossWindowBlur || currentToken == null || radius <= 0
                    || !("com.google.android.inputmethod.latin".equals(root.getContext().getPackageName())
                    || (oemPopup && "com.miui.phrase".equals(root.getContext().getPackageName())))) {
                clear(window);
                return refuse(window, "rootBounded=" + rootBounded
                        + ", crossWindowBlur=" + crossWindowBlur
                        + ", attachedToken=" + (currentToken != null) + ", radius=" + radius
                        + ", package=" + root.getContext().getPackageName());
            }
            if (applied && target == root && token == currentToken && dark == night
                    && localRadius == radius) {
                try {
                    updateShader(root,night);
                } catch (ReflectiveOperationException failure) {
                    release(window);
                    return refuse(window,GboardMiGlassStatus.reason(failure));
                }
                updateCorners(root);
                updateTint(root, night, ownedBacking);
                updateMiuixEdge(root, night, ownedBacking);
                report(window);
                return true;
            }
            if (touched || applied) clear(window);
            if (attemptedRoot == root && attemptedToken == currentToken && attemptedDark == night) {
                report(window);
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
                int backgroundRadius = getMode(root, "getMiBackgroundBlurRadius");
                int view = getMode(root, "getMiViewBlurMode");
                boolean pass = passEnabled(root);
                Object viewRoot = call(root, "getViewRootImpl", new Class<?>[0]);
                if (viewRoot == null) return refuse(window, "ViewRootImpl missing");
                int type = (Integer) getField(viewRoot, viewRoot.getClass(), "mMiBlurWinType");
                target = root;
                token = currentToken;
                dark = night;
                previousBackgroundMode = bg;
                previousBackgroundRadius = backgroundRadius;
                previousViewMode = view;
                previousWindowType = type;
                previousPassBlur = pass;
                touched = true;
                // Register the measured keyboard View with Xiaomi's cross-window
                // backdrop producer, using the ROM's normal package admission API.
                // Do not use force-enable or modify the global filter.
                if (ownsWindowType) {
                    touchedWindowType = true;
                    if (!setWindowType(root, 1)) throw new IllegalStateException("setMiBlurWinType rejected");
                } else if (type != 1) {
                    throw new IllegalStateException("primary MiGlass window type not active");
                }
                if (!pass) {
                    touchedPassBlur = true;
                    if (!setPassEnabled(root, true) || !passEnabled(root))
                        throw new IllegalStateException("setPassWindowBlurEnabled rejected");
                }
                // Same material sequence as MIUI's popupview-glass helper.
                setInt(root, "setMiBackgroundBlurMode", 1);
                setInt(root, "setMiViewBlurMode", 1);
                setInt(root, "setMiViewMaterialType", 1);
                // All blur radii belong to the measured keyboard View, never its Window.
                int small = scaledRadius(SMALL, radius);
                int large = scaledRadius(LARGE, radius);
                setInt(root, "setMiBackgroundBlurRadius", radius);
                setRadii(root, small, large);
                activeStrength=-1;
                updateShader(root,night);
                localRadius = radius;
                if (getInt(root, "mMaterialType") != 1 || getInt(root, "mGlassSmallRadius") != small
                        || getInt(root, "mGlassBigRadius") != large
                        || getMode(root, "getMiBackgroundBlurRadius") != radius
                        || getMode(root, "getMiBackgroundBlurMode") != 1
                        || getMode(root, "getMiViewBlurMode") != 1 || !passEnabled(root)) {
                    throw new IllegalStateException("native state readback rejected");
                }
                updateCorners(root);
                updateTint(root, night, ownedBacking);
                updateMiuixEdge(root, night, ownedBacking);
                root.invalidate();
                applied = true;
                final String accepted = "MiGlass native state accepted; mask=0x" + Integer.toHexString(mask)
                        + ", dark=" + night + ", themeSource=" + themeSource + ", radius=" + radius
                        + ", host=" + root.getClass().getSimpleName()
                        + " " + root.getWidth() + "x" + root.getHeight()
                        + ", glassRadii=" + small + "/" + large
                        + ", windowBlur=false, passBlur=true";
                decision = accepted + textureState(viewRoot, root);
                report(window);
                final long ticket = ++generation;
                // The SurfaceTexture may be delivered asynchronously by the compositor.
                // Recheck once after registration; never wait or block the first frame.
                root.postDelayed(() -> {
                    if (!applied || generation != ticket || target != root
                            || root.getWindowToken() != currentToken) return;
                    decision = accepted + textureState(viewRoot, root);
                    report(window);
                }, 180);
                return true;
            } catch (Throwable failure) {
                Log.w(TAG, "MiGlass unavailable; keeping upstream Frosted Glass", failure);
                release(window); // Keep failure cached for this root/token/theme.
                return refuse(window, GboardMiGlassStatus.reason(failure));
            }
        }

        private void release(Window window) {
            ++generation;
            step(miuixShell::clear);
            miuixShellStatus = "miuixEdge=off";
            step(this::clearTint);
            step(corners::clear);
            cornerStatus = "corners=stock";
            View old = target;
            if (old != null && touched) {
                // Xiaomi LR1/d;->y converts null to float[0] for resetting its shader.
                step(() -> setShader(old, new float[0]));
                step(() -> setRadii(old, 0, 0));
                step(() -> setInt(old, "setMiViewMaterialType", 0));
                step(() -> setInt(old, "setMiViewBlurMode", previousViewMode));
                step(() -> setInt(old, "setMiBackgroundBlurRadius", previousBackgroundRadius));
                step(() -> setInt(old, "setMiBackgroundBlurMode", previousBackgroundMode));
                if (touchedPassBlur) step(() -> setPassEnabled(old, previousPassBlur));
                if (touchedWindowType && old.getWindowToken() == token)
                    step(() -> setWindowType(old, previousWindowType));
                step(old::invalidate);
            }
            if (touched) Log.i(TAG, "MiGlass native state released");
            target = null;
            token = null;
            activeAdaptive="off";activeStrength=-1;adaptiveStatus="adaptive=off";
            touched = touchedWindowType = touchedPassBlur = applied = false;
        }
        void clear(Window window) {
            release(window);
            attemptedRoot = null;
            attemptedToken = null;
        }
    }
}
