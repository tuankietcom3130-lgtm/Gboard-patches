/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import java.util.IdentityHashMap;
import java.util.Map;

/** The stock-color mode owns only the known Xiaomi toolbar fill and its icon tint. */
final class GboardMiGlassOemColor {
    private View bar;
    private Drawable original;
    private ColorDrawable fill;
    private int appliedColor;
    private final Map<View, ColorStateList> originalTints = new IdentityHashMap<>();
    private final Map<View, ColorStateList> ownedTints = new IdentityHashMap<>();

    boolean apply(View target, int color, View[] icons, int[][] states) {
        if (target == null || !target.isAttachedToWindow() || !target.isShown()) {
            clear();
            return false;
        }
        color |= 0xff000000;
        if (bar != target) {
            clear();
            bar = target;
        }
        Drawable current = bar.getBackground();
        if (current != fill) {
            if (current != null && !(current instanceof ColorDrawable)) {
                clear();
                return false;
            }
            original = current;
            fill = null;
        } else if (fill != null && fill.getColor() != appliedColor) {
            // Xiaomi setBackgroundColor can repaint our ColorDrawable in place.
            original = new ColorDrawable(fill.getColor());
        }
        if (fill == null) {
            fill = new ColorDrawable(color);
            bar.setBackground(fill);
        } else if (fill.getColor() != color) {
            fill.setColor(color);
        }
        appliedColor = color;
        applyIconTints(Color.luminance(color) < 0.179f, icons, states);
        return true;
    }

    /** Tint only icon backgrounds; reusable for glass without owning the bar fill. */
    void applyIconTints(boolean dark, View[] icons, int[][] states) {
        if (states != null && states.length == 2 && icons != null) {
            for (View icon : icons) {
                if (icon == null || !icon.isAttachedToWindow()) continue;
                ColorStateList now = icon.getBackgroundTintList();
                if (!ownedTints.containsKey(icon) || now != ownedTints.get(icon)) {
                    originalTints.put(icon, now);
                    ownedTints.remove(icon);
                }
                ColorStateList stock = originalTints.get(icon);
                if (stock == null) continue;
                int unpressed = stock.getColorForState(new int[]{-android.R.attr.state_pressed}, stock.getDefaultColor());
                boolean stockIsDark = Color.luminance(unpressed | 0xff000000) < 0.179f;
                if (stockIsDark != dark) {
                    if (ownedTints.remove(icon) != null) icon.setBackgroundTintList(stock);
                    continue;
                }
                int rgb = dark ? 0x00ffffff : 0x00000000;
                int[] colors = new int[states.length];
                for (int i = 0; i < states.length; i++) {
                    int old = stock.getColorForState(states[i], stock.getDefaultColor());
                    colors[i] = (old & 0xff000000) | rgb;
                }
                ColorStateList tint = new ColorStateList(states, colors);
                if (!tint.equals(now)) {
                    icon.setBackgroundTintList(tint);
                    ownedTints.put(icon, tint);
                }
            }
        }
    }

    void clearIconTints() {
        for (Map.Entry<View, ColorStateList> e : ownedTints.entrySet()) {
            try {
                View v = e.getKey();
                if (v.getBackgroundTintList() == e.getValue())
                    v.setBackgroundTintList(originalTints.get(v));
            } catch (Throwable ignored) {}
        }
        ownedTints.clear();
        originalTints.clear();
    }

    void clear() {
        clearIconTints();
        if (bar != null && fill != null && bar.getBackground() == fill) {
            try {
                if (fill.getColor() == appliedColor) bar.setBackground(original);
                // Otherwise Xiaomi has already repainted the stock color.
            } catch (Throwable ignored) {}
        }
        bar = null; original = null; fill = null;
    }
}
