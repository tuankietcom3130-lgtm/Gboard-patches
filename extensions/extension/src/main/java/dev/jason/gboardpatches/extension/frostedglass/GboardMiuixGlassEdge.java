// Copyright 2026, compose-miuix-ui contributors (shader and presets).
// Android View adapter for Gboard; derived preset/uniform setup under Apache-2.0.
// SPDX-License-Identifier: Apache-2.0
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.RippleDrawable;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;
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
        private static RuntimeShader shader, shadowShader;
        private static boolean failed, shadowFailed;
        private static final Paint shadowPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private static final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        static void draw(Canvas c, Edge e) {
            if (failed) return;
            try {
                if (shader==null) {
                    shader=new RuntimeShader(GboardMiuixGlassShaderSource.EDGE_STROKE);
                    paint.setBlendMode(BlendMode.PLUS);
                }
            } catch (Throwable failure) {
                failed=true;
                android.util.Log.w(GboardMiGlassStatus.TAG,"Miuix EdgeStroke AGSL compilation failed",failure);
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
            paint.setShader(s);
            int save=c.save();
            try {
                c.translate(e.area.left,e.area.top);
                c.drawRect(0f,0f,w,h,paint);
            } finally { c.restoreToCount(save); }
        }
        // GlassOverlays.drawGlassShadow: same source units and falloff, no Android elevation.
        static void shadow(Canvas c, ShadowShape e) {
            if(shadowFailed)return;
            try {
                if(shadowShader==null)shadowShader=new RuntimeShader(GboardMiuixGlassShaderSource.GLASS_SHADOW);
                RuntimeShader s=shadowShader;
                float w=e.area.width(),h=e.area.height(),scale=e.density/3f;
                // GlassShadows.Float for densely packed keys; Regular for a bar button.
                float reach=Math.max(1f,(e.toolbar?64f:24f)*scale);
                float y=e.toolbar?2f*scale:0f;
                s.setFloatUniform("in_size",w,h);
                s.setFloatUniform("in_radii",e.radii[0],e.radii[2],e.radii[4],e.radii[6]);
                s.setFloatUniform("in_smoothing",0f);
                s.setFloatUniform("in_shadowOffset",0f,y);
                s.setFloatUniform("in_shadowShape",reach,.5f);
                s.setFloatUniform("in_shadowColor",0f,0f,0f,.05f*e.strength/100f);
                shadowPaint.setShader(s);
                int save=c.save();
                try{
                    c.translate(e.area.left,e.area.top);
                    c.drawRect(-reach,-reach+y,w+reach,h+reach+y,shadowPaint);
                }finally{c.restoreToCount(save);}
            }catch(Throwable failure){
                shadowFailed=true;
                android.util.Log.w(GboardMiGlassStatus.TAG,"Miuix GlassShadow AGSL failed",failure);
            }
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
            return "miuixEdge=upstream-flat/"+strength+"%";
        }
        void clear() {
            View v=host; Edge e=edge; host=null; edge=null;
            if(v!=null&&e!=null)v.getOverlay().remove(e);
        }
    }

    /** A parent overlay is needed because child overlays clip the outer shadow.
     * Protect all admitted key silhouettes; draw only in the verified key/button band.
     * This adapts the upstream under-surface shadow to the existing Gboard View tree.
     */
    private static final class ShadowShape {
        final RectF area;
        final float[] radii;
        final float density;
        final boolean toolbar;
        final int strength;
        ShadowShape(RectF a,float[] r,float d,boolean t,int s){
            area=new RectF(a);radii=r.clone();density=d;toolbar=t;strength=s;
        }
        boolean same(ShadowShape x){
            return area.equals(x.area)&&Arrays.equals(radii,x.radii)&&density==x.density
                    &&toolbar==x.toolbar&&strength==x.strength;
        }
    }
    private static final class Shadows extends Drawable {
        private final Path occupied=new Path();
        private final RectF keyBand=new RectF(),toolbarBand=new RectF();
        private List<ShadowShape> shapes=new ArrayList<>();
        void configure(List<ShadowShape> next){
            boolean same=shapes.size()==next.size();
            if(same)for(int i=0;i<next.size();i++)if(!shapes.get(i).same(next.get(i))){same=false;break;}
            if(same)return;
            shapes=next;
            occupied.reset();keyBand.setEmpty();toolbarBand.setEmpty();
            for(ShadowShape x:shapes){
                occupied.addRoundRect(x.area,x.radii,Path.Direction.CW);
                RectF band=x.toolbar?toolbarBand:keyBand;
                if(band.isEmpty())band.set(x.area);else band.union(x.area);
            }
            // Keep the toolbar shadow close to its own silhouette; don't darken adjacent glyphs.
            if(!toolbarBand.isEmpty())toolbarBand.inset(-2f,-2f);
            invalidateSelf();
        }
        @Override public void draw(Canvas c){
            if(Build.VERSION.SDK_INT<33||!c.isHardwareAccelerated())return;
            try{
                int outer=c.save();
                try{
                    c.clipOutPath(occupied);
                    for(ShadowShape x:shapes){
                        int save=c.save();
                        try{
                            c.clipRect(x.toolbar?toolbarBand:keyBand);
                            Api33.shadow(c,x);
                        }finally{c.restoreToCount(save);}
                    }
                }finally{c.restoreToCount(outer);}
            }catch(Throwable ignored){}
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(ColorFilter f){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    static final class Keys {
        private static final int MAX_KEYS=160;
        private static final class Entry { final Edge edge=new Edge(); int pass; boolean toolbar; }
        private final IdentityHashMap<View,Entry> entries=new IdentityHashMap<>();
        private int pass;
        private View shadowHost;
        private Shadows shadows;
        private Drawable buttonFill;
        private int originalButtonAlpha,writtenButtonAlpha;
        private String trailingStatus="trailing=unresolved";
        void begin(){++pass;trailingStatus="trailing=unresolved";}

        // Only inspect the already verified main header. A circular visible background
        // is required; never infer a button from an arbitrary image or candidate glyph.
        private static Drawable circleFill(View v){
            Drawable d=v.getBackground();
            for(int i=0;i<12&&d!=null;i++){
                if(d instanceof DrawableWrapper wrapper){d=wrapper.getDrawable();continue;}
                if(d instanceof RippleDrawable ripple){
                    Drawable content=ripple.findDrawableByLayerId(android.R.id.background);
                    if(content==null){
                        for(int j=0;j<ripple.getNumberOfLayers();j++){
                            if(ripple.getId(j)==android.R.id.mask)continue;
                            if(content!=null)return null;
                            content=ripple.getDrawable(j);
                        }
                    }
                    if(content==d)return null;d=content;continue;
                }
                break;
            }
            if(d instanceof GradientDrawable g){
                Rect b=g.getBounds();
                float w=b.isEmpty()?v.getWidth():b.width(),h=b.isEmpty()?v.getHeight():b.height();
                if(Math.abs(w-h)>Math.max(w,h)*.08f)return null;
                if(g.getShape()==GradientDrawable.OVAL)return visible(g)?g:null;
                if(g.getShape()==GradientDrawable.RECTANGLE&&g.getCornerRadius()>=Math.min(w,h)*.45f)
                    return visible(g)?g:null;
            }
            return null;
        }
        private static View trailing(View v,ViewGroup header,int[] origin,float d,View best){
            if(!v.isShown()||!v.isAttachedToWindow())return best;
            if(v!=header&&v.getWidth()>=20*d&&v.getWidth()<=80*d
                    &&v.getHeight()>=20*d&&v.getHeight()<=80*d&&circleFill(v)!=null){
                int[] pos=new int[2];v.getLocationInWindow(pos);
                int right=pos[0]-origin[0]+v.getWidth();
                if(right>=header.getWidth()-Math.round(36*d)
                        &&pos[1]>=origin[1]&&pos[1]+v.getHeight()<=origin[1]+header.getHeight()){
                    if(best==null)best=v;else{
                        int[] b=new int[2];best.getLocationInWindow(b);
                        if(pos[0]+v.getWidth()>b[0]+best.getWidth())best=v;
                    }
                }
            }
            if(v instanceof ViewGroup g)
                for(int i=0;i<g.getChildCount();i++)best=trailing(g.getChildAt(i),header,origin,d,best);
            return best;
        }
        private void restoreButton(){
            if(buttonFill!=null&&buttonFill.getAlpha()==writtenButtonAlpha)
                try{buttonFill.setAlpha(originalButtonAlpha);}catch(Throwable ignored){}
            buttonFill=null;
        }
        void applyTrailing(ViewGroup header,boolean dark,int strength,int customAlpha){
            if(header==null||strength<=0){restoreButton();return;}
            int[] origin=new int[2];header.getLocationInWindow(origin);
            float d=header.getResources().getDisplayMetrics().density;
            View button=trailing(header,header,origin,d,null);
            if(button==null){restoreButton();return;}
            Drawable fill=circleFill(button);
            if(fill==null){restoreButton();return;}
            // Use the actual visible key fill transparency when theme mode is selected.
            // Never alter the icon, ripple mask or touch target.
            int alpha=customAlpha;
            if(alpha<0){
                int total=0,count=0;
                for(Map.Entry<View,Entry> item:entries.entrySet()){
                    Entry e=item.getValue();View v=item.getKey();
                    if(e.pass!=pass||e.toolbar||e.edge.fill==null
                            ||!(v.getTag() instanceof String tag)||!tag.startsWith(".keytop"))continue;
                    int a=e.edge.fill.getAlpha();
                    if(e.edge.fill instanceof GradientDrawable g&&g.getColor()!=null)
                        a=Math.round(a*Color.alpha(g.getColor().getColorForState(g.getState(),g.getColor().getDefaultColor()))/255f);
                    if(a>0){total+=a;count++;}
                }
                if(count>0)alpha=total/count;
            }
            if(buttonFill!=fill){restoreButton();buttonFill=fill;originalButtonAlpha=fill.getAlpha();writtenButtonAlpha=originalButtonAlpha;}
            else if(fill.getAlpha()!=writtenButtonAlpha)originalButtonAlpha=fill.getAlpha();
            int next=alpha<0?originalButtonAlpha:Math.min(originalButtonAlpha,alpha);
            if(fill.getAlpha()!=next){fill.mutate();fill.setAlpha(next);button.invalidate();}
            writtenButtonAlpha=fill.getAlpha();
            boolean ok=apply(button,button.getBackground(),fill,false,dark,strength,true);
            trailingStatus="trailing="+(ok?"circle":"shape-rejected")+"/alpha="+writtenButtonAlpha;
        }
        private void clearShadows(){
            if(shadowHost!=null&&shadows!=null)shadowHost.getOverlay().remove(shadows);
            shadowHost=null;shadows=null;
        }
        private void updateShadows(View root){
            if(root==null||entries.isEmpty()){clearShadows();return;}
            int[] origin=new int[2],pos=new int[2];root.getLocationInWindow(origin);
            List<ShadowShape> list=new ArrayList<>();
            for(Map.Entry<View,Entry> item:entries.entrySet()){
                View v=item.getKey();Entry e=item.getValue();Edge edge=e.edge;
                if(!v.isShown()||edge.radii==null||edge.fill==null||!visible(edge.fill))continue;
                View a=v;boolean valid=true;
                while(a!=root){
                    if(a==null||a.getScaleX()!=1f||a.getScaleY()!=1f||a.getRotation()!=0f
                            ||a.getRotationX()!=0f||a.getRotationY()!=0f){valid=false;break;}
                    a=a.getParent() instanceof View p?p:null;
                }
                if(!valid)continue;
                v.getLocationInWindow(pos);
                RectF r=new RectF(edge.area);r.offset(pos[0]-origin[0],pos[1]-origin[1]);
                if(r.left<0||r.top<0||r.right>root.getWidth()||r.bottom>root.getHeight())continue;
                list.add(new ShadowShape(r,edge.radii,edge.density,e.toolbar,edge.strength));
            }
            // Stable order avoids unnecessary shadow invalidations when the map is unchanged.
            list.sort((a,b)->{int y=Float.compare(a.area.top,b.area.top);return y!=0?y:Float.compare(a.area.left,b.area.left);});
            if(list.isEmpty()){clearShadows();return;}
            if(shadowHost!=root){clearShadows();shadowHost=root;shadows=new Shadows();root.getOverlay().add(shadows);}
            shadows.setBounds(0,0,root.getWidth(),root.getHeight());
            shadows.configure(list);
        }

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
                    // Ripple/Inset wrappers can hide the circle from getOutline.
                    // Use the measured inner fill bounds only for the verified toolbar circle.
                    if(toolbar&&fill instanceof GradientDrawable g&&g.getShape()==GradientDrawable.OVAL){
                        Rect b=fill.getBounds(),outer=original.getBounds();
                        rect=b.isEmpty()?new RectF(0,0,v.getWidth(),v.getHeight()):new RectF(b);
                        if(!outer.isEmpty())rect.offset(-outer.left,-outer.top);
                        if(Math.abs(rect.width()-rect.height())>Math.max(rect.width(),rect.height())*.08f)return false;
                        radii=new float[8];Arrays.fill(radii,Math.min(rect.width(),rect.height())*.5f);
                    }else{
                        GboardFrostedGlassShape shape=GboardFrostedGlassShape.resolve(v,original);
                        if(shape==null&&toolbar)shape=GboardFrostedGlassShape.resolve(v,fill);
                        if(shape==null)return false;
                        rect=new RectF(shape.bounds);radii=shape.pathRadii();
                    }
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
        String end(View root){
            int keys=0,toolbar=0;
            Iterator<Map.Entry<View,Entry>> it=entries.entrySet().iterator();
            while(it.hasNext()){
                Map.Entry<View,Entry> item=it.next();Entry e=item.getValue();
                if(e.pass!=pass||!item.getKey().isAttachedToWindow()){
                    try{item.getKey().getOverlay().remove(e.edge);}catch(Throwable ignored){}
                    it.remove();
                }else if(e.toolbar)toolbar++;else keys++;
            }
            updateShadows(root);
            return "miuixKeys="+keys+"; miuixToolbar="+toolbar+"; miuixShadow="+(shadows==null?0:shadows.shapes.size())+"; "+trailingStatus;
        }
        void clear(){
            clearShadows();restoreButton();
            for(Map.Entry<View,Entry> item:entries.entrySet())
                try{item.getKey().getOverlay().remove(item.getValue().edge);}catch(Throwable ignored){}
            entries.clear();
        }
    }
}
