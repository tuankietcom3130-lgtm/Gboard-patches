/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;

/** Optional single backing panel for the stock Xiaomi bottom module and docked Gboard. */
final class GboardMiGlassOemPanel {
    private static final String MANAGER = "com.miui.inputmethod.InputMethodBottomManager";
    private static final String INJECTOR = "android.inputmethodservice.InputMethodServiceInjector";
    private static final String WRAPPER = "com.miui.inputmethod.InputMethodBottomView";
    private static final int BOTTOM_ID = 0x7f0a019f;
    private FrameLayout host;
    private View panel, input, bottom;
    private View[] paint;
    private int x, y, width, height, pending;
    private View rejectedBottom;
    private Object rejectedToken;
    private boolean oldClip;
    private final Map<Drawable,Integer> alphas = new IdentityHashMap<>();
    String reason = "OEM bottom not checked";
    private String loaderSource = "not resolved";
    // Only the existing manager that passed the same-window check is observed.
    private Class<?> popupManager;

    boolean canObservePopups() { return popupManager != null; }

    private static boolean visiblePopup(Object value) {
        if (!(value instanceof PopupWindow popup)) return false;
        if (popup.isShowing()) return true;
        // Exit animations can leave the popup content attached after isShowing flips.
        View content = popup.getContentView();
        return content != null && content.isAttachedToWindow() && content.isShown();
    }

    PopupWindow currentPopup(Window window, String kind) {
        Class<?> manager = popupManager;
        if (manager == null || kind == null) return null;
        try {
            Object raw = field(manager, null, "sBottomView");
            if (!(raw instanceof View bar) || bar.getRootView() != window.getDecorView()) return null;
            Object value = field(manager, null, "clipboard".equals(kind) ? "sClipboardWindow" : "sSwitchWindow");
            return visiblePopup(value) ? (PopupWindow) value : null;
        } catch (Throwable ignored) { return null; }
    }

    private final GboardMiGlassOemColor stockColor = new GboardMiGlassOemColor();
    private final GboardMiGlassOemColor glassIcons = new GboardMiGlassOemColor();

    void clearColor() { stockColor.clear(); }

    boolean matchColor(Window w, View root, Integer color) {
        try {
            if (color == null || root == null || !root.isShown()) {
                clearColor();
                return false;
            }
            Class<?> manager = resolveManager(w, root);
            Object raw = field(manager, null, "sBottomView");
            if (!(raw instanceof View bar) || bar.getId() != BOTTOM_ID
                    || !bar.isShown() || !bar.isAttachedToWindow()
                    || bar.getWindowToken() != root.getWindowToken()
                    || root.getWidth() != bar.getWidth()
                    || (Integer) field(View.class, bar, "mMaterialType") != 0) {
                clearColor();
                return false;
            }
            int[] k = location(root), b = location(bar);
            if (k[0] != b[0] || k[1] + root.getHeight() > b[1]) {
                clearColor();
                return false;
            }
            Object left = field(manager, null, "sLeftButton");
            Object right = field(manager, null, "sRightButton");
            Object states = field(manager, null, "sBottomIconStates");
            View l = left instanceof View v && v.getRootView() == root.getRootView() ? v : null;
            View r = right instanceof View v && v.getRootView() == root.getRootView() ? v : null;
            return stockColor.apply(bar, color, new View[]{l, r}, states instanceof int[][] a ? a : null);
        } catch (Throwable failure) {
            clearColor();
            return false;
        }
    }

    /** Use the real clipboard's screen bounds, not a snapshot of the former keyboard.
     * The stock module aligns its popup asynchronously after showAtLocation. */
    View prepareClipboard(Window w, GboardMiGlassBackend.Session glass, View target, View area) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        try {
            if (!GboardMiGlassOemPopup.measured(target) || area == null || !area.isAttachedToWindow()
                    || area.getRootView() != w.getDecorView() || area.getVisibility() == View.GONE) {
                reason = "clipboard waiting for measured popup/inputArea";
                return null;
            }
            Class<?> manager = resolveManager(w, w.getDecorView());
            Object raw = field(manager, null, "sBottomView");
            if (!(raw instanceof View bar) || bar.getId() != BOTTOM_ID || !bar.isShown()
                    || !bar.isAttachedToWindow() || bar.getWindowToken() != area.getWindowToken()
                    || (Integer) field(View.class, bar, "mMaterialType") != 0) {
                reason = "clipboard waiting for stock toolbar";
                return null;
            }
            popupManager = manager;
            Object helper = field(manager, null, "sBottomViewHelper");
            Object areaObject = helper == null ? null : field(helper.getClass(), helper, "mMiuiBottomArea");
            if (!(areaObject instanceof View bottomArea)
                    || !(bar.getParent() instanceof View layout)
                    || !(layout.getParent() instanceof View wrapper)
                    || !WRAPPER.equals(wrapper.getClass().getName()) || wrapper.getParent() != bottomArea
                    || !sameBounds(bar, layout) || !sameBounds(bar, wrapper)) {
                reason = "clipboard toolbar wrappers mismatch";
                return null;
            }
            FrameLayout frame = sharedFrame(w, area, bar);
            if (frame == null || descendant(frame, area) || descendant(bar, area)) {
                reason = "clipboard no common host outside inputArea";
                return null;
            }
            View[] layers = sameBounds(bar, bottomArea)
                    ? new View[]{bar, layout, wrapper, bottomArea} : new View[]{bar, layout, wrapper};
            View opaque = opaqueAncestor(area, frame, layers);
            if (opaque == null) opaque = opaqueAncestor(bar, frame, layers);
            if (opaque != null) {
                reason = "clipboard opaque ancestor " + bounds(opaque);
                return null;
            }
            int[] t = new int[2], b = new int[2], a = new int[2], f = new int[2];
            target.getLocationOnScreen(t); bar.getLocationOnScreen(b);
            area.getLocationOnScreen(a); frame.getLocationOnScreen(f);
            int pw = target.getWidth(), ph = b[1] + bar.getHeight() - t[1];
            int px = t[0] - f[0], py = t[1] - f[1];
            int gap = b[1] - t[1] - target.getHeight();
            // Only a full-width replacement adjacent to the stock bottom strip.
            // Xiaomi may leave a small keyboard padding gap before the toolbar.
            int maxGap = Math.min(96, Math.max(2, area.getPaddingBottom() + 2));
            if (input != null) maxGap = Math.min(96, Math.max(maxGap, input.getPaddingBottom() + 2));
            // A normal Xiaomi padding is at most 32dp. Never bridge a large empty region.
            maxGap = Math.max(maxGap, Math.min(96,
                    Math.round(32f * area.getResources().getDisplayMetrics().density)));
            if (pw <= 0 || target.getHeight() <= 0 || bar.getHeight() <= 0
                    || Math.abs(t[0] - b[0]) > 2 || Math.abs(pw - bar.getWidth()) > 2
                    || t[0] < a[0] - 2 || t[0] + pw > a[0] + area.getWidth() + 2
                    || t[1] < a[1] - 2 || t[1] + target.getHeight() > a[1] + area.getHeight() + 2
                    || gap < -2 || gap > maxGap
                    || px < 0 || py < 0 || (long) px + pw > frame.getWidth()
                    || (long) py + ph > frame.getHeight()
                    || !GboardFrostedGlassRuntime.isBoundedSurface(ph,
                            area.getResources().getDisplayMetrics().heightPixels)) {
                reason = "clipboard geometry: popup=" + pw + "x" + target.getHeight()
                        + "@" + t[0] + "/" + t[1] + ", bar=" + bar.getWidth() + "x"
                        + bar.getHeight() + "@" + b[0] + "/" + b[1]
                        + ", inputArea=" + area.getWidth() + "x" + area.getHeight()
                        + "@" + a[0] + "/" + a[1] + ", host=" + frame.getWidth() + "x"
                        + frame.getHeight() + "@" + f[0] + "/" + f[1] + ", gap=" + gap;
                return null;
            }
            if (host != frame || bottom != bar || panel == null || panel.getParent() != frame) {
                clear(w, glass);
                host = frame; bottom = bar; input = area; paint = layers;
                oldClip = frame.getClipToPadding();
                panel = new View(frame.getContext());
                panel.setBackgroundColor(Color.TRANSPARENT);
                panel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                panel.setFocusable(false); panel.setClickable(false); panel.setWillNotDraw(false);
                frame.setClipToPadding(false);
                x = px; y = py; width = pw; height = ph;
                frame.addView(panel, 0, params(frame));
                frame.postInvalidateOnAnimation();
                reason = "clipboard common panel awaiting measure";
                return null;
            }
            paint = layers;
            if (x != px || y != py || width != pw || height != ph) {
                // Same attached backing View, same material and token. Layout updates
                // its RenderNode bounds without unregistering the PassBlur texture.
                x = px; y = py; width = pw; height = ph;
                panel.setLayoutParams(params(frame));
                frame.postInvalidateOnAnimation();
                reason = "clipboard common panel awaiting relayout";
                return null;
            }
            int[] p = new int[2]; panel.getLocationOnScreen(p);
            if (!panel.isAttachedToWindow() || !panel.isShown()
                    || panel.getWindowToken() != area.getWindowToken()
                    || frame.indexOfChild(panel) != 0 || p[0] != t[0] || p[1] != t[1]
                    || panel.getWidth() != pw || panel.getHeight() != ph) {
                frame.postInvalidateOnAnimation();
                reason = "clipboard common panel awaiting exact measure";
                return null;
            }
            reason = "clipboard common panel " + pw + "x" + ph + ", bottom="
                    + bar.getHeight() + ", gap=" + gap + ", loader=" + loaderSource;
            return panel;
        } catch (Throwable t) {
            reason = "clipboard common panel: " + GboardMiGlassStatus.reason(t);
            return null;
        }
    }

    String openPopup(Window window) {
        Class<?> manager = popupManager;
        try {
            if (manager == null) {
                manager = resolveManager(window, window.getDecorView());
                popupManager = manager;
            }
            Object raw = field(manager, null, "sBottomView");
            if (!(raw instanceof View bar) || bar.getRootView() != window.getDecorView()) return null;
            if (visiblePopup(field(manager, null, "sClipboardWindow"))) return "clipboard";
            if (visiblePopup(field(manager, null, "sSwitchWindow"))) return "switch";
        } catch (Throwable ignored) { /* Nonmatching OEM versions retain their existing path. */ }
        return null;
    }

    /** Use the loader recorded by Xiaomi at addMiuiBottomView, not the keyboard theme context.
     * Fallback can use the defining loader of a verified, visible OEM wrapper in the live IME.
     * Never create a new class loader or load a second copy of the module. */
    private Class<?> resolveManager(Window window, View root) throws ReflectiveOperationException {
        loaderSource = "injector";
        Throwable injectorFailure;
        try {
            Class<?> injector = Class.forName(INJECTOR, false,
                    android.inputmethodservice.InputMethodService.class.getClassLoader());
            Object loader = field(injector, null, "sClassLoader");
            if (!(loader instanceof ClassLoader module))
                throw new ClassNotFoundException("Xiaomi module loader not yet initialized");
            Class<?> manager = Class.forName(MANAGER, false, module);
            Object raw = field(manager, null, "sBottomView");
            if (raw instanceof View bar && bar.getRootView() == root.getRootView())
                return manager;
            throw new ClassNotFoundException("injector bottom belongs to another or unfinished window");
        } catch (Throwable failure) {
            injectorFailure = failure;
        }

        loaderSource = "live-wrapper";
        ArrayList<View> matches = new ArrayList<>();
        collectWrappers(window.getDecorView(), root.getWindowToken(), matches);
        if (matches.size() == 1) {
            View wrapper = matches.get(0);
            Class<?> manager = Class.forName(MANAGER, false, wrapper.getClass().getClassLoader());
            Object raw = field(manager, null, "sBottomView");
            if (raw instanceof View bar && bar.getId() == BOTTOM_ID
                    && descendant(bar, wrapper) && bar.getRootView() == root.getRootView())
                return manager;
            throw new ClassNotFoundException("live-wrapper manager bottom mismatch");
        }
        throw new ClassNotFoundException("injector=" + GboardMiGlassStatus.reason(injectorFailure)
                + ", visible wrappers=" + matches.size());
    }

    private static void collectWrappers(View v, Object token, ArrayList<View> matches) {
        if (v == null || v.getVisibility() != View.VISIBLE || matches.size() > 1) return;
        if (WRAPPER.equals(v.getClass().getName()) && v.isAttachedToWindow()
                && v.getWindowToken() == token && token != null) {
            View candidate = v.findViewById(BOTTOM_ID);
            if (candidate != null && candidate.isShown()) matches.add(v);
            return;
        }
        if (v instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                collectWrappers(group.getChildAt(i), token, matches);
    }

    private static String bounds(View v) {
        if (v == null) return "null";
        int[] xy = location(v);
        return v.getClass().getSimpleName() + "#" + Integer.toHexString(v.getId()) + ":"
                + v.getWidth() + "x" + v.getHeight() + "@" + xy[0] + "/" + xy[1];
    }

    /** The nearest common FrameLayout is an alternative to the standard content host.
     * The same exact region, transparent path and bounded checks still apply. */
    private static FrameLayout sharedFrame(Window window, View root, View bar) {
        View content = window.findViewById(android.R.id.content);
        if (content instanceof FrameLayout frame && frame != root && frame != bar
                && descendant(root, frame) && descendant(bar, frame)) return frame;
        for (View v = root.getParent() instanceof View p ? p : null; v != null;
                v = v.getParent() instanceof View p ? p : null) {
            if (v instanceof FrameLayout frame && frame != bar && descendant(bar, frame)
                    && descendant(frame, window.getDecorView())) return frame;
        }
        return null;
    }

    View input() { return input; }
    View panel() { return panel; }
    boolean pending() { return panel != null; }

    private static Object field(Class<?> owner, Object instance, String name) throws ReflectiveOperationException {
        Field f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(instance);
    }
    private static boolean descendant(View child, View parent) {
        for (View v = child; v != null; v = v.getParent() instanceof View p ? p : null)
            if (v == parent) return true;
        return false;
    }
    private static int[] location(View v) {
        int[] xy = new int[2];
        v.getLocationInWindow(xy);
        return xy;
    }
    private static boolean sameBounds(View a, View b) {
        int[] aa = location(a), bb = location(b);
        return a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight()
                && aa[0] == bb[0] && aa[1] == bb[1];
    }
    static boolean adjacent(int keyboardBottom, int inputBottom, int toolbarTop) {
        return keyboardBottom <= toolbarTop && Math.abs((long) inputBottom - toolbarTop) <= 2;
    }
    private static View opaqueAncestor(View child, View stop, View[] permitted) {
        for (View v = child.getParent() instanceof View p ? p : null; v != null && v != stop;
                v = v.getParent() instanceof View p ? p : null) {
            boolean allowed = false;
            for (View a : permitted) if (a == v) { allowed = true; break; }
            Drawable d = v.getBackground();
            if (!allowed && d != null && d.getAlpha() != 0
                    && !(d instanceof ColorDrawable c && Color.alpha(c.getColor()) == 0)) return v;
        }
        return null;
    }
    private View fail(Window w, GboardMiGlassBackend.Session glass, String why) {
        clear(w, glass);
        reason = "OEM stock: " + why + "; loader=" + loaderSource;
        return null;
    }

    View prepare(Window w, GboardMiGlassBackend.Session glass, View root, View inputView) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return fail(w, glass, "Android API below 31");
        }
        try {
            if (inputView == null || !root.isShown())
                return fail(w, glass, "docked InputView unavailable");
            Class<?> manager = resolveManager(w, root);
            Object raw = field(manager, null, "sBottomView");
            if (!(raw instanceof View bar) || bar.getId() != BOTTOM_ID || !bar.isShown()
                    || !bar.isAttachedToWindow() || bar.getWindowToken() != root.getWindowToken())
                return fail(w, glass, "bottom not visible in IME");
            popupManager = manager;
            if (bar == rejectedBottom && bar.getWindowToken() == rejectedToken)
                return fail(w, glass, "panel rejected for this attachment");
            // Do not compete with a separately installed BottomMiGlass V1/V2.
            int type = (Integer) field(View.class, bar, "mMaterialType");
            if (type != 0) return fail(w, glass, "separate bottom material active; restore original Frequently");
            Object helper = field(manager, null, "sBottomViewHelper");
            if (helper == null) return fail(w, glass, "bottom helper missing");
            Object areaObject = field(helper.getClass(), helper, "mMiuiBottomArea");
            if (!(areaObject instanceof View area)
                    || !(bar.getParent() instanceof View layout)
                    || !(layout.getParent() instanceof View wrapper)
                    || !WRAPPER.equals(wrapper.getClass().getName()) || wrapper.getParent() != area
                    || !sameBounds(bar, layout) || !sameBounds(bar, wrapper))
                return fail(w, glass, "bottom wrapper geometry mismatch");
            FrameLayout frame = sharedFrame(w, root, bar);
            if (frame == null)
                return fail(w, glass, "no shared FrameLayout; keyboard=" + bounds(root)
                        + ", toolbar=" + bounds(bar) + ", area=" + bounds(area));
            View[] layers = sameBounds(bar, area)
                    ? new View[]{bar, layout, wrapper, area} : new View[]{bar, layout, wrapper};
            View opaque = opaqueAncestor(root, frame, layers);
            if (opaque == null) opaque = opaqueAncestor(bar, frame, layers);
            if (opaque != null)
                return fail(w, glass, "opaque ancestor " + bounds(opaque));
            int[] k = location(root), b = location(bar), in = location(inputView), h = location(frame);
            int pw = root.getWidth(), ph = b[1] + bar.getHeight() - k[1];
            int px = k[0] - h[0], py = k[1] - h[1];
            if (pw <= 0 || bar.getHeight() <= 0 || k[0] != b[0] || pw != bar.getWidth()
                    || !adjacent(k[1] + root.getHeight(), in[1] + inputView.getHeight(), b[1])
                    || b[1] - k[1] - root.getHeight() > inputView.getPaddingBottom() + 2
                    || px < 0 || py < 0 || (long) px + pw > frame.getWidth()
                    || (long) py + ph > frame.getHeight()
                    || !GboardFrostedGlassRuntime.isBoundedSurface(ph,
                            root.getResources().getDisplayMetrics().heightPixels))
                return fail(w, glass, "nonadjacent or unbounded geometry; keyboard=" + bounds(root)
                        + ", input=" + bounds(inputView) + ", toolbar=" + bounds(bar)
                        + ", host=" + bounds(frame) + ", padding=" + inputView.getPaddingBottom());
            if (host != frame || bottom != bar || panel == null
                    || panel.getParent() != frame) {
                clear(w, glass);
                host = frame; bottom = bar; input = inputView; paint = layers;
                oldClip = frame.getClipToPadding();
                panel = new View(frame.getContext());
                panel.setBackgroundColor(Color.TRANSPARENT);
                panel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                panel.setFocusable(false); panel.setClickable(false);
                panel.setWillNotDraw(false);
                frame.setClipToPadding(false);
                x = px; y = py; width = pw; height = ph;
                frame.addView(panel, 0, params(frame));
                frame.postInvalidateOnAnimation();
                reason = "OEM panel awaiting measure";
                return null;
            }
            input = inputView;
            paint = layers;
            if (x != px || y != py || width != pw || height != ph) {
                x = px; y = py; width = pw; height = ph; pending = 0;
                panel.setLayoutParams(params(frame));
                frame.postInvalidateOnAnimation();
                reason = "OEM panel awaiting relayout";
                return null;
            }
            int[] p = location(panel);
            if (!panel.isAttachedToWindow() || panel.getWindowToken() != root.getWindowToken()
                    || frame.indexOfChild(panel) != 0 || p[0] != k[0] || p[1] != k[1]
                    || panel.getWidth() != pw || panel.getHeight() != ph) {
                if (++pending > 12) { reject(w, glass, "measured bounds mismatch"); return null; }
                frame.postInvalidateOnAnimation();
                reason = "OEM panel pending exact bounds";
                return null;
            }
            pending = 0;
            reason = "OEM single panel " + pw + "x" + ph + ", bottom=" + bar.getHeight()
                    + ", loader=" + loaderSource;
            return panel;
        } catch (Throwable t) {
            return fail(w, glass, GboardMiGlassStatus.reason(t));
        }
    }
    private FrameLayout.LayoutParams params(FrameLayout frame) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(width, height, Gravity.TOP | Gravity.LEFT);
        p.leftMargin = x - frame.getPaddingLeft();
        p.topMargin = y - frame.getPaddingTop();
        return p;
    }
    void hideStock(GboardMiGlassBackend.Session glass) {
        if (paint == null) return;
        // Only correct the two verified stock icons when dark tint is strong.
        // Keep gesture handling, alpha state and the toolbar fill ownership intact.
        if (glass.isActive() && bottom != null && popupManager != null) {
            try {
                Object left = field(popupManager, null, "sLeftButton");
                Object right = field(popupManager, null, "sRightButton");
                Object states = field(popupManager, null, "sBottomIconStates");
                View l = left instanceof View v && descendant(v, bottom) ? v : null;
                View r = right instanceof View v && descendant(v, bottom) ? v : null;
                glassIcons.applyIconTints(glass.isDark(), new View[]{l, r},
                        states instanceof int[][] a ? a : null);
            } catch (Throwable ignored) { glassIcons.clearIconTints(); }
        } else glassIcons.clearIconTints();
        for (View v : paint) {
            Drawable d = v.getBackground();
            if (d == null) continue;
            d.mutate();
            int alpha = d.getAlpha();
            if (!alphas.containsKey(d) || alpha != 0) alphas.put(d, alpha);
            if (alpha != 0) { d.setAlpha(0); v.invalidate(); }
        }
    }
    void reject(Window w, GboardMiGlassBackend.Session glass, String why) {
        rejectedBottom = bottom;
        rejectedToken = bottom == null ? null : bottom.getWindowToken();
        fail(w, glass, why);
    }
    private void restorePaint() {
        glassIcons.clearIconTints();
        for (Map.Entry<Drawable,Integer> e : alphas.entrySet())
            try { e.getKey().setAlpha(e.getValue()); } catch (Throwable ignored) {}
        alphas.clear();
    }

    void clear(Window w, GboardMiGlassBackend.Session glass) {
        restorePaint();
        if (glass.owns(panel)) glass.clear(w);
        FrameLayout f = host;
        View p = panel;
        boolean clip = oldClip;
        host = null; panel = null; bottom = null; input = null; paint = null; pending = 0;
        if (f != null) {
            try { if (p != null && p.getParent() == f) f.removeView(p); } catch (Throwable ignored) {}
            try { f.setClipToPadding(clip); f.invalidate(); } catch (Throwable ignored) {}
        }
    }
}
