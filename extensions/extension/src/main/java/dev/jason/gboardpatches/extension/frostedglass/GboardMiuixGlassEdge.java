// Copyright 2026, compose-miuix-ui contributors (shader and presets).
// Android View adapter for Gboard; derived preset/uniform setup under Apache-2.0.
// SPDX-License-Identifier: Apache-2.0
package dev.jason.gboardpatches.extension.frostedglass;

import android.content.res.ColorStateList;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.Outline;
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.RippleDrawable;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import java.util.ArrayList;
import java.util.List;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.drawable.ColorDrawable;
import dev.jason.gboardpatches.extension.secondtoolbar.GboardSecondToolbarRuntime;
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
        private boolean small, dark,bold;
        private float smoothing;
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
        void style(float smooth,boolean strong){
            if(smoothing!=smooth||bold!=strong){smoothing=smooth;bold=strong;invalidateSelf();}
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
        private static RuntimeShader shader, fusedShader, shadowShader;
        private static boolean failed, fusedFailed, shadowFailed;
        private static final Paint shadowPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private static final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private static final Paint fusedPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        static void draw(Canvas c, Edge e) {
            // Source's fused glass edge for the outer panel; its standalone stroke
            // for key/button surfaces, as used by Miuix GlassIconButton (shading=false).
            boolean fused=!e.small;
            if(fused?fusedFailed:failed)return;
            try{
                if(fused&&fusedShader==null){
                    fusedShader=new RuntimeShader(GboardMiuixGlassShaderSource.GLASS_EDGE);
                    fusedPaint.setBlendMode(BlendMode.PLUS);
                }else if(!fused&&shader==null){
                    shader=new RuntimeShader(GboardMiuixGlassShaderSource.EDGE_STROKE);
                    paint.setBlendMode(BlendMode.PLUS);
                }
            }catch(Throwable failure){
                if(fused)fusedFailed=true;else failed=true;
                android.util.Log.w(GboardMiGlassStatus.TAG,"Miuix edge AGSL compilation failed",failure);
                return;
            }
            RuntimeShader s=fused?fusedShader:shader;
            Paint activePaint=fused?fusedPaint:paint;
            float w=e.area.width(),h=e.area.height(),d=e.density;
            float cap=Math.min(w,h)*.5f, alpha=e.strength/100f;
            // Source order: TL TR BR BL. Circular shape matches the actual Gboard clip.
            s.setFloatUniform("in_size",w,h);
            s.setFloatUniform("in_radii",e.radii[0],e.radii[2],e.radii[4],e.radii[6]);
            s.setFloatUniform("in_smoothing",e.smoothing);
            s.setFloatUniform("in_halfViewFloor",(float)Math.floor(w*.5f),(float)Math.floor(h*.5f));
            // Original GlassEdgeStrokes.Middle/Small Light/Dark.
            s.setFloatUniform("in_strokeBand",Math.min(.8f*d+.5f,cap),1.2f*d+.5f);
            s.setFloatUniform("in_strokeColor",1f,1f,1f,e.small?.05f:.1f);
            s.setFloatUniform("in_strokeAlpha",alpha);
            light(s,"in_light1","in_light1Color",.2f,.5f,0f,e.small?.6f:e.dark?.4f:.5f);
            if(e.small)light(s,"in_light2","in_light2Color",.5f,.95f,e.dark?-.36f:-.5f,e.dark?.25f:.35f);
            else light(s,"in_light2","in_light2Color",.7f,.8f,0f,e.dark?.2f:.3f);
            if(fused){
                // GlassDefaults.style: exact CommonMediumRegularLowLight/Dark parameters.
                // Exact upstream CommonMediumBoldLight/Dark or Regular.
                s.setFloatUniform("in_rimEdge",Math.min(Math.max((e.bold?72f:60f)*d/3f,1f),cap),4f,alpha,0f);
                s.setFloatUniform("in_lightDir",-.4f,.6f,-.8f,1.4f*(float)Math.PI);
                s.setFloatUniform("in_lightAmt",e.bold?(e.dark?3f:1f):(e.dark?2.4f:1.4f),
                        e.bold?(e.dark?2f:.6f):(e.dark?1.6f:.8f),0f,0f);
                float surface=e.bold?(e.dark?.27f:1f):(e.dark?.06f:.9f);
                s.setFloatUniform("in_surface",surface,surface,surface,1f);
            }
            activePaint.setShader(s);
            int save=c.save();
            try {
                c.translate(e.area.left,e.area.top);
                c.drawRect(0f,0f,w,h,activePaint);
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
                s.setFloatUniform("in_smoothing",e.smoothing);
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
        String apply(View view,float[] dp,boolean dark,int strength,boolean isolated,float smoothing,boolean bold) {
            if (Build.VERSION.SDK_INT<33 || !isolated || strength<=0 || dp==null || dp.length!=4
                    || view.getWidth()<=0 || view.getHeight()<=0) {
                clear();
                return strength<=0?"miuixEdge=off":"miuixEdge=stock (API or backing)";
            }
            float d=view.getResources().getDisplayMetrics().density;
            int w=view.getWidth(),h=view.getHeight();
            float[] r=GboardMiGlassCornerClip.pixelRadii(dp,d,w,h);
            // The blur backing is below the keyboard and OEM bottom siblings.
            // Draw the same upstream rim above them on their verified common parent.
            View next=view;
            RectF rect=new RectF(0,0,w,h);
            if(view.getParent() instanceof ViewGroup parent && parent.isShown()
                    && parent.isAttachedToWindow() && parent.getWindowToken()==view.getWindowToken()
                    && view.getMatrix().isIdentity()){
                int[] a=new int[2],b=new int[2];
                view.getLocationInWindow(a);parent.getLocationInWindow(b);
                RectF candidate=new RectF(a[0]-b[0],a[1]-b[1],a[0]-b[0]+w,a[1]-b[1]+h);
                if(candidate.left>=0&&candidate.top>=0&&candidate.right<=parent.getWidth()
                        &&candidate.bottom<=parent.getHeight()){
                    next=parent;rect=candidate;
                }
            }
            if(host!=next){
                clear();host=next;edge=new Edge();
                edge.setBounds(0,0,next.getWidth(),next.getHeight());
                edge.configure(rect,r,d,false,dark,strength,color(null,dark),null);
                next.getOverlay().add(edge);
            }else{
                edge.setBounds(0,0,next.getWidth(),next.getHeight());
                edge.configure(rect,r,d,false,dark,strength,color(null,dark),null);
            }
            edge.style(smoothing,bold);
            return "miuixEdge=upstream-fused/"+strength+"%; rimHost="+(next==view?"backing":"parent")+"; preset="+(bold?"Bold":"Regular")+"; miuixSmoothing="+smoothing;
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
        final float smoothing;
        ShadowShape(RectF a,float[] r,float d,boolean t,int s,float smooth){
            area=new RectF(a);radii=r.clone();density=d;toolbar=t;strength=s;smoothing=smooth;
        }
        boolean same(ShadowShape x){
            return area.equals(x.area)&&Arrays.equals(radii,x.radii)&&density==x.density
                    &&toolbar==x.toolbar&&strength==x.strength&&smoothing==x.smoothing;
        }
    }
    private static final class Shadows extends Drawable {
        private final Path occupied=new Path();
        private List<ShadowShape> shapes=new ArrayList<>();
        void configure(List<ShadowShape> next){
            boolean same=shapes.size()==next.size();
            if(same)for(int i=0;i<next.size();i++)if(!shapes.get(i).same(next.get(i))){same=false;break;}
            if(same)return;
            shapes=next;
            occupied.reset();
            for(ShadowShape x:shapes)occupied.addPath(GboardMiuixContinuousShape.path(x.area,x.radii,x.smoothing));
            invalidateSelf();
        }
        @Override public void draw(Canvas c){
            if(Build.VERSION.SDK_INT<33||!c.isHardwareAccelerated())return;
            try{
                int outer=c.save();
                try{
                    c.clipOutPath(occupied);
                    // Upstream falloff naturally reaches zero. No rectangular toolbar
                    // or key-band clip; the shared backing already clips its outer silhouette.
                    for(ShadowShape x:shapes)Api33.shadow(c,x);
                }finally{c.restoreToCount(outer);}
            }catch(Throwable ignored){}
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(ColorFilter f){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    static final class Keys {
        private static final int MAX_KEYS=160;
        private static final class Entry {
            final Edge edge=new Edge();int pass;boolean toolbar;
            ViewOutlineProvider original;
            boolean originalClip;
            GboardMiuixContinuousShape.Provider ownedClip;
            void restoreClip(View v){
                if(ownedClip!=null&&v.getOutlineProvider()==ownedClip){
                    v.setOutlineProvider(original);v.setClipToOutline(originalClip);v.invalidateOutline();
                }
                ownedClip=null;original=null;
            }
            float applyClip(View v,RectF area,float[] r,float smooth,boolean allowed){
                if(!allowed||smooth<=0f){restoreClip(v);return 0f;}
                if(!GboardMiuixContinuousShape.diverges(area,r,smooth)){restoreClip(v);return smooth;}
                if(ownedClip!=null&&v.getOutlineProvider()!=ownedClip){ownedClip=null;original=null;}
                if(ownedClip==null&&v.getClipToOutline()&&v.getOutlineProvider()!=ViewOutlineProvider.BACKGROUND)return 0f;
                if(ownedClip!=null&&ownedClip.area.equals(area)&&Arrays.equals(ownedClip.radii,r)
                        &&ownedClip.smoothing==smooth){if(!v.getClipToOutline())v.setClipToOutline(true);return smooth;}
                GboardMiuixContinuousShape.Provider next=new GboardMiuixContinuousShape.Provider(area,r,smooth);
                if(!next.supported()){restoreClip(v);return 0f;}
                if(ownedClip==null){original=v.getOutlineProvider();originalClip=v.getClipToOutline();}
                ownedClip=next;v.setOutlineProvider(next);v.setClipToOutline(true);v.invalidateOutline();
                return smooth;
            }
        }
        private final IdentityHashMap<View,Entry> entries=new IdentityHashMap<>();
        private int pass;
        private float smoothing;
        private int shadowStrength=150;
        void setStyle(float smooth,int shadow){smoothing=smooth;shadowStrength=shadow;}
        private View shadowHost;
        private Shadows shadows;
        private final IdentityHashMap<Drawable,HiddenCircle> buttonFills=new IdentityHashMap<>();
        private View buttonView;
        private final IdentityHashMap<View,Boolean> circleViews=new IdentityHashMap<>();
        private ImageView glyphView;
        private android.graphics.ColorFilter originalGlyphFilter,ownedGlyphFilter;
        private int glyphColor;
        private Drawable glyphDrawable;
        private static final ColorStateList CLEAR_COLOR=ColorStateList.valueOf(Color.TRANSPARENT);
        private static final ColorFilter CLEAR_FILTER=new PorterDuffColorFilter(Color.TRANSPARENT,PorterDuff.Mode.SRC_IN);
        // A StateListDrawable can reset the selected child's alpha. Remove the
        // independent body's color instead. Never change the glyph or mask.
        private static final class HiddenCircle {
            final Drawable drawable;
            ColorStateList originalList;
            int originalColor,originalAlpha;
            boolean owned,filterOwned;
            ColorFilter originalFilter;
            HiddenCircle(Drawable d){drawable=d;}
            boolean hide(){
                if(drawable instanceof GradientDrawable g&&g.getColor()!=null){
                    ColorStateList current=g.getColor();
                    if(!owned||!CLEAR_COLOR.equals(current))originalList=current;
                    if(!CLEAR_COLOR.equals(current))g.setColor(CLEAR_COLOR);
                    owned=true;return true;
                }
                if(drawable instanceof ColorDrawable c){
                    int current=c.getColor();
                    if(!owned||current!=Color.TRANSPARENT)originalColor=current;
                    if(current!=Color.TRANSPARENT)c.setColor(Color.TRANSPARENT);
                    owned=true;return true;
                }
                if(drawable instanceof ShapeDrawable shape&&shape.getPaint().getShader()==null){
                    int current=shape.getPaint().getColor();
                    if(!owned||Color.alpha(current)!=0)originalColor=current;
                    if(current!=Color.TRANSPARENT){
                        shape.getPaint().setColor(Color.TRANSPARENT);shape.invalidateSelf();
                    }
                    owned=true;return true;
                }
                // Preserve T28 for an independently verified non-solid circle.
                int alpha=drawable.getAlpha();
                if(!owned||alpha!=0)originalAlpha=alpha;
                if(alpha!=0)drawable.setAlpha(0);
                owned=true;return drawable.getAlpha()==0;
            }
            void suppressFilter(){
                ColorFilter current=drawable.getColorFilter();
                if(current!=CLEAR_FILTER){originalFilter=current;drawable.setColorFilter(CLEAR_FILTER);}
                filterOwned=drawable.getColorFilter()==CLEAR_FILTER;
            }
            void restore(){
                if(filterOwned&&drawable.getColorFilter()==CLEAR_FILTER)drawable.setColorFilter(originalFilter);
                filterOwned=false;
                if(!owned)return;
                if(drawable instanceof GradientDrawable g&&originalList!=null){
                    if(CLEAR_COLOR.equals(g.getColor()))g.setColor(originalList);
                }else if(drawable instanceof ColorDrawable c){
                    if(c.getColor()==Color.TRANSPARENT)c.setColor(originalColor);
                }else if(drawable instanceof ShapeDrawable shape&&shape.getPaint().getShader()==null){
                    if(shape.getPaint().getColor()==Color.TRANSPARENT){
                        shape.getPaint().setColor(originalColor);shape.invalidateSelf();
                    }
                }else if(drawable.getAlpha()==0)drawable.setAlpha(originalAlpha);
                owned=false;
            }
        }
        private String trailingStatus="trailing=unresolved";
        void begin(){++pass;trailingStatus="trailing=unresolved";}

        private static final class Circle {
            final View view;
            final Drawable fill;
            final RectF area;
            final String layer;
            Circle(View v,Drawable f,RectF a,String l){view=v;fill=f;area=a;layer=l;}
        }
        private static RectF circleBounds(View v,Drawable d){
            Rect b=d.getBounds();
            RectF r=b.isEmpty()?new RectF(0,0,v.getWidth(),v.getHeight()):new RectF(b);
            float w=r.width(),h=r.height();
            if(w<=0||h<=0||Math.abs(w-h)>Math.max(w,h)*.08f||r.left<0||r.top<0
                    ||r.right>v.getWidth()+.5f||r.bottom>v.getHeight()+.5f)return null;
            boolean circle=false;
            if(d instanceof GradientDrawable g){
                circle=g.getShape()==GradientDrawable.OVAL;
                if(g.getShape()==GradientDrawable.RECTANGLE){
                    circle=g.getCornerRadius()>=Math.min(w,h)*.45f;
                    float[] radii=g.getCornerRadii();
                    if(radii!=null&&radii.length==8){
                        circle=true;
                        for(float rad:radii)if(rad<Math.min(w,h)*.45f)circle=false;
                    }
                }
            }else if(d instanceof ShapeDrawable shape){
                circle=shape.getShape() instanceof OvalShape;
            }else if(d instanceof ColorDrawable&&v.getClipToOutline()&&v.getOutlineProvider()!=null){
                Outline outline=new Outline();
                v.getOutlineProvider().getOutline(v,outline);
                Rect box=new Rect();
                if(outline.getRect(box)&&box.width()>0&&Math.abs(box.width()-box.height())<=Math.max(box.width(),box.height())*.08f
                        &&outline.getRadius()>=Math.min(box.width(),box.height())*.45f){
                    r.set(box);circle=true;
                }
            }
            return circle?r:null;
        }
        // Descend only into drawable containers, never into a glyph image. Require an
        // unambiguous independent circular fill; masks and bitmap/vector artwork stay stock.
        private Circle circle(View v,Drawable d,String layer,int depth){
            if(d==null||depth>12)return null;
            if(d instanceof DrawableWrapper wrapper)
                return circle(v,wrapper.getDrawable(),layer,depth+1);
            if(d instanceof DrawableContainer container){
                Drawable child=container.getCurrent();
                return child==d?null:circle(v,child,layer,depth+1);
            }
            if(d instanceof LayerDrawable layered){
                Circle result=null;
                for(int i=0;i<layered.getNumberOfLayers();i++){
                    if(layered.getId(i)==android.R.id.mask)continue;
                    Circle next=circle(v,layered.getDrawable(i),layer,depth+1);
                    if(next==null)continue;
                    if(result!=null&&result.fill!=next.fill&&!sameCircle(result.area,next.area))return null;
                    result=next;
                }
                return result;
            }
            RectF area=circleBounds(v,d);
            if(area==null||(!visible(d)&&!buttonFills.containsKey(d)))return null;
            return new Circle(v,d,area,layer);
        }
        private Circle trailing(View v,ViewGroup header,int[] origin,float d,Circle best){
            if(!v.isShown()||!v.isAttachedToWindow())return best;
            if(v!=header&&v.getWidth()>=20*d&&v.getWidth()<=80*d
                    &&v.getHeight()>=20*d&&v.getHeight()<=80*d){
                int[] pos=new int[2];v.getLocationInWindow(pos);
                int right=pos[0]-origin[0]+v.getWidth();
                if(right>=header.getWidth()-Math.round(36*d)
                        &&pos[1]>=origin[1]&&pos[1]+v.getHeight()<=origin[1]+header.getHeight()){
                    Circle c=circle(v,v.getBackground(),"background",0);
                    if(c==null)c=circle(v,v.getForeground(),"foreground",0);
                    if(c!=null){
                        if(best==null)best=c;else{
                            int[] b=new int[2];best.view.getLocationInWindow(b);
                            if(pos[0]+c.area.right>b[0]+best.area.right)best=c;
                        }
                    }
                }
            }
            if(v instanceof ViewGroup g)
                for(int i=0;i<g.getChildCount();i++)best=trailing(g.getChildAt(i),header,origin,d,best);
            return best;
        }
        private static boolean sameCircle(RectF a,RectF b){
            float tolerance=Math.max(1f,Math.min(a.width(),a.height())*.04f);
            return Math.abs(a.left-b.left)<=tolerance&&Math.abs(a.top-b.top)<=tolerance
                    &&Math.abs(a.right-b.right)<=tolerance&&Math.abs(a.bottom-b.bottom)<=tolerance;
        }
        // Enumerate state children of this measured independent circular fill.
        // Explicit pressed states and ripple masks remain intact.
        private void collectCircles(View v,Drawable d,RectF area,int depth,IdentityHashMap<Drawable,Boolean> out){
            if(d==null||depth>12||out.size()>=32)return;
            if(d instanceof DrawableWrapper w){
                collectCircles(v,w.getDrawable(),area,depth+1,out);return;
            }
            if(d instanceof StateListDrawable states&&Build.VERSION.SDK_INT>=29){
                for(int i=0;i<states.getStateCount();i++){
                    boolean pressed=false;
                    int[] spec=states.getStateSet(i);
                    if(spec!=null)for(int attr:spec)if(attr==android.R.attr.state_pressed){pressed=true;break;}
                    if(!pressed)collectCircles(v,states.getStateDrawable(i),area,depth+1,out);
                }
                if(!v.isPressed()&&states.getCurrent()!=states)
                    collectCircles(v,states.getCurrent(),area,depth+1,out);
                return;
            }
            if(d instanceof DrawableContainer c){
                if(c.getCurrent()!=c)collectCircles(v,c.getCurrent(),area,depth+1,out);
                return;
            }
            if(d instanceof LayerDrawable layers){
                for(int i=0;i<layers.getNumberOfLayers();i++){
                    if(layers.getId(i)==android.R.id.mask)continue;
                    collectCircles(v,layers.getDrawable(i),area,depth+1,out);
                }
                return;
            }
            RectF bounds=circleBounds(v,d);
            if(bounds!=null&&sameCircle(bounds,area))out.put(d,Boolean.TRUE);
        }
        private void restoreGlyph(){
            if(glyphView!=null&&glyphView.getColorFilter()==ownedGlyphFilter)glyphView.setColorFilter(originalGlyphFilter);
            glyphView=null;glyphDrawable=null;ownedGlyphFilter=null;originalGlyphFilter=null;
        }
        private void restoreButton(){
            restoreGlyph();
            for(HiddenCircle item:buttonFills.values())try{item.restore();}catch(Throwable ignored){}
            if(buttonView!=null)buttonView.invalidate();
            buttonFills.clear();circleViews.clear();buttonView=null;
        }
        boolean ownsButtonFill(Drawable d){return d!=null&&buttonFills.containsKey(d);}
        boolean ownsButtonView(View v){return v!=null&&(v==buttonView||circleViews.containsKey(v));}
        private int suppressButton(Circle c,ViewGroup header,ImageView semanticGlyph){
            if(buttonView!=c.view){restoreButton();buttonView=c.view;}
            IdentityHashMap<Drawable,Boolean> wanted=new IdentityHashMap<>();
            collectCircles(c.view,c.view.getBackground(),c.area,0,wanted);
            collectCircles(c.view,c.view.getForeground(),c.area,0,wanted);
            circleViews.clear();circleViews.put(c.view,Boolean.TRUE);
            // Background, foreground and the real access-point image can be sibling
            // views. Only expand to the identical measured disk when its official
            // glyph is independently identified; never touch image content.
            if(semanticGlyph!=null){
                int[] origin=new int[2];c.view.getLocationInWindow(origin);
                RectF absolute=new RectF(c.area);absolute.offset(origin[0],origin[1]);
                collectCoincidentCircles(header,absolute,0,wanted);
            }
            if(!c.view.isPressed())wanted.put(c.fill,Boolean.TRUE);
            Iterator<Map.Entry<Drawable,HiddenCircle>> old=buttonFills.entrySet().iterator();
            while(old.hasNext()){
                Map.Entry<Drawable,HiddenCircle> e=old.next();
                if(!wanted.containsKey(e.getKey())){e.getValue().restore();old.remove();}
            }
            int count=0;
            for(Drawable d:wanted.keySet()){
                HiddenCircle item=buttonFills.get(d);
                if(item==null){d.mutate();item=new HiddenCircle(d);buttonFills.put(d,item);}
                if(item.hide()){
                    // A stock state tint/filter can leave a solid disk even after setColor.
                    // Suppress the verified fill's output, never the enclosing drawable or glyph.
                    item.suppressFilter();count++;
                }
            }
            return count;
        }
        private void collectCoincidentCircles(View v,RectF absolute,int depth,IdentityHashMap<Drawable,Boolean> out){
            if(depth>20||!v.isShown()||out.size()>=32)return;
            int[] pos=new int[2];v.getLocationInWindow(pos);
            RectF local=new RectF(absolute);local.offset(-pos[0],-pos[1]);
            if(local.left>=-.5f&&local.top>=-.5f&&local.right<=v.getWidth()+.5f
                    &&local.bottom<=v.getHeight()+.5f
                    &&v.getWidth()<=absolute.width()*1.35f&&v.getHeight()<=absolute.height()*1.35f){
                int before=out.size();
                collectCircles(v,v.getBackground(),local,0,out);
                collectCircles(v,v.getForeground(),local,0,out);
                if(out.size()>before)circleViews.put(v,Boolean.TRUE);
            }
            if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)
                collectCoincidentCircles(g.getChildAt(i),absolute,depth+1,out);
        }
        private static boolean officialGlyph(View v){
            return v instanceof ImageView image&&image.getDrawable()!=null
                    &&v.getTag() instanceof String tag&&tag.contains(".icon.for-access-point-icon");
        }
        // Use Gboard's existing native glyph tag and the disk center. Unlike T31,
        // the glyph does not have to be a descendant of the background-owning View.
        private ImageView semanticGlyph(View v,RectF absolute,int depth){
            if(depth>20||!v.isShown())return null;
            if(officialGlyph(v)&&v instanceof ImageView image){
                Drawable d=image.getDrawable();
                if(!buttonFills.containsKey(d)&&!(d instanceof ColorDrawable)
                        &&!(d instanceof GradientDrawable)&&!(d instanceof ShapeDrawable)){
                    int[] pos=new int[2];v.getLocationInWindow(pos);
                    RectF bounds=new RectF(d.getBounds());
                    if(!bounds.isEmpty()){
                        image.getImageMatrix().mapRect(bounds);
                        bounds.offset(pos[0]+v.getPaddingLeft(),pos[1]+v.getPaddingTop());
                        float w=absolute.width(),h=absolute.height();
                        if(bounds.width()>0&&bounds.height()>0
                                &&bounds.width()<=w*.9f&&bounds.height()<=h*.9f
                                &&Math.abs(bounds.centerX()-absolute.centerX())<=w*.24f
                                &&Math.abs(bounds.centerY()-absolute.centerY())<=h*.24f
                                &&absolute.contains(bounds))return image;
                    }
                }
            }
            if(v instanceof ViewGroup g){
                ImageView result=null;
                for(int i=0;i<g.getChildCount();i++){
                    ImageView next=semanticGlyph(g.getChildAt(i),absolute,depth+1);
                    if(next!=null){if(result!=null&&result!=next)return null;result=next;}
                }
                return result;
            }
            return null;
        }
        // Only a separately mounted, visible ImageView glyph is eligible.
        // A full-size composite drawable may contain its own disk; never recolor it.
        private ImageView independentGlyph(View v,RectF disk,View owner,int depth){
            if(depth>8||!v.isShown())return null;
            if(v instanceof ImageView image&&image.getDrawable()!=null){
                Drawable d=image.getDrawable();
                if(buttonFills.containsKey(d)||d instanceof ColorDrawable||d instanceof GradientDrawable
                        ||d instanceof ShapeDrawable||d instanceof LayerDrawable||d instanceof DrawableContainer
                        ||d instanceof DrawableWrapper)return null;
                int[] a=new int[2],b=new int[2];
                image.getLocationInWindow(a);owner.getLocationInWindow(b);
                RectF bounds=new RectF(d.getBounds());
                if(bounds.isEmpty())return null;
                image.getImageMatrix().mapRect(bounds);
                bounds.offset(a[0]-b[0]+image.getPaddingLeft(),a[1]-b[1]+image.getPaddingTop());
                if(bounds.width()<=0||bounds.height()<=0||bounds.width()>disk.width()*.85f
                        ||bounds.height()>disk.height()*.85f||!disk.contains(bounds))return null;
                return image;
            }
            if(v instanceof ViewGroup group){
                ImageView found=null;
                for(int i=0;i<group.getChildCount();i++){
                    ImageView next=independentGlyph(group.getChildAt(i),disk,owner,depth+1);
                    if(next!=null){if(found!=null)return null;found=next;}
                }
                return found;
            }
            return null;
        }
        private ImageView peerView;
        private Drawable peerDrawable;
        private ColorFilter peerFilter;
        private ColorStateList peerTint;
        private int peerState;
        private Integer peerTintColor;
        private Integer officialPeerColor(View v,View excluded,ImageView excludedGlyph,RectF absolute,int depth){
            if(depth>20||v==excluded||v==excludedGlyph||!v.isShown())return null;
            if(officialGlyph(v)&&v instanceof ImageView image
                    &&!v.isSelected()&&!v.isActivated()&&v.isEnabled()
                    &&!String.valueOf(v.getTag()).contains(".entry")){
                int[] pos=new int[2];v.getLocationInWindow(pos);
                float centerX=pos[0]+v.getWidth()*.5f,centerY=pos[1]+v.getHeight()*.5f;
                // Same row, different button. Do not borrow the selected/entry icon.
                if(Math.abs(centerY-absolute.centerY())<=absolute.height()*.55f
                        &&Math.abs(centerX-absolute.centerX())>absolute.width()*.55f){
                    Drawable d=image.getDrawable();
                    ColorFilter filter=image.getColorFilter();
                    if(filter==null)filter=d.getColorFilter();
                    ColorStateList tint=image.getImageTintList();
                    int state=Arrays.hashCode(image.getDrawableState());
                    if(peerView!=image||peerDrawable!=d||peerFilter!=filter||peerTint!=tint||peerState!=state){
                        peerView=image;peerDrawable=d;peerFilter=filter;peerTint=tint;peerState=state;
                        // Reuse the existing second-toolbar color extractor; no hidden SDK API.
                        peerTintColor=GboardSecondToolbarRuntime.extractImageViewTintColor(image);
                    }
                    if(peerTintColor!=null&&Color.alpha(peerTintColor)>100)return peerTintColor;
                }
            }
            if(v instanceof ViewGroup g)for(int k=0;k<g.getChildCount();k++){
                Integer color=officialPeerColor(g.getChildAt(k),excluded,excludedGlyph,absolute,depth+1);
                if(color!=null)return color;
            }
            return null;
        }
        private String syncGlyph(Circle c,ViewGroup header,ImageView semantic,RectF absolute){
            ImageView image=semantic!=null?semantic:independentGlyph(c.view,c.area,c.view,0);
            if(image==null){restoreGlyph();return "glyph=stock-unresolved";}
            Integer color=officialPeerColor(header,c.view,image,absolute,0);
            if(color==null){restoreGlyph();return "glyph=stock-no-peer";}
            if(glyphView!=image||glyphDrawable!=image.getDrawable()){
                restoreGlyph();glyphView=image;glyphDrawable=image.getDrawable();
                originalGlyphFilter=image.getColorFilter();
            }else if(image.getColorFilter()!=ownedGlyphFilter){
                originalGlyphFilter=image.getColorFilter();ownedGlyphFilter=null;
            }
            if(ownedGlyphFilter==null||glyphColor!=color||image.getDrawable().getColorFilter()!=ownedGlyphFilter){
                glyphColor=color;
                if(ownedGlyphFilter==null||!ownedGlyphFilter.equals(new PorterDuffColorFilter(color,PorterDuff.Mode.SRC_IN)))
                    ownedGlyphFilter=new PorterDuffColorFilter(color,PorterDuff.Mode.SRC_IN);
                if(image.getColorFilter()!=ownedGlyphFilter)image.setColorFilter(ownedGlyphFilter);
                else image.getDrawable().setColorFilter(ownedGlyphFilter);
            }
            return "glyph=peer-tint/"+(semantic!=null?"official-tag":"child");
        }
        private void noteTrailingCandidates(View v,ViewGroup header,int[] origin,float d,StringBuilder b){
            if(b.length()>420||!v.isShown()||!v.isAttachedToWindow())return;
            if(v!=header&&v.getWidth()>=20*d&&v.getWidth()<=80*d&&v.getHeight()>=20*d&&v.getHeight()<=80*d){
                int[] pos=new int[2];v.getLocationInWindow(pos);
                if(pos[0]-origin[0]+v.getWidth()>=header.getWidth()-Math.round(36*d)){
                    if(b.length()>0)b.append(',');
                    b.append(v.getClass().getSimpleName()).append('/');
                    if(v.getId()!=View.NO_ID)try{b.append(v.getResources().getResourceEntryName(v.getId()));}
                    catch(Throwable ignored){}
                    Object tag=v.getTag();
                    if(tag instanceof String t&&t.startsWith("."))b.append('/').append(t.substring(0,Math.min(t.length(),70)));
                    b.append(":bg=").append(v.getBackground()==null?"none":v.getBackground().getClass().getSimpleName())
                     .append(":fg=").append(v.getForeground()==null?"none":v.getForeground().getClass().getSimpleName())
                     .append(":selected=").append(v.isSelected()).append(":activated=").append(v.isActivated());
                    if(v instanceof ImageView image&&image.getDrawable()!=null)
                        b.append(":image=").append(image.getDrawable().getClass().getSimpleName());
                    if(v.getBackground() instanceof DrawableContainer dc&&dc.getCurrent()!=null)
                        b.append(":current=").append(dc.getCurrent().getClass().getSimpleName());
                }
            }
            if(v instanceof ViewGroup g)
                for(int i=0;i<g.getChildCount();i++)noteTrailingCandidates(g.getChildAt(i),header,origin,d,b);
        }
        void applyTrailing(ViewGroup header,boolean dark,int strength,int customAlpha){
            if(header==null||strength<=0){restoreButton();return;}
            int[] origin=new int[2];header.getLocationInWindow(origin);
            float density=header.getResources().getDisplayMetrics().density;
            Circle c=trailing(header,header,origin,density,null);
            if(c==null){
                restoreButton();
                StringBuilder candidates=new StringBuilder();
                noteTrailingCandidates(header,header,origin,density,candidates);
                trailingStatus="trailing=unresolved ["+candidates+"]";
                return;
            }
            int[] diskOrigin=new int[2];c.view.getLocationInWindow(diskOrigin);
            RectF absolute=new RectF(c.area);absolute.offset(diskOrigin[0],diskOrigin[1]);
            ImageView semantic=semanticGlyph(header,absolute,0);
            int stateFills=suppressButton(c,header,semantic);
            if(stateFills<=0&&!c.view.isPressed()){
                restoreButton();trailingStatus="trailing=stock (no independent state fill)";return;
            }
            float[] radii=new float[8];Arrays.fill(radii,Math.min(c.area.width(),c.area.height())*.5f);
            Entry e=entries.get(c.view);
            if(e==null){
                if(entries.size()>=MAX_KEYS){restoreButton();return;}
                e=new Entry();entries.put(c.view,e);c.view.getOverlay().add(e.edge);
            }
            e.edge.setBounds(0,0,c.view.getWidth(),c.view.getHeight());
            // Intentional transparent fill; do not suppress the glass edge when alpha is zero.
            e.edge.configure(c.area,radii,density,true,dark,strength,color(null,dark),null);
            e.restoreClip(c.view);e.edge.style(smoothing,false); // circle has no continuous-mask divergence
            e.pass=pass;e.toolbar=true;
            trailingStatus="trailing=shared-glass/"+c.layer+"/"+c.fill.getClass().getSimpleName()+"/state-fills="+stateFills+"; selected="+c.view.isSelected()+"; activated="+c.view.isActivated()+"; circleViews="+circleViews.size()+"; "+syncGlyph(c,header,semantic,absolute);
        }
        void clearShadows(){
            if(shadowHost!=null&&shadows!=null)shadowHost.getOverlay().remove(shadows);
            shadowHost=null;shadows=null;
        }
        String updateShadows(View root,View backing){
            // Only the separately owned, first-child shared backing is below all
            // glyphs. Never install a root-level foreground shadow as in T27.
            if(shadowStrength<=0){clearShadows();return "miuixShadow=off";}
            if(root==null||backing==null||entries.isEmpty()||!backing.isAttachedToWindow()
                    ||backing.getWindowToken()!=root.getWindowToken()
                    ||!(backing.getParent() instanceof ViewGroup parent)||parent.indexOfChild(backing)!=0){
                clearShadows();return "miuixShadow=off (no isolated backing)";
            }
            int[] origin=new int[2],pos=new int[2];backing.getLocationInWindow(origin);
            List<ShadowShape> list=new ArrayList<>();
            for(Map.Entry<View,Entry> item:entries.entrySet()){
                View v=item.getKey();Entry e=item.getValue();Edge edge=e.edge;
                if(!v.isShown()||edge.radii==null||(edge.fill!=null&&!visible(edge.fill)))continue;
                View a=v;boolean valid=true;
                while(a!=root){
                    if(a==null||a.getScaleX()!=1f||a.getScaleY()!=1f||a.getRotation()!=0f
                            ||a.getRotationX()!=0f||a.getRotationY()!=0f){valid=false;break;}
                    a=a.getParent() instanceof View p?p:null;
                }
                if(!valid)continue;
                v.getLocationInWindow(pos);
                RectF r=new RectF(edge.area);r.offset(pos[0]-origin[0],pos[1]-origin[1]);
                if(r.left<0||r.top<0||r.right>backing.getWidth()||r.bottom>backing.getHeight())continue;
                list.add(new ShadowShape(r,edge.radii,edge.density,e.toolbar,shadowStrength,edge.smoothing));
            }
            // Stable order avoids unnecessary shadow invalidations when the map is unchanged.
            list.sort((a,b)->{int y=Float.compare(a.area.top,b.area.top);return y!=0?y:Float.compare(a.area.left,b.area.left);});
            if(list.isEmpty()){clearShadows();return "miuixShadow=off (no shapes)";}
            if(shadowHost!=backing){clearShadows();shadowHost=backing;shadows=new Shadows();backing.getOverlay().add(shadows);}
            shadows.setBounds(0,0,backing.getWidth(),backing.getHeight());
            shadows.configure(list);
            return "miuixShadow=underlay/"+list.size()+"; shadowStrength="+shadowStrength;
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
                // Stock drawable may retain its circular outer fill. Only change the clip
                // on independently verified solid key backgrounds, not image or custom-outline keys.
                boolean safeClip=!imageFill&&!toolbar&&fill instanceof GradientDrawable
                        &&((GradientDrawable)fill).getShape()==GradientDrawable.RECTANGLE;
                float effective=e.applyClip(v,rect,radii,smoothing,safeClip);
                e.edge.style(effective,false);
                e.pass=pass;e.toolbar=toolbar;return true;
            }catch(Throwable ignored){return false;}
        }
        String end(View root){
            int keys=0,toolbar=0;
            Iterator<Map.Entry<View,Entry>> it=entries.entrySet().iterator();
            while(it.hasNext()){
                Map.Entry<View,Entry> item=it.next();Entry e=item.getValue();
                if(e.pass!=pass||!item.getKey().isAttachedToWindow()){
                    try{e.restoreClip(item.getKey());item.getKey().getOverlay().remove(e.edge);}catch(Throwable ignored){}
                    it.remove();
                }else if(e.toolbar)toolbar++;else keys++;
            }
            if(entries.isEmpty()||(shadowHost!=null&&!shadowHost.isAttachedToWindow()))clearShadows();
            int smoothKeys=0;for(Entry e:entries.values())if(e.ownedClip!=null)smoothKeys++;
            return "miuixKeys="+keys+"; miuixToolbar="+toolbar+"; continuousKeys="+smoothKeys+"; "+trailingStatus;
        }
        void clear(){
            clearShadows();restoreButton();
            for(Map.Entry<View,Entry> item:entries.entrySet())
                try{item.getValue().restoreClip(item.getKey());item.getKey().getOverlay().remove(item.getValue().edge);}catch(Throwable ignored){}
            entries.clear();
        }
    }
}
