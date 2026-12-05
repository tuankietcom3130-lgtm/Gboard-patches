/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RuntimeShader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.RequiresApi;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Local optical overlay. Does not sample foreign windows or replace the key renderer. */
final class GboardMiuixGlassPaint {
    private final IdentityHashMap<View,Rim> overlays=new IdentityHashMap<>();
    private final IdentityHashMap<View,Boolean> live=new IdentityHashMap<>();
    void begin(){live.clear();}
    void put(View view,GboardFrostedGlassShape shape,boolean dark,boolean key){
        if(Build.VERSION.SDK_INT<33 || view==null || shape==null || shape.bounds.isEmpty()
                || !view.isAttachedToWindow() || !view.isShown())return;
        live.put(view,Boolean.TRUE);
        Rim rim=overlays.get(view);
        if(rim==null){
            rim=new Rim();overlays.put(view,rim);view.getOverlay().add(rim);
        }
        rim.configure(shape,view.getResources().getDisplayMetrics().density,dark,key);
    }
    String putPanel(View view,GboardFrostedGlassShape shape,boolean dark){
        if(view==null||shape==null)return "unavailable";
        // Draw above sibling keyboard and OEM bottom views, not on their backing child.
        if(view.getParent() instanceof ViewGroup parent&&parent.isAttachedToWindow()
                &&parent.getWindowToken()==view.getWindowToken()&&parent.isShown()
                &&view.getMatrix().isIdentity()){
            int[] a=new int[2],b=new int[2];
            view.getLocationInWindow(a);parent.getLocationInWindow(b);
            Rect box=new Rect(shape.bounds);box.offset(a[0]-b[0],a[1]-b[1]);
            if(box.left>=0&&box.top>=0&&box.right<=parent.getWidth()&&box.bottom<=parent.getHeight()){
                put(parent,GboardFrostedGlassShape.rounded(box,shape.topLeft,shape.topRight,
                        shape.bottomLeft,shape.bottomRight),dark,false);
                return "parent-overlay";
            }
        }
        put(view,shape,dark,false);return "view-overlay";
    }
    void finish(){
        Iterator<Map.Entry<View,Rim>> it=overlays.entrySet().iterator();
        while(it.hasNext()){
            Map.Entry<View,Rim> e=it.next();
            if(live.containsKey(e.getKey()))continue;
            try{e.getKey().getOverlay().remove(e.getValue());}catch(Throwable ignored){}
            it.remove();
        }
        live.clear();
    }
    void clear(){begin();finish();}
    int count(){return overlays.size();}

    private static final class Rim extends Drawable {
        private GboardFrostedGlassShape shape;
        private float density;
        private boolean dark,key;
        private Paint[] paints;
        private Path edgePath;
        private final Paint separator=new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean failed;
        void configure(GboardFrostedGlassShape next,float d,boolean night,boolean keycap){
            if(shape!=null&&shape.sameGeometry(next)&&density==d&&dark==night&&key==keycap)return;
            shape=next;density=d;dark=night;key=keycap;paints=null;failed=false;
            edgePath=next.path(-next.bounds.left,-next.bounds.top);
            setBounds(next.bounds);invalidateSelf();
        }
        @Override public void draw(Canvas canvas){
            if(shape==null||!canvas.isHardwareAccelerated()||Build.VERSION.SDK_INT<33)return;
            int save=canvas.save();
            try{
                Rect r=getBounds();
                canvas.translate(r.left,r.top);
                if(!key&&edgePath!=null){
                    // Local adaptation: a fine inner outline remains visible over white
                    // backgrounds where pure additive light cannot increase brightness.
                    canvas.clipPath(edgePath);
                    separator.setStyle(Paint.Style.STROKE);
                    separator.setStrokeWidth(Math.max(1f,1.25f*density));
                    separator.setColor(dark?Color.argb(42,255,255,255):Color.argb(50,0,0,0));
                    canvas.drawPath(edgePath,separator);
                }
                if(!failed){
                    try{
                        if(paints==null)paints=Api33.paints(shape,density,dark,key);
                        for(Paint paint:paints)canvas.drawRect(0,0,r.width(),r.height(),paint);
                    }catch(Throwable t){
                        failed=true;Log.w(GboardMiGlassStatus.TAG,"MiuixGlassEdge shader unavailable",t);
                    }
                }
            }finally{canvas.restoreToCount(save);}
        }
        @Override public void setAlpha(int alpha){}
        @Override public void setColorFilter(ColorFilter filter){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    @RequiresApi(33)
    private static final class Api33 {
        // A keyboard has many identical key sizes. Share immutable configured paint
        // instances across those keys; don't compile a new AGSL program on every frame.
        private static final LinkedHashMap<String,Paint[]> CACHE=new LinkedHashMap<>(32,.75f,true);
        private static Paint make(RuntimeShader shader){
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setShader(shader);p.setBlendMode(BlendMode.PLUS);return p;
        }
        private static void silhouette(RuntimeShader s,GboardFrostedGlassShape shape){
            float w=shape.bounds.width(),h=shape.bounds.height(),max=Math.min(w,h)*.5f;
            s.setFloatUniform("in_size",w,h);
            s.setFloatUniform("in_radii",Math.min(max,shape.topLeft),Math.min(max,shape.topRight),
                    Math.min(max,shape.bottomRight),Math.min(max,shape.bottomLeft));
            // The cross-window blur is clipped to an Android rounded rect, not a
            // continuous SDF mask. Match that silhouette instead of leaving a rim seam.
            s.setFloatUniform("in_smoothing",0f);
        }
        private static void light(RuntimeShader s,String name,String color,float x,float y,float z,float a){
            float dx=x-.5f,dy=y-.7f,dz=z;
            float n=Math.max(1e-6f,(float)Math.sqrt(dx*dx+dy*dy+dz*dz));
            s.setFloatUniform(name,dx/n,dy/n,dz/n,a);
            s.setFloatUniform(color,1f,1f,1f,0f);
        }
        static Paint[] paints(GboardFrostedGlassShape shape,float density,boolean dark,boolean key){
            String k=shape.bounds.width()+":"+shape.bounds.height()+":"+Arrays.toString(shape.pathRadii())
                    +":"+density+":"+dark+":"+key;
            Paint[] hit=CACHE.get(k);if(hit!=null)return hit;
            float w=shape.bounds.width(),h=shape.bounds.height(),half=Math.min(w,h)*.5f;
            RuntimeShader rim=new RuntimeShader(GboardMiuixGlassShaders.FUSED);
            silhouette(rim,shape);
            // GlassStyles.CommonMediumRegularLowLight/Dark and CommonSmallRegular.
            float edge=Math.min(half,Math.max(1f,(key?18f:60f)*density/3f));
            rim.setFloatUniform("in_rimEdge",edge,key?1.6f:4f,key?.65f:1f,0f);
            rim.setFloatUniform("in_lightDir",key?-.5f:-.4f,key?.5f:.6f,key?0f:-.8f,
                    (key?.3f:1.4f)*(float)Math.PI);
            rim.setFloatUniform("in_lightAmt",key?1.1f:dark?2.4f:1.4f,key?.5f:dark?1.6f:.8f,0f,0f);
            float c=dark?.06f:.9f; // own surface colour, not a sampled backdrop
            rim.setFloatUniform("in_surface",c,c,c,1f);
            // The upstream fused pass uses both sets of uniforms in one program.
            RuntimeShader stroke=rim;
            stroke.setFloatUniform("in_halfViewFloor",(float)Math.floor(w*.5f),(float)Math.floor(h*.5f));
            stroke.setFloatUniform("in_strokeBand",Math.min(half,.8f*density+.5f),1.2f*density+.5f);
            stroke.setFloatUniform("in_strokeColor",1f,1f,1f,key?.05f:.1f);
            stroke.setFloatUniform("in_strokeAlpha",key?.65f:1f);
            // GlassEdgeStrokes.MiddleLight/Dark and SmallLight/Dark.
            light(stroke,"in_light1","in_light1Color",.2f,.5f,0f,key?.6f:dark?.4f:.5f);
            light(stroke,"in_light2","in_light2Color",key?.5f:.7f,key?.95f:.8f,
                    key?(dark?-.36f:-.5f):0f,key?(dark?.25f:.35f):dark?.2f:.3f);
            Paint[] made={make(rim)};
            CACHE.put(k,made);
            if(CACHE.size()>64){Iterator<String> it=CACHE.keySet().iterator();it.next();it.remove();}
            return made;
        }
    }
}
