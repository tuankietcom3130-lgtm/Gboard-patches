// Copyright 2026, compose-miuix-ui contributors (shader and presets).
// Android View adapter for Gboard; derived preset/uniform setup under Apache-2.0.
// SPDX-License-Identifier: Apache-2.0
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.widget.ImageView;
import androidx.annotation.RequiresApi;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Hosts Miuix's original fused GlassEdge (Vertical) AGSL, not a gradient approximation.
 * Reuses the stock clip and the native T25 backing. It cannot read another window's
 * pixels, so no GLASS_SHADER child/backdrop refraction is attempted.
 */
final class GboardMiuixGlassEdge {
    private GboardMiuixGlassEdge() {}

    private static final class Edge extends Drawable {
        final RectF area = new RectF();
        private float[] radii;
        private float density;
        private boolean small, dark;
        private int strength, surface;
        private Drawable fill;
        void configure(RectF next, float[] r, float d, boolean key, boolean night,
                int amount, int color, Drawable source) {
            if (area.equals(next) && Arrays.equals(radii,r) && density==d && small==key
                    && dark==night && strength==amount && surface==color && fill==source) return;
            area.set(next); radii=r.clone(); density=d; small=key; dark=night;
            strength=amount; surface=color; fill=source;
            invalidateSelf();
        }
        @Override public void draw(Canvas c) {
            if (Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()
                    || strength<=0 || area.isEmpty() || radii==null
                    || (fill!=null && !visible(fill))) return;
            try { Api33.draw(c,this); } catch (Throwable ignored) {
                // Cosmetic pass must never break the IME draw traversal.
            }
        }
        @Override public void setAlpha(int a) { /* strength comes from the feature setting */ }
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    @RequiresApi(33)
    private static final class Api33 {
        // Upstream Android also shares a mutable shader. All overlay draws occur on
        // the UI thread; set uniforms immediately before Canvas.drawRect.
        private static RuntimeShader shader;
        private static boolean failed;
        private static final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        static void draw(Canvas c, Edge e) {
            if (failed) return;
            try {
                if (shader==null) {
                    shader=new RuntimeShader(GboardMiuixGlassShaderSource.GLASS_EDGE);
                    paint.setBlendMode(BlendMode.PLUS);
                }
            } catch (Throwable failure) {
                failed=true;
                return;
            }
            RuntimeShader s=shader;
            float w=e.area.width(),h=e.area.height(),d=e.density;
            float cap=Math.min(w,h)*.5f, alpha=e.strength/100f;
            // Source order: TL TR BR BL. Circular shape matches the actual Gboard clip.
            s.setFloatUniform("in_size",w,h);
            s.setFloatUniform("in_radii",e.radii[0],e.radii[2],e.radii[4],e.radii[6]);
            s.setFloatUniform("in_smoothing",0f);
            s.setFloatUniform("in_halfViewFloor",(float)Math.floor(w*.5f),(float)Math.floor(h*.5f));
            // Original GlassEdgeStrokes.Big/Small Light/Dark.
            s.setFloatUniform("in_strokeBand",Math.min(.8f*d+.5f,cap),1.2f*d+.5f);
            s.setFloatUniform("in_strokeColor",1f,1f,1f,e.small?.05f:.1f);
            s.setFloatUniform("in_strokeAlpha",alpha);
            light(s,"in_light1","in_light1Color",.2f,.5f,0f,e.small?.6f:e.dark?.4f:.6f);
            if (e.small) light(s,"in_light2","in_light2Color",.5f,.95f,e.dark?-.36f:-.5f,e.dark?.25f:.35f);
            else light(s,"in_light2","in_light2Color",.5f,.9f,-.5f,e.dark?.01f:.05f);
            // Original GlassDefaults.style: CommonMediumRegularLowLight/Dark.
            // SourceDensity=3. Tiny surfaces are capped by half the minimum dimension.
            float edge=Math.min(Math.max(60f*d/3f,1f),cap);
            s.setFloatUniform("in_rimEdge",edge,4f,alpha,0f);
            s.setFloatUniform("in_lightDir",-.4f,.6f,-.8f,1.4f*(float)Math.PI);
            s.setFloatUniform("in_lightAmt",e.dark?2.4f:1.4f,e.dark?1.6f:.8f,0f,0f);
            s.setFloatUniform("in_surface",Color.red(e.surface)/255f,Color.green(e.surface)/255f,
                    Color.blue(e.surface)/255f,1f);
            paint.setShader(s);
            int save=c.save();
            try {
                c.translate(e.area.left,e.area.top);
                c.drawRect(0f,0f,w,h,paint);
            } finally { c.restoreToCount(save); }
        }
        private static void light(RuntimeShader s,String dir,String color,
                float x,float y,float z,float alpha) {
            // EdgeStrokeDrawing.setEdgeLightUniform, reference origin (0.5,0.7).
            float dx=x-.5f,dy=y-.7f;
            float n=Math.max((float)Math.sqrt(dx*dx+dy*dy+z*z),1e-6f);
            s.setFloatUniform(dir,dx/n,dy/n,z/n,alpha);
            s.setFloatUniform(color,1f,1f,1f,0f);
        }
    }

    private static boolean visible(Drawable fill) {
        if (fill.getAlpha()==0 || fill.getOpacity()==PixelFormat.TRANSPARENT) return false;
        if (fill instanceof ColorDrawable c) return Color.alpha(c.getColor())!=0;
        if (fill instanceof GradientDrawable g && g.getColor()!=null)
            return Color.alpha(g.getColor().getColorForState(fill.getState(),g.getColor().getDefaultColor()))!=0;
        return true;
    }
    private static int color(Drawable fill,boolean dark) {
        if (fill instanceof ColorDrawable c) return c.getColor();
        if (fill instanceof GradientDrawable g && g.getColor()!=null)
            return g.getColor().getColorForState(fill.getState(),g.getColor().getDefaultColor());
        // Upstream default style inner tint, used only when the original fill is not a solid color.
        return dark?0xff0f0f0f:0xffe6e6e6;
    }

    static final class Shell {
        private View host;
        private Edge edge;
        String apply(View view,float[] dp,boolean dark,int strength,boolean isolated) {
            if (Build.VERSION.SDK_INT<33 || !isolated || strength<=0 || dp==null || dp.length!=4
                    || view.getWidth()<=0 || view.getHeight()<=0) {
                clear();
                return strength<=0?"miuixEdge=off":"miuixEdge=stock (API or backing)";
            }
            float d=view.getResources().getDisplayMetrics().density;
            int w=view.getWidth(),h=view.getHeight();
            float[] r=GboardMiGlassCornerClip.pixelRadii(dp,d,w,h);
            if (host!=view) {
                clear();
                host=view; edge=new Edge();
                edge.setBounds(0,0,w,h);
                edge.configure(new RectF(0,0,w,h),r,d,false,dark,strength,color(null,dark),null);
                view.getOverlay().add(edge);
            } else {
                edge.setBounds(0,0,w,h);
                edge.configure(new RectF(0,0,w,h),r,d,false,dark,strength,color(null,dark),null);
            }
            return "miuixEdge=upstream-agsl/"+strength+"%";
        }
        void clear() {
            View v=host; Edge e=edge; host=null; edge=null;
            if(v!=null&&e!=null)v.getOverlay().remove(e);
        }
    }

    static final class Keys {
        private static final int MAX_KEYS=160;
        private static final class Entry { final Edge edge=new Edge(); int pass; boolean toolbar; }
        private final IdentityHashMap<View,Entry> entries=new IdentityHashMap<>();
        private int pass;
        void begin(){++pass;}

        boolean apply(View v,Drawable original,Drawable fill,boolean imageFill,
                boolean fallbackDark,int strength,boolean toolbar) {
            try {
                if(Build.VERSION.SDK_INT<33||strength<=0||original==null||fill==null||!visible(fill)
                        ||v.getWidth()<=0||v.getHeight()<=0)return false;
                float d=v.getResources().getDisplayMetrics().density;
                if(v.getHeight()>112*d||v.getWidth()>600*d)return false;
                RectF rect;
                float[] radii;
                if(imageFill){
                    if(!(v instanceof ImageView image)||!(fill instanceof GradientDrawable||fill instanceof ColorDrawable))
                        return false;
                    Rect bounds=fill.getBounds();
                    if(bounds.isEmpty())return false;
                    Matrix matrix=image.getImageMatrix();
                    float[] m=new float[9];matrix.getValues(m);
                    if(!matrix.rectStaysRect()||m[Matrix.MSCALE_X]<=0f
                            ||Math.abs(m[Matrix.MSCALE_X]-m[Matrix.MSCALE_Y])>.01f
                            ||m[Matrix.MSKEW_X]!=0f||m[Matrix.MSKEW_Y]!=0f)return false;
                    rect=new RectF(bounds);matrix.mapRect(rect);
                    rect.offset(v.getPaddingLeft(),v.getPaddingTop());
                    if(fill instanceof GradientDrawable g){
                        if(g.getShape()!=GradientDrawable.RECTANGLE)return false;
                        radii=g.getCornerRadii();
                        if(radii==null){radii=new float[8];Arrays.fill(radii,g.getCornerRadius());}
                        else radii=radii.clone();
                        for(int i=0;i<radii.length;i++)radii[i]*=m[Matrix.MSCALE_X];
                    }else radii=new float[8];
                }else{
                    GboardFrostedGlassShape shape=GboardFrostedGlassShape.resolve(v,original);
                    if(shape==null)return false;
                    rect=new RectF(shape.bounds);radii=shape.pathRadii();
                }
                if(rect.width()<10*d||rect.height()<10*d||rect.left<0||rect.top<0
                        ||rect.right>v.getWidth()+.5f||rect.bottom>v.getHeight()+.5f||radii.length!=8)return false;
                float cap=Math.min(rect.width(),rect.height())*.5f;
                for(int i=0;i<8;i++){
                    if(!Float.isFinite(radii[i]))return false;
                    radii[i]=Math.max(0,Math.min(cap,radii[i]));
                }
                // AGSL supports circular radii. Don't approximate elliptic key outlines.
                for(int i=0;i<8;i+=2)if(Math.abs(radii[i]-radii[i+1])>.01f)return false;
                int surface=color(fill,fallbackDark);
                boolean dark=Color.luminance(surface|0xff000000)<.179f;
                Entry e=entries.get(v);
                if(e==null){
                    if(entries.size()>=MAX_KEYS)return false;
                    e=new Entry();e.edge.setBounds(0,0,v.getWidth(),v.getHeight());
                    e.edge.configure(rect,radii,d,true,dark,strength,surface,fill);
                    v.getOverlay().add(e.edge);entries.put(v,e);
                }else{
                    e.edge.setBounds(0,0,v.getWidth(),v.getHeight());
                    e.edge.configure(rect,radii,d,true,dark,strength,surface,fill);
                }
                e.pass=pass;e.toolbar=toolbar;return true;
            }catch(Throwable ignored){return false;}
        }
        String end(){
            int keys=0,toolbar=0;
            Iterator<Map.Entry<View,Entry>> it=entries.entrySet().iterator();
            while(it.hasNext()){
                Map.Entry<View,Entry> item=it.next();Entry e=item.getValue();
                if(e.pass!=pass||!item.getKey().isAttachedToWindow()){
                    try{item.getKey().getOverlay().remove(e.edge);}catch(Throwable ignored){}
                    it.remove();
                }else if(e.toolbar)toolbar++;else keys++;
            }
            return "miuixKeys="+keys+"; miuixToolbar="+toolbar;
        }
        void clear(){
            for(Map.Entry<View,Entry> item:entries.entrySet())
                try{item.getKey().getOverlay().remove(item.getValue().edge);}catch(Throwable ignored){}
            entries.clear();
        }
    }
}
