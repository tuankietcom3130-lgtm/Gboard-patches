/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;
import java.util.Arrays;

/** Own the outline of the actual native material View, not the entire IME Window. */
final class GboardMiGlassCornerClip {
    private View target;
    private ViewOutlineProvider original;
    private boolean originalClip;
    private ViewOutlineProvider owned;
    private float effectiveSmoothing;
    private int outlineW,outlineH;
    private float[] configuredDp;
    private float requestedSmoothing=-1f;
    float smoothing(){return effectiveSmoothing;}

    /** RoundedKeyboard returns TL, TR, BL, BR in dp; Android paths use TL, TR, BR, BL. */
    static float[] pixelRadii(float[] dp, float density, int width, int height) {
        float[] result = new float[8];
        if (dp == null || dp.length != 4 || width <= 0 || height <= 0) return result;
        float limit = Math.min(width, height) / 2f;
        int[] order = {0, 1, 3, 2};
        for (int i = 0; i < 4; i++) {
            float px = dp[order[i]] * density;
            result[2 * i] = result[2 * i + 1] = Float.isFinite(px)
                    ? Math.max(0f, Math.min(limit, px)) : 0f;
        }
        return result;
    }

    private static boolean uniform(float[] r) {
        for (int i = 1; i < r.length; i++) if (r[i] != r[0]) return false;
        return true;
    }

    private static final class CornerOutline extends ViewOutlineProvider {
        final float[] dp;
        final Path path = new Path();

        CornerOutline(float[] radii) { dp = radii.clone(); }

        @Override public void getOutline(View view, Outline outline) {
            int w = view.getWidth(), h = view.getHeight();
            if (w <= 0 || h <= 0) { outline.setEmpty(); return; }
            float[] r = pixelRadii(dp, view.getResources().getDisplayMetrics().density, w, h);
            if (uniform(r)) {
                outline.setRoundRect(0, 0, w, h, r[0]);
            } else if (Build.VERSION.SDK_INT >= 33) {
                path.reset();
                path.addRoundRect(new RectF(0, 0, w, h), r, Path.Direction.CW);
                outline.setPath(path);
            } else {
                // Android 12 cannot reliably clip an asymmetric path outline.
                outline.setRect(0, 0, w, h);
            }
            outline.setAlpha(1f);
        }
    }

    String apply(View view,float[] radiiDp){return apply(view,radiiDp,0f);}
    String apply(View view, float[] radiiDp,float smoothing) {
        if (view == null || radiiDp == null || radiiDp.length != 4) {
            clear();
            return "corners=stock";
        }
        if (Build.VERSION.SDK_INT < 33 && !uniform(radiiDp)) {
            clear();
            return "corners=stock; asymmetric clip requires API 33";
        }
        if (target != view || view.getOutlineProvider() != owned) {
            clear();
            target = view;
            original = view.getOutlineProvider();
            originalClip = view.getClipToOutline();
        }
        int w=view.getWidth(),h=view.getHeight();
        if(owned==null||!Arrays.equals(configuredDp,radiiDp)||requestedSmoothing!=smoothing
                ||outlineW!=w||outlineH!=h){
            configuredDp=radiiDp.clone();requestedSmoothing=smoothing;outlineW=w;outlineH=h;
            effectiveSmoothing=0f;
            ViewOutlineProvider next=new CornerOutline(radiiDp);
            if(Build.VERSION.SDK_INT>=33&&smoothing>0f&&w>0&&h>0){
                float[] r=pixelRadii(radiiDp,view.getResources().getDisplayMetrics().density,w,h);
                RectF area=new RectF(0,0,w,h);
                if(GboardMiuixContinuousShape.diverges(area,r,smoothing)){
                    GboardMiuixContinuousShape.Provider candidate=new GboardMiuixContinuousShape.Provider(area,r,smoothing);
                    if(candidate.supported()){next=candidate;effectiveSmoothing=smoothing;}
                }else effectiveSmoothing=smoothing; // circles/capsules already coincide
            }
            owned=next;
            view.setOutlineProvider(owned);view.setClipToOutline(true);
            view.invalidateOutline();view.invalidate();
        }else if(!view.getClipToOutline())view.setClipToOutline(true);
        return "cornersDp=" + radiiDp[0] + "/" + radiiDp[1] + "/"
                + radiiDp[2] + "/" + radiiDp[3] + "; clipToOutline=" + view.getClipToOutline()+"; miuixSmoothing="+effectiveSmoothing;
    }

    void clear() {
        View old = target;
        ViewOutlineProvider provider = owned;
        ViewOutlineProvider saved = original;
        boolean clip = originalClip;
        target = null; owned = null; original = null; configuredDp=null; effectiveSmoothing=0f; requestedSmoothing=-1f;
        if (old != null && provider != null && old.getOutlineProvider() == provider) {
            old.setOutlineProvider(saved);
            old.setClipToOutline(clip);
            old.invalidateOutline();
            old.invalidate();
        }
    }
}
