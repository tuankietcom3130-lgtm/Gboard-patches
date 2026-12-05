/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import java.lang.reflect.Method;

/** Permission-gated median luma only. No capture fallback, pixel buffers or persistence. */
final class GboardMiGlassAdaptive {
    private static final String PERMISSION="android.permission.READ_FRAME_BUFFER";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Rect bounds=new Rect();
    private Object listener,layer;
    private View root;
    private long generation;
    private boolean denied,sampled,dark,pending,pendingDark,paletteDark;
    private int tint=-1,pendingTint=-1,baseTint;
    private String mode="off",status="adaptive=off";
    private Runnable changed;
    private final Runnable settle=()->{
        pending=false;
        if(listener==null)return;
        boolean diff=!sampled||dark!=pendingDark||tint!=pendingTint;
        sampled=true;dark=pendingDark;tint=pendingTint;
        status="adaptive="+mode+"; sample="+(dark?"dark":"light");
        if(diff&&changed!=null)changed.run();
    };
    static boolean allowed(Context c){
        return c!=null&&c.checkSelfPermission(PERMISSION)==PackageManager.PERMISSION_GRANTED;
    }
    boolean hasSample(){return sampled;}
    boolean dark(){return dark;}
    int tintPercent(){return tint;}
    String status(){return status;}
    void update(Window w,View view,String nextMode,boolean palette,int base,Runnable cb){
        if(!nextMode.equals(mode)||palette!=paletteDark||base!=baseTint){
            clear();denied=false;mode=nextMode;paletteDark=palette;baseTint=base;
        }
        changed=cb;
        if("off".equals(mode)){clear();return;}
        if(!allowed(view.getContext())){
            clear();status="adaptive=theme fallback (READ_FRAME_BUFFER unavailable)";return;
        }
        if(denied)return;
        if((w.getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0
            ||!view.isAttachedToWindow()||!view.isShown()||view.getDisplay()==null
            ||view.getDisplay().getDisplayId()!=0||view.getWidth()<=0||view.getHeight()<=0){
            clear();status="adaptive=theme fallback (surface excluded)";return;
        }
        try{
            int[] xy=new int[2];view.getLocationOnScreen(xy);
            Rect area=new Rect(xy[0],xy[1],xy[0]+view.getWidth(),xy[1]+view.getHeight());
            android.graphics.Point size=new android.graphics.Point();view.getDisplay().getRealSize(size);
            if(!area.intersect(0,0,size.x,size.y)||area.isEmpty()){clear();return;}
            Method vr=View.class.getDeclaredMethod("getViewRootImpl");vr.setAccessible(true);
            Object impl=vr.invoke(view);
            if(impl==null){clear();status="adaptive=waiting for stop layer";return;}
            Object stop=impl.getClass().getMethod("getSurfaceControl").invoke(impl);
            if(stop==null||!Boolean.TRUE.equals(stop.getClass().getMethod("isValid").invoke(stop))){
                clear();status="adaptive=waiting for stop layer";return;
            }
            if(listener!=null&&root==view&&layer==stop&&bounds.equals(area))return;
            pause();sampled=false;tint=-1;root=view;layer=stop;bounds.set(area);
            long id=++generation;
            listener=new GboardMiGlassSamplingCallback(view.getContext().getMainExecutor(),value->{
                if(generation==id&&listener!=null)onSample(value);
            });
            Class<?> type=Class.forName("android.view.CompositionSamplingListener");
            Class<?> surface=Class.forName("android.view.SurfaceControl");
            type.getMethod("register",type,int.class,surface,Rect.class)
                .invoke(null,listener,0,stop,area);
            status="adaptive=waiting for luma";
        }catch(Throwable fail){
            clear();denied=true;status="adaptive=theme fallback (sampling API unavailable)";
        }
    }
    private void onSample(float luma){
        if(!Float.isFinite(luma)||luma<0f||luma>1f)return;
        boolean next=sampled?(dark?luma<=.58f:luma<.42f):luma<.5f;
        int alpha=-1;
        if("advanced".equals(mode)){
            float risk=paletteDark?luma:1f-luma;
            int raw=Math.round(baseTint*(.55f+.9f*risk));
            alpha=Math.max(0,Math.min(100,Math.round(raw/5f)*5));
        }
        if(sampled&&next==dark&&alpha==tint){pending=false;main.removeCallbacks(settle);return;}
        if(!pending||pendingDark!=next||pendingTint!=alpha){
            pending=true;pendingDark=next;pendingTint=alpha;
            main.removeCallbacks(settle);main.postDelayed(settle,200L);
        }
    }
    void pause(){
        ++generation;main.removeCallbacks(settle);pending=false;
        Object old=listener;listener=null;root=null;layer=null;bounds.setEmpty();
        if(old!=null)try{Class.forName("android.view.CompositionSamplingListener").getMethod("destroy").invoke(old);}
        catch(Throwable ignored){}
    }
    void clear(){pause();sampled=false;tint=-1;changed=null;status="adaptive=off";}
}
