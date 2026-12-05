/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.IBinder;
import android.view.View;
import android.view.Window;
import java.util.function.Consumer;

/** Historical class name retained for the OEM shared-panel geometry. No MiGlass material calls. */
final class GboardMiGlassBackend {
    static final String TAG=GboardMiGlassStatus.TAG;
    // Retain the old pure helper for existing host tests; not used by this backend.
    static int scaledRadius(int preset,int radiusPx){
        return Math.max(1,Math.round(preset*Math.min(160,Math.max(1,radiusPx))/160f));
    }
    // State queries and cleanup are API 26-safe; actual blur creation is gated below.
    static final class Session {
        private View target;
        private IBinder token;
        private Drawable original,blur;
        private GboardFrostedGlassLayerDrawable combined;
        private GradientDrawable tint;
        private GboardFrostedGlassShape shape;
        private boolean dark,active,owned,newBlur,readability=true;
        private int radius,lightTint=40,darkTint=60;
        private float[] radiiDp;
        private Consumer<Throwable> failureListener;
        private String decision="MiuixGlass not attempted",scope="",toolbar="toolbarInset=stock";
        private final GboardMiGlassCornerClip corners=new GboardMiGlassCornerClip();
        private final GboardMiuixGlassPaint rim=new GboardMiuixGlassPaint();
        Session(){}
        Session(boolean ignoredWindowType,boolean ignoredPublish){}
        void setFailureListener(Consumer<Throwable> callback){failureListener=callback;}
        void setRoundedRadii(float[] dp){radiiDp=dp==null?null:dp.clone();}
        void setContrastTints(int light,int dark){lightTint=light;darkTint=dark;}
        void setReadability(boolean value){readability=value;}
        void setToolbarStatus(String status){toolbar=status;}
        void setScope(String value){scope=value;}
        boolean isActive(){return active;}
        boolean isDark(){return dark;}
        boolean owns(View v){return target!=null&&target==v;}
        boolean ownsBackground(View v){return owns(v)&&v.getBackground()==combined;}
        Drawable themeBackground(View v){return ownsBackground(v)?original:v.getBackground();}
        boolean consumeNewBlur(){boolean v=newBlur;newBlur=false;return v;}
        boolean hasStrongDarkTint(){return active&&dark;}
        String decision(){return decision+"; "+scope+"; "+toolbar;}
        void report(Window w){GboardMiGlassStatus.report(w.getContext(),decision());}
        private boolean refuse(Window w,String why){decision="MiuixGlass fallback: "+why;report(w);return false;}
        boolean apply(Window w,View v,int px,boolean bounded,boolean cross,boolean night,String source){
            return applyInternal(w,v,px,bounded,cross,night,source,false);
        }
        boolean applyBacking(Window w,View v,int px,boolean bounded,boolean cross,boolean night,String source){
            return applyInternal(w,v,px,bounded,cross,night,source,true);
        }
        boolean applyPopup(Window w,View v,int px,boolean cross,boolean night,String source){
            // Popups retain the existing validated common-panel/stock path.
            return false;
        }
        private boolean applyInternal(Window w,View v,int px,boolean bounded,boolean cross,
                boolean night,String source,boolean backing){
            if(Build.VERSION.SDK_INT<31||v==null||!bounded||!cross||px<=0
                    ||!v.isAttachedToWindow()||v.getWindowToken()==null||!v.isShown()){
                clear(w);return refuse(w,"unavailable or unbounded blur");
            }
            try{
                Drawable stock=themeBackground(v);
                GboardFrostedGlassShape next;
                if(backing){
                    float[] r=GboardMiGlassCornerClip.pixelRadii(radiiDp,
                            v.getResources().getDisplayMetrics().density,v.getWidth(),v.getHeight());
                    next=GboardFrostedGlassShape.rounded(new Rect(0,0,v.getWidth(),v.getHeight()),r[0],r[2],r[6],r[4]);
                }else next=GboardFrostedGlassShape.resolve(v,stock);
                if(next==null){clear(w);return refuse(w,"shape unavailable");}
                boolean reuse=active&&target==v&&token==v.getWindowToken()&&owned==backing
                        &&v.getBackground()==combined;
                if(!reuse){
                    clear(w);target=v;token=v.getWindowToken();owned=backing;original=stock;
                    Object created=GboardFrostedGlassRuntime.createBackgroundBlurDrawable(v,px,next);
                    if(!(created instanceof Drawable d)){clear(w);return refuse(w,"ordinary background blur unavailable");}
                    blur=d;tint=new GradientDrawable();
                    // Android compositor pixels are not a RuntimeShader input. Approximate the
                    // PuredThinGlass material by a restrained neutral SrcOver tint only.
                    Drawable[] layers=backing||stock==null?new Drawable[]{d,tint}:new Drawable[]{stock,d,tint};
                    combined=new GboardFrostedGlassLayerDrawable(layers,d){
                        @Override public void getOutline(Outline out){
                            if(!owned&&original!=null)original.getOutline(out);
                            else if(shape!=null&&Build.VERSION.SDK_INT>=30)out.setPath(shape.path(0,0));
                            else out.setEmpty();
                        }
                    };
                    combined.setPaddingMode(LayerDrawable.PADDING_MODE_STACK);
                    combined.setBlurFailureListener(failureListener);
                    shape=next;radius=px;
                    geometry(v,next);
                    v.setBackground(combined);active=true;newBlur=true;
                    v.invalidate();v.invalidateOutline();
                }else if(radius!=px||!next.sameGeometry(shape)){
                    GboardFrostedGlassRuntime.configureBlurDrawable(blur,px,next);
                    shape=next;radius=px;geometry(v,next);v.invalidate();v.invalidateOutline();newBlur=true;
                }
                dark=night;
                if(backing)corners.apply(v,radiiDp);else corners.clear();
                int percent=Math.max(0,Math.min(100,night?darkTint:lightTint));
                // No foreign-window luma exists in this process. Keep the original
                // Gboard glyph palette readable by bounding the neutral glass veil.
                // The guard can be disabled to recover T1's maximum 35% opacity.
                int effective=readability?Math.max(night?60:55,Math.round(percent*.80f)):
                        Math.round(percent*.35f);
                int alpha=Math.round(effective*255f/100f);
                int color=(alpha<<24)|(night?0x161616:0xffffff);
                if(tint.getColor()==null||tint.getColor().getDefaultColor()!=color)tint.setColor(color);
                rim.begin();String rimHost=rim.putPanel(v,next,night);rim.finish();
                decision="MiuixGlass ordinary-blur accepted; palette="+(night?"dark":"light")
                        +"; themeSource="+source+"; rim=MiuixGlassEdge; panelRim="+rimHost+"; material=neutral-tint"
                        +"; radius="+px+"; host="+v.getWidth()+"x"+v.getHeight()
                        +"; shared="+backing+"; tintAlpha="+alpha+"; readability="+readability+"; windowBlur=false";
                report(w);return true;
            }catch(Throwable t){clear(w);return refuse(w,GboardMiGlassStatus.reason(t));}
        }
        private void geometry(View v,GboardFrostedGlassShape next){
            tint.setCornerRadii(next.pathRadii());
            int last=combined.getNumberOfLayers()-1;
            for(int i=last-1;i<=last;i++)combined.setLayerInset(i,next.bounds.left,next.bounds.top,
                    Math.max(0,v.getWidth()-next.bounds.right),Math.max(0,v.getHeight()-next.bounds.bottom));
        }
        void clear(Window w){
            rim.clear();corners.clear();
            View old=target;Drawable saved=original;Drawable installed=combined;Drawable b=blur;
            active=false;newBlur=false;
            if(old!=null&&installed!=null&&old.getBackground()==installed){
                try{old.setBackground(saved);old.invalidate();}catch(Throwable ignored){}
            }
            if(b!=null)try{b.setVisible(false,false);}catch(Throwable ignored){}
            target=null;token=null;original=null;combined=null;blur=null;tint=null;shape=null;
        }
    }
}
