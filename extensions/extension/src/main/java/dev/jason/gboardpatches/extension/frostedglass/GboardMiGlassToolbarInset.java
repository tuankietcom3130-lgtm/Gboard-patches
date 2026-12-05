/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.util.IdentityHashMap;
import java.util.Map;

/** Inset the contents of the measured keyboard toolbar, not the glass or the key grid. */
final class GboardMiGlassToolbarInset {
    private static final String HEADER = ".keyboard-header-area";
    private ViewGroup owned;
    private boolean relative;
    private int stockStart,stockEnd,stockTop,stockBottom,writtenStart,writtenEnd,writtenTop,writtenBottom;
    private ViewGroup iconRow;
    private final Map<View,int[]> margins=new IdentityHashMap<>();
    private final int[] rootLocation = new int[2];
    private final int[] headerLocation = new int[2];

    private int start(View v) { return relative ? v.getPaddingStart() : v.getPaddingLeft(); }
    private int end(View v) { return relative ? v.getPaddingEnd() : v.getPaddingRight(); }

    private void write(View v,int start,int end,int top,int bottom) {
        if(this.start(v)==start&&this.end(v)==end&&v.getPaddingTop()==top&&v.getPaddingBottom()==bottom)return;
        if(relative)v.setPaddingRelative(start,top,end,bottom);
        else v.setPadding(start,top,end,bottom);
    }
    // Preserve room for the original contents. Both vertical edges have a
    // quarter-height cap; combined extra padding never exceeds one third.
    static int[] verticalExtras(int height,int stockTop,int stockBottom,int top,int bottom) {
        int cap=Math.max(0,height/4);
        top=Math.max(0,Math.min(cap,top));bottom=Math.max(0,Math.min(cap,bottom));
        int budget=Math.max(0,Math.min(height/3,height/2-Math.max(0,stockTop)-Math.max(0,stockBottom)));
        if(top+bottom>budget){
            int total=top+bottom;
            top=(int)((long)top*budget/total);
            bottom=budget-top;
        }
        return new int[]{top,bottom};
    }
    private boolean iconOnly(View v,int max){
        if(v.getVisibility()!=View.VISIBLE||v.getWidth()<=0||v.getWidth()>max
            ||v.getHeight()<=0||v.getHeight()>max)return false;
        if(v instanceof ImageView)return true;
        return v instanceof ViewGroup g&&g.getChildCount()==1&&iconOnly(g.getChildAt(0),max);
    }
    private ViewGroup findIconRow(View v,int max){
        if(!(v instanceof ViewGroup g)||!v.isShown())return null;
        if(g instanceof LinearLayout l&&l.getOrientation()==LinearLayout.HORIZONTAL){
            int count=0;boolean ok=true;
            for(int i=0;i<l.getChildCount();i++){
                View c=l.getChildAt(i);
                if(c.getVisibility()!=View.VISIBLE)continue;
                if(!iconOnly(c,max)||!(c.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)){ok=false;break;}
                count++;
            }
            if(ok&&count>=2)return l;
        }
        for(int i=0;i<g.getChildCount();i++){
            ViewGroup row=findIconRow(g.getChildAt(i),max);
            if(row!=null)return row;
        }
        return null;
    }
    private void restoreMargins(){
        for(Map.Entry<View,int[]> e:margins.entrySet()){
            View v=e.getKey();int[] a=e.getValue();
            if(v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp){
                boolean changed=false;
                if(lp.getMarginStart()==a[2]&&a[0]!=a[2]){lp.setMarginStart(a[0]);changed=true;}
                if(lp.getMarginEnd()==a[3]&&a[1]!=a[3]){lp.setMarginEnd(a[1]);changed=true;}
                if(changed)v.setLayoutParams(lp);
            }
        }
        margins.clear();iconRow=null;
    }
    private String spacing(ViewGroup header,int dp,float density){
        if(dp==0){restoreMargins();return "0dp";}
        ViewGroup row=findIconRow(header,Math.round(80*density));
        if(row==null){restoreMargins();return "stock (no verified icon row)";}
        if(row!=iconRow){restoreMargins();iconRow=row;}
        java.util.ArrayList<View> list=new java.util.ArrayList<>();
        int width=0;
        for(int i=0;i<row.getChildCount();i++){
            View c=row.getChildAt(i);
            if(c.getVisibility()!=View.VISIBLE)continue;
            ViewGroup.MarginLayoutParams lp=(ViewGroup.MarginLayoutParams)c.getLayoutParams();
            int[] a=margins.get(c);
            int s=lp.getMarginStart(),e=lp.getMarginEnd();
            if(a==null){a=new int[]{s,e,s,e};margins.put(c,a);}
            else{if(s!=a[2])a[0]=s;if(e!=a[3])a[1]=e;}
            width+=c.getWidth()+a[0]+a[1];list.add(c);
        }
        int free=Math.max(0,row.getWidth()-row.getPaddingLeft()-row.getPaddingRight()-width);
        int gap=Math.min(Math.round(dp*density),free/Math.max(1,list.size()-1));
        for(int i=0;i<list.size();i++){
            View c=list.get(i);int[] a=margins.get(c);
            ViewGroup.MarginLayoutParams lp=(ViewGroup.MarginLayoutParams)c.getLayoutParams();
            a[2]=a[0]+(i==0?0:gap/2);a[3]=a[1]+(i==list.size()-1?0:gap-gap/2);
            if(lp.getMarginStart()!=a[2]||lp.getMarginEnd()!=a[3]){
                lp.setMarginStart(a[2]);lp.setMarginEnd(a[3]);c.setLayoutParams(lp);
            }
        }
        return gap+"px";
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

    String apply(View root,float[] radiiDp) { return apply(root,radiiDp,new int[]{4,4,4,0,0}); }
    String apply(View root, float[] radiiDp,int[] dp) {
        if (root == null || dp == null || dp.length != 5 || radiiDp == null || radiiDp.length != 4
                || !root.isShown() || !root.isAttachedToWindow() || root.getWidth() <= 0) {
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
            stockTop=writtenTop=header.getPaddingTop();
            stockBottom=writtenBottom=header.getPaddingBottom();
        } else {
            // Gboard may update stock padding when switching toolbar modes. Treat
            // only externally changed sides as a new baseline, never accumulate.
            if (start(header) != writtenStart) stockStart = start(header);
            if (end(header) != writtenEnd) stockEnd = end(header);
            if(header.getPaddingTop()!=writtenTop)stockTop=header.getPaddingTop();
            if(header.getPaddingBottom()!=writtenBottom)stockBottom=header.getPaddingBottom();
        }
        int cap=Math.max(0,header.getWidth()/10);
        int nextStart=Math.max(stockStart,Math.min(cap,stockStart+Math.round(dp[0]*density)));
        int nextEnd=Math.max(stockEnd,Math.min(cap,stockEnd+Math.round(dp[1]*density)));
        int[] vertical=verticalExtras(header.getHeight(),stockTop,stockBottom,
                Math.round(dp[2]*density),Math.round(dp[4]*density));
        int nextTop=stockTop+vertical[0],nextBottom=stockBottom+vertical[1];
        writtenStart=nextStart;writtenEnd=nextEnd;writtenTop=nextTop;writtenBottom=nextBottom;
        write(header,nextStart,nextEnd,nextTop,nextBottom);
        return "toolbarInset="+(nextStart-stockStart)+"/"+(nextEnd-stockEnd)+"/"+(nextTop-stockTop)
                +"px; toolbarBottom="+(nextBottom-stockBottom)+"px; iconSpacing="
                +spacing(header,dp[3],density)+"; header="+header.getClass().getSimpleName();
    }

    ViewGroup currentHeader() { return owned; }

    // Translation, clipboard and other expanded headers can move the toolbar
    // below the first 16dp of the keyboard. That top limit belongs to *padding*
    // ownership, not to optical effects. Do not relax the layout mutation.
    ViewGroup effectHeader(View root) {
        if(root==null||!root.isShown()||!root.isAttachedToWindow()||root.getWidth()<=0)return null;
        float density=root.getResources().getDisplayMetrics().density;
        root.getLocationInWindow(rootLocation);
        ViewGroup found=findEffectHeader(root,root,density,0,false);
        if(found!=null)return found;
        // Exact holder resource name is already used by SecondToolbarRuntime.
        return findEffectHeader(root,root,density,0,true);
    }
    private ViewGroup findEffectHeader(View v,View root,float density,int depth,boolean holder) {
        if(depth>24||!v.isShown()||!v.isAttachedToWindow()
                ||v.getWindowToken()!=root.getWindowToken())return null;
        if(v instanceof ViewGroup g){
            boolean match=HEADER.equals(v.getTag());
            if(holder){
                match=false;
                if(v.getId()!=View.NO_ID)try{
                    match="keyboard_header_view_holder".equals(v.getResources().getResourceEntryName(v.getId()));
                }catch(Throwable ignored){}
            }
            if(match&&g.getChildCount()>0&&v.getHeight()>0
                    &&v.getHeight()<=Math.round(192f*density)&&v.getWidth()>0){
                v.getLocationInWindow(headerLocation);
                int left=headerLocation[0]-rootLocation[0],top=headerLocation[1]-rootLocation[1];
                int right=root.getWidth()-left-v.getWidth();
                if(left>=0&&right>=0&&left<=Math.round(12f*density)
                        &&right<=Math.round(12f*density)&&top>=0
                        &&top+v.getHeight()<=root.getHeight())return g;
            }
            for(int i=0;i<g.getChildCount();i++){
                ViewGroup result=findEffectHeader(g.getChildAt(i),root,density,depth+1,holder);
                if(result!=null)return result;
            }
        }
        return null;
    }

    void clear() {
        restoreMargins();
        ViewGroup header = owned;
        owned = null;
        if (header == null || relative != header.isPaddingRelative()) return;
        int s = start(header), e = end(header);
        int t=header.getPaddingTop(),b=header.getPaddingBottom();
        write(header,s==writtenStart?stockStart:s,e==writtenEnd?stockEnd:e,
                t==writtenTop?stockTop:t,b==writtenBottom?stockBottom:b);
    }
}
