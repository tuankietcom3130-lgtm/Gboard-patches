/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.view.View;
import android.view.ViewGroup;

/** Inset the contents of the measured keyboard toolbar, not the glass or the key grid. */
final class GboardMiGlassToolbarInset {
    private static final String HEADER = ".keyboard-header-area";
    private ViewGroup owned;
    private boolean relative;
    private int stockStart, stockEnd, writtenStart, writtenEnd;
    private final int[] rootLocation = new int[2];
    private final int[] headerLocation = new int[2];

    private int start(View v) { return relative ? v.getPaddingStart() : v.getPaddingLeft(); }
    private int end(View v) { return relative ? v.getPaddingEnd() : v.getPaddingRight(); }

    private void write(View v, int start, int end) {
        if (this.start(v) == start && this.end(v) == end) return;
        if (relative) v.setPaddingRelative(start, v.getPaddingTop(), end, v.getPaddingBottom());
        else v.setPadding(start, v.getPaddingTop(), end, v.getPaddingBottom());
    }

    private ViewGroup find(View v, View root, float density) {
        if (!v.isShown() || !v.isAttachedToWindow()) return null;
        if (HEADER.equals(v.getTag()) && v instanceof ViewGroup group && group.getChildCount() > 0
                && v.getWindowToken() == root.getWindowToken() && v.getHeight() > 0
                && v.getHeight() <= Math.round(112f * density)
                && v.getWidth() > 0) {
            v.getLocationInWindow(headerLocation);
            int left = headerLocation[0] - rootLocation[0];
            int right = root.getWidth() - left - v.getWidth();
            int top = headerLocation[1] - rootLocation[1];
            // Only the outer, full-width header at the upper edge. Never change
            // a candidate cell, a nested individual icon, or the body of the IME.
            if (left >= 0 && right >= 0 && left <= Math.round(12f * density)
                    && right <= Math.round(12f * density) && top >= 0
                    && top <= Math.round(16f * density)
                    && top + v.getHeight() <= root.getHeight()) return group;
        }
        if (v instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                ViewGroup match = find(group.getChildAt(i), root, density);
                if (match != null) return match;
            }
        return null;
    }

    String apply(View root, float[] radiiDp) {
        if (root == null || radiiDp == null || radiiDp.length != 4
                || !root.isShown() || !root.isAttachedToWindow() || root.getWidth() <= 0) {
            clear();
            return "toolbarInset=stock";
        }
        float top = Math.max(radiiDp[0], radiiDp[1]);
        if (!Float.isFinite(top) || top <= 0f) {
            clear();
            return "toolbarInset=stock";
        }
        float density = root.getResources().getDisplayMetrics().density;
        root.getLocationInWindow(rootLocation);
        ViewGroup header = find(root, root, density);
        if (header == null) {
            clear();
            return "toolbarInset=stock (header not measured)";
        }
        if (owned != header || relative != header.isPaddingRelative()) {
            clear();
            owned = header;
            relative = header.isPaddingRelative();
            stockStart = writtenStart = start(header);
            stockEnd = writtenEnd = end(header);
        } else {
            // Gboard may update stock padding when switching toolbar modes. Treat
            // only externally changed sides as a new baseline, never accumulate.
            if (start(header) != writtenStart) stockStart = start(header);
            if (end(header) != writtenEnd) stockEnd = end(header);
        }
        int extra = Math.round(Math.max(8f, Math.min(18f, top * .45f)) * density);
        int cap = Math.max(0, header.getWidth() / 10);
        int nextStart = Math.max(stockStart, Math.min(cap, stockStart + extra));
        int nextEnd = Math.max(stockEnd, Math.min(cap, stockEnd + extra));
        writtenStart = nextStart;
        writtenEnd = nextEnd;
        write(header, nextStart, nextEnd);
        return "toolbarInset=" + (nextStart - stockStart) + "/" + (nextEnd - stockEnd)
                + "px; header=" + header.getClass().getSimpleName();
    }

    void clear() {
        ViewGroup header = owned;
        owned = null;
        if (header == null || relative != header.isPaddingRelative()) return;
        int s = start(header), e = end(header);
        write(header, s == writtenStart ? stockStart : s, e == writtenEnd ? stockEnd : e);
    }
}
