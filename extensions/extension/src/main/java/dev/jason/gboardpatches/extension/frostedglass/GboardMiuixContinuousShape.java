// Copyright 2026, compose-miuix-ui contributors (SDF mathematics).
// SPDX-License-Identifier: Apache-2.0
package dev.jason.gboardpatches.extension.frostedglass;

import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

/**
 * Android outline adapter for MaterialAgsl.SilhouetteSdf at
 * compose-miuix-ui/miuix@d15a2e270566cab3c5348e2439f9404f3a00681a.
 * The SDF math and constants are a direct CPU translation. The contour
 * sampling is new View interop (not an upstream Compose rendering pass).
 */
final class GboardMiuixContinuousShape {
    private GboardMiuixContinuousShape(){}
    private static final double TILE_SCALE=1.5286649465560913;
    private static final int STEPS=32;
    private static double sdf(double x,double y,double r,double tile,double smoothing){
        // p - b = (-x,-y) in one folded corner.
        double dx=r-x,dy=r-y;
        double box=Math.min(Math.max(dx,dy),0.0)+Math.hypot(Math.max(dx,0),Math.max(dy,0))-r;
        if(smoothing<=.001||tile<=0)return box;
        double qx=Math.max(0,(tile-x)/tile),qy=Math.max(0,(tile-y)/tile);
        double hi=Math.max(qx,qy);
        double ratio=hi==0?0:Math.max(0,Math.min(1,Math.min(qx,qy)/hi));
        double fit=((((-.7391197269*ratio+2.4034927648)*ratio-2.4907319173)*ratio+.4768708960)*ratio+.4747847594);
        double len=Math.hypot(qx,qy);
        double distBase=(len+1)-1/(1-ratio*ratio*Math.max(0,Math.min(1,len))*fit);
        double continuous=Math.min(Math.max(tile-x,tile-y),0)+tile*(distBase-1);
        return box+(continuous-box)*smoothing;
    }
    static boolean diverges(RectF area,float[] r,float smoothing){
        if(smoothing<=.001f||area.isEmpty())return false;
        float half=Math.min(area.width(),area.height())*.5f;
        for(int i=0;i<8;i+=2){
            float radius=Math.min(half,r[i]);
            if(radius>=.5f&&half-radius>1f)return true;
        }
        return false;
    }
    static Path path(RectF area,float[] r,float smoothing){
        Path p=new Path();
        if(!diverges(area,r,smoothing)){p.addRoundRect(area,r,Path.Direction.CW);return p;}
        float half=Math.min(area.width(),area.height())*.5f;
        // TR -> BR -> BL -> TL, each quarter traced clockwise.
        boolean first=true;
        for(int corner:new int[]{1,2,3,0}){
            double radius=Math.max(0,Math.min(half,r[corner*2]));
            boolean cont=radius>=.5&&half-radius>1;
            double tile=cont?Math.min(TILE_SCALE*radius,half):radius;
            boolean reverse=corner==2||corner==0;
            for(int j=0;j<=STEPS;j++){
                double t=(reverse?STEPS-j:j)*Math.PI/(2*STEPS);
                double sx=Math.sin(t),sy=Math.cos(t),x=0,y=0;
                if(radius>0){
                    if(!cont){x=radius-radius*sx;y=radius-radius*sy;}
                    else if(j==0||j==STEPS){x=tile*(1-sx);y=tile*(1-sy);}
                    else{
                        double lo=0,high=tile/Math.max(sx,sy);
                        for(int k=0;k<18;k++){
                            double mid=(lo+high)*.5;
                            if(sdf(tile-mid*sx,tile-mid*sy,radius,tile,smoothing)>0)high=mid;
                            else lo=mid;
                        }
                        x=Math.max(0,tile-(lo+high)*.5*sx);
                        y=Math.max(0,tile-(lo+high)*.5*sy);
                    }
                }
                float px=(float)((corner==1||corner==2)?area.right-x:area.left+x);
                float py=(float)((corner==2||corner==3)?area.bottom-y:area.top+y);
                if(first){p.moveTo(px,py);first=false;}else p.lineTo(px,py);
            }
        }
        p.close();
        return p;
    }
    /** API 33+ only: a path outline must be clip-capable before ownership changes. */
    static final class Provider extends ViewOutlineProvider{
        final Path path;
        final RectF area;
        final float[] radii;
        final float smoothing;
        Provider(RectF area,float[] r,float s){
            this.area=new RectF(area);radii=r.clone();smoothing=s;
            path=GboardMiuixContinuousShape.path(area,r,s);
        }
        boolean supported(){
            if(Build.VERSION.SDK_INT<33)return false;
            try{Outline o=new Outline();o.setPath(path);return o.canClip();}
            catch(Throwable ignored){return false;}
        }
        @Override public void getOutline(View view,Outline o){
            if(Build.VERSION.SDK_INT>=33){o.setPath(path);o.setAlpha(1f);}
            else o.setEmpty();
        }
    }
}
