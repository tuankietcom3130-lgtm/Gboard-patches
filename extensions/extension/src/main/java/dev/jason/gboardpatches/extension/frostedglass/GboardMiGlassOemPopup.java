/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Build;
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
    private final GboardMiGlassBackend.Session glass = new GboardMiGlassBackend.Session(true, false);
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
                    || view.getWindowToken() == ime.getDecorView().getWindowToken()
                    || !GboardFrostedGlassRuntime.isBoundedSurface(view.getHeight(),
                            view.getResources().getDisplayMetrics().heightPixels)
                    || !cross) return fail(ime, "popup is not an independent measured bounded window");
            if (view.getRootView().getLayoutParams() instanceof WindowManager.LayoutParams lp
                    && !PixelFormat.formatHasAlpha(lp.format))
                return fail(ime, "popup surface format lacks alpha: " + lp.format);
            ArrayList<Drawable> backgrounds = new ArrayList<>();
            for (View v = view; v != null; v = v.getParent() instanceof View p ? p : null) {
                Drawable bg = v.getBackground();
                if (opaque(bg) && v != view && !sameBounds(v, view))
                    return fail(ime, "opaque popup wrapper outside measured target");
                if (bg != null && sameBounds(v, view)) backgrounds.add(bg);
                if (v == view.getRootView()) break;
            }
            if ("switch".equals(kind)) {
                View inner = view.findViewById(SWITCH_ID);
                if (inner == null) return fail(ime, "switch content missing");
                if (inner.getBackground() != null) backgrounds.add(inner.getBackground());
            }
            Drawable outer = popup.getBackground();
            if (opaque(outer) && !backgrounds.contains(outer))
                return fail(ime, "unmatched opaque PopupWindow background");
            if (owner != popup || target != view || shared != share) {
                clear(ime);
                owner = popup; target = view; shared = share;
            }
            if (!share && !glass.applyPopup(ime, view, radius, cross, dark, source))
                return fail(ime, glass.decision());
            // Only after successful backing ownership/material setup, expose it.
            for (Drawable d : backgrounds) {
                d.mutate();
                int alpha = d.getAlpha();
                if (!alphas.containsKey(d) || alpha != 0) alphas.put(d, alpha);
                if (alpha != 0) d.setAlpha(0);
            }
            view.invalidate();
            reason = share ? "popup=clipboard-shared-transparent"
                    : "popup=" + kind + "-local-glass; " + glass.decision();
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
        glass.clear(ime);
        if (target != null) target.invalidate();
        target = null; owner = null; shared = false;
    }
}
