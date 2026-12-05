/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import java.lang.reflect.Method;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.PopupWindow;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.lang.reflect.Field;

/** Paint only the two known Xiaomi popup backgrounds; never touch clipboard rows or text. */
final class GboardMiGlassOemPopup {
    private static final String CLIPBOARD = "com.miui.inputmethod.InputMethodClipboardPhrasePopupView";
    private static final String SWITCH = "com.miui.inputmethod.InputMethodSwitchPopupView";
    private static final String SMOOTH = "miuix.smooth.SmoothFrameLayout2";
    private static final int CLIPBOARD_ID = 0x7f0a01a1;
    private static final int SWITCH_ID = 0x7f0a02c6;
    private View hiddenInputArea;
    private float savedInputAlpha;
    private long hiddenAt;
    private long revealAt;
    private final Map<Drawable,Integer> appliedAlphas = new IdentityHashMap<>();
    private static final long REVEAL_MS = 80L;
    private final Map<Drawable,Integer> alphas = new IdentityHashMap<>();
    private View target;
    private PopupWindow owner;
    private boolean shared;
    String reason = "popup stock";

    static View target(PopupWindow popup, String kind) {
        if (popup == null) return null;
        try {
            View content = popup.getContentView();
            if (content == null) return null;
            if ("clipboard".equals(kind) && CLIPBOARD.equals(popup.getClass().getName())) {
                View panel = content.findViewById(CLIPBOARD_ID);
                Field f = popup.getClass().getDeclaredField("insideView");
                f.setAccessible(true);
                return panel != null && f.get(popup) == panel ? panel : null;
            }
            if ("switch".equals(kind) && SWITCH.equals(popup.getClass().getName())) {
                View frame = content.findViewById(SWITCH_ID);
                if (frame != null && frame.getParent() instanceof View wrapper
                        && SMOOTH.equals(wrapper.getClass().getName())) return wrapper;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** Use the stock Xiaomi helper from the actual clipboard instance. */
    static View inputArea(PopupWindow popup, Window ime) {
        if (popup == null || !CLIPBOARD.equals(popup.getClass().getName())) return null;
        try {
            Method method = popup.getClass().getDeclaredMethod("findImeInputArea");
            method.setAccessible(true);
            Object value = method.invoke(popup);
            return value instanceof View v && v.getId() == 0x0102001e
                    && v.getRootView() == ime.getDecorView() ? v : null;
        } catch (Throwable ignored) { return null; }
    }

    static boolean measured(View view) {
        return view != null && view.isAttachedToWindow() && view.isShown()
                && view.getWidth() > 0 && view.getHeight() > 0;
    }

    private static boolean opaque(Drawable d) {
        return d != null && d.getAlpha() != 0 && d.getOpacity() != PixelFormat.TRANSPARENT;
    }

    private static boolean sameBounds(View a, View b) {
        int[] x = new int[2], y = new int[2];
        a.getLocationOnScreen(x); b.getLocationOnScreen(y);
        return Math.abs(x[0] - y[0]) <= 2 && Math.abs(x[1] - y[1]) <= 2
                && Math.abs(a.getWidth() - b.getWidth()) <= 2
                && Math.abs(a.getHeight() - b.getHeight()) <= 2;
    }

    boolean apply(Window ime, PopupWindow popup, String kind, View view, boolean share,
            int radius, boolean dark, String source, boolean cross) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false;
        try {
            if (!measured(view) || target(popup, kind) != view
                    || view.getRootView() == ime.getDecorView()
                    || view.getWindowToken() == null
                    || view.getWindowToken() == ime.getDecorView().getWindowToken())
                return fail(ime, "popup not measured in independent window");
            if (owner != popup || target != view || shared != share) {
                clear(ime);
                owner = popup; target = view; shared = share;
            }
            if ("switch".equals(kind) && !share) {
                // Never put a rectangular native material on top of the live keys.
                // Keep the OEM rounded drawable/outline, with a nearly opaque fill.
                View inner = view.findViewById(SWITCH_ID);
                Drawable bg = inner == null ? null : inner.getBackground();
                if (bg != null) {
                    android.graphics.Outline outline = new android.graphics.Outline();
                    bg.getOutline(outline);
                    if (outline.canClip() && outline.getRadius() > 0f && bg.getAlpha() > 235) {
                        bg.mutate();
                        alphas.putIfAbsent(bg, bg.getAlpha());
                        bg.setAlpha(235);
                        inner.invalidate();
                    }
                }
                reason = "popup=switch-rounded-stock-tint; no second blur";
                return true;
            }
            if (!share || !"clipboard".equals(kind) || !cross
                    || !GboardFrostedGlassRuntime.isBoundedSurface(view.getHeight(),
                            view.getResources().getDisplayMetrics().heightPixels))
                return fail(ime, "clipboard has no validated common backing");
            if (view.getRootView().getLayoutParams() instanceof WindowManager.LayoutParams lp
                    && !PixelFormat.formatHasAlpha(lp.format))
                return fail(ime, "popup surface format lacks alpha");
            ArrayList<Drawable> backgrounds = new ArrayList<>();
            for (View v = view; v != null; v = v.getParent() instanceof View p ? p : null) {
                Drawable bg = v.getBackground();
                if (opaque(bg) && v != view && !sameBounds(v, view))
                    return fail(ime, "opaque popup wrapper outside measured target");
                if (bg != null && sameBounds(v, view)) backgrounds.add(bg);
                if (v == view.getRootView()) break;
            }
            Drawable outer = popup.getBackground();
            if (opaque(outer) && !backgrounds.contains(outer))
                return fail(ime, "unmatched opaque PopupWindow background");
            View input = inputArea(popup, ime);
            if (input == null || !input.isAttachedToWindow()
                    || input.getRootView() != ime.getDecorView()
                    || input.getVisibility() == View.GONE)
                return fail(ime, "IME input area unavailable");
            // Do not change visibility/layout: Xiaomi's own dismiss path owns that.
            // Alpha removes live key pixels while preserving the measured common host.
            if (hiddenInputArea != null && hiddenInputArea != input)
                return fail(ime, "clipboard inputArea changed");
            if (input.isShown() && input.getAlpha() != 0f) {
                savedInputAlpha = input.getAlpha();
                hiddenInputArea = input;
                input.setAlpha(0f);
                hiddenAt = SystemClock.uptimeMillis();
                ime.getDecorView().postInvalidateOnAnimation();
            }
            if (hiddenInputArea != null && SystemClock.uptimeMillis() - hiddenAt < 48L) {
                reason = "popup=clipboard waiting for key pixels to clear";
                ime.getDecorView().postInvalidateOnAnimation();
                return true;
            }
            if (input.isShown() && input.getAlpha() != 0f)
                return fail(ime, "keyboard pixels still visible");
            // The keyboard pixels are already suppressed and a bounded common
            // backing has been accepted. Ease only the stock fill, not popup
            // position, text, rows, icon alpha or the Window.
            long now = SystemClock.uptimeMillis();
            if (revealAt == 0L) revealAt = now;
            float fraction = Math.min(1f, (now - revealAt) / (float) REVEAL_MS);
            float remain = (1f - fraction) * (1f - fraction);
            boolean changed = false;
            for (Drawable bg : backgrounds) {
                bg.mutate();
                int alpha = bg.getAlpha();
                Integer written = appliedAlphas.get(bg);
                if (written == null || alpha != written) alphas.put(bg, alpha);
                int next = Math.round(alphas.get(bg) * remain);
                if (alpha != next) { bg.setAlpha(next); changed = true; }
                appliedAlphas.put(bg, next);
            }
            if (changed) view.invalidate();
            if (fraction < 1f) {
                ime.getDecorView().postInvalidateOnAnimation();
                reason = "popup=clipboard-revealing-shared-panel; keysHidden=true";
            } else reason = "popup=clipboard-shared-transparent; keysHidden=true; no second blur";
            return true;
        } catch (Throwable t) {
            return fail(ime, GboardMiGlassStatus.reason(t));
        }
    }

    private boolean fail(Window ime, String why) {
        clear(ime);
        reason = "popup=stock; " + why;
        return false;
    }

    void clear(Window ime) {
        for (Map.Entry<Drawable,Integer> e : alphas.entrySet())
            try { e.getKey().setAlpha(e.getValue()); } catch (Throwable ignored) {}
        alphas.clear();
        View hidden = hiddenInputArea;
        hiddenInputArea = null;
        if (hidden != null && hidden.getAlpha() == 0f) {
            try { hidden.setAlpha(savedInputAlpha); } catch (Throwable ignored) {}
        }
        hiddenAt = 0L;
        revealAt = 0L;
        appliedAlphas.clear();
        if (target != null) target.invalidate();
        target = null; owner = null; shared = false;
    }
}
