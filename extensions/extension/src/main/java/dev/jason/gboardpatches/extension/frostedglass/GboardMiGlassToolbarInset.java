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
    private int stockStart,stockEnd,writtenStart,writtenEnd;
    private View verticalSlot,verticalRoot,verticalBody;
    private int stockMarginTop,stockMarginBottom,writtenMarginTop,writtenMarginBottom;
    private int beforeRoot,beforeSlot,beforeBody,expectedGrowth,requestedTop,requestedBottom;
    private int stableSlotHeight,stableWidth;
    private boolean verifyPending;
    private View rejectedRoot;
    private int rejectedWidth,rejectedTop,rejectedBottom;
    private String verticalStatus="stock";
    private ViewGroup iconRow;
    private final Map<View,int[]> margins=new IdentityHashMap<>();
    private final int[] rootLocation = new int[2];
    private final int[] headerLocation = new int[2];

    private int start(View v) { return relative ? v.getPaddingStart() : v.getPaddingLeft(); }
    private int end(View v) { return relative ? v.getPaddingEnd() : v.getPaddingRight(); }

    private void write(View v,int start,int end) {
        if(this.start(v)==start&&this.end(v)==end)return;
        if(relative)v.setPaddingRelative(start,v.getPaddingTop(),end,v.getPaddingBottom());
        else v.setPadding(start,v.getPaddingTop(),end,v.getPaddingBottom());
    }
    private View findBody(View v){
        if(!v.isShown())return null;
        if(v.getTag() instanceof String tag&&tag.contains(".keyboard-body-area"))return v;
        if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
            View found=findBody(group.getChildAt(i));if(found!=null)return found;
        }
        return null;
    }
    private void clearVertical(){
        View v=verticalSlot;verticalSlot=null;verticalRoot=null;verticalBody=null;verifyPending=false;
        if(v!=null&&v.getLayoutParams() instanceof LinearLayout.LayoutParams p){
            boolean change=false;
            if(p.topMargin==writtenMarginTop&&p.topMargin!=stockMarginTop){p.topMargin=stockMarginTop;change=true;}
            if(p.bottomMargin==writtenMarginBottom&&p.bottomMargin!=stockMarginBottom){p.bottomMargin=stockMarginBottom;change=true;}
            if(change)v.setLayoutParams(p);
        }
        verticalStatus="stock";
    }
    private String chain(View v,View root){
        StringBuilder out=new StringBuilder();
        for(int i=0;v!=null&&i<8;i++){
            if(i>0)out.append("/");
            out.append(v.getClass().getSimpleName());
            if(v==root)break;
            v=v.getParent() instanceof View p?p:null;
        }
        return out.toString();
    }
    private boolean contains(View v,View ancestor){
        for(View x=v;x!=null;x=x.getParent() instanceof View p?p:null)if(x==ancestor)return true;
        return false;
    }
    private View findSlot(View root,View header,View body){
        View slot=header;
        while(slot!=root&&slot.getParent() instanceof ViewGroup parent){
            if(parent instanceof LinearLayout stack&&stack.getOrientation()==LinearLayout.VERTICAL
                    &&slot.getLayoutParams() instanceof LinearLayout.LayoutParams p&&p.weight==0f
                    &&p.height!=ViewGroup.LayoutParams.MATCH_PARENT){
                boolean separate=false,weights=false;
                for(int i=0;i<stack.getChildCount();i++){
                    View child=stack.getChildAt(i);
                    if(child!=slot&&contains(body,child))separate=true;
                    if(child.getLayoutParams() instanceof LinearLayout.LayoutParams lp&&lp.weight!=0f)weights=true;
                }
                boolean wrap=true;View a=stack;
                while(true){
                    ViewGroup.LayoutParams lp=a.getLayoutParams();
                    if(lp==null||lp.height!=ViewGroup.LayoutParams.WRAP_CONTENT){wrap=false;break;}
                    if(a==root)break;
                    if(!(a.getParent() instanceof View next)){wrap=false;break;}
                    a=next;
                }
                if(separate&&!weights&&wrap)return slot;
            }
            if(parent==root||parent.getWidth()!=header.getWidth()
                    ||Math.abs(parent.getHeight()-header.getHeight())>2)break;
            slot=parent;
        }
        return null;
    }
    private String reject(View root,int top,int bottom,String reason){
        rejectedRoot=root;rejectedWidth=root.getWidth();rejectedTop=top;rejectedBottom=bottom;
        clearVertical();return "stock ("+reason+")";
    }
    private String expandVertical(View root,ViewGroup header,int top,int bottom){
        if(top==0&&bottom==0){clearVertical();rejectedRoot=null;stableSlotHeight=0;return "0/0px";}
        if(rejectedRoot==root&&rejectedWidth==root.getWidth()&&rejectedTop==top&&rejectedBottom==bottom)
            return "stock (outer layout rejected for this configuration)";
        if(verticalRoot!=null&&(verticalRoot!=root||stableWidth!=root.getWidth())){
            clearVertical();stableSlotHeight=0;
        }
        // Never restore and reapply while the suggestion/toolbar hierarchy is in flux.
        if(root.isLayoutRequested()||header.isLayoutRequested())return "pending-layout";
        View body=findBody(root);
        if(body==null||body.getHeight()<=0||body.isLayoutRequested())return "pending-body";
        View slot=verticalSlot!=null&&contains(header,verticalSlot)&&contains(verticalSlot,root)
                ?verticalSlot:findSlot(root,header,body);
        if(slot==null)return reject(root,top,bottom,"no verified wrap-content header stack: "+chain(header,root));
        if(verticalSlot!=null&&verticalSlot!=slot){
            // A different mode may replace the entire header. Its previous holder
            // must be gone before moving ownership, otherwise margins could double.
            if(verticalSlot.isShown()&&contains(verticalSlot,root))
                return reject(root,top,bottom,"multiple active header holders");
            clearVertical();
            if(root.isLayoutRequested())return "pending-holder";
        }
        if(!(slot.getLayoutParams() instanceof LinearLayout.LayoutParams p)||slot.getHeight()<=0)
            return "pending-holder";
        if(verticalSlot!=null){
            if(p.topMargin!=writtenMarginTop||p.bottomMargin!=writtenMarginBottom)
                return reject(root,top,bottom,"outer margins changed by Gboard");
            if(slot.isLayoutRequested())return "pending-layout";
            if(verifyPending){
                // Verify only the layout requested by our own margin write, and
                // only when the same content dimensions still identify that layout.
                // Do not compare every subsequent candidate update against an old root.
                boolean sameContent=verticalBody==body&&slot.getHeight()==beforeSlot
                        &&body.getHeight()==beforeBody;
                if(sameContent&&Math.abs(root.getHeight()-beforeRoot-expectedGrowth)>2)
                    return reject(root,top,bottom,"growth verification failed");
                if(verticalBody==body&&body.getHeight()<beforeBody-2)
                    return reject(root,top,bottom,"key body was compressed");
                verifyPending=false;
            }
        }else{
            verticalSlot=slot;verticalRoot=root;verticalBody=body;stableWidth=root.getWidth();
            stockMarginTop=writtenMarginTop=p.topMargin;stockMarginBottom=writtenMarginBottom=p.bottomMargin;
        }
        float density=root.getResources().getDisplayMetrics().density;
        int h=slot.getHeight();
        int band=Math.round(16f*density);
        // Keep the outer height equal to the largest normal header seen in this
        // configuration, using only extra bottom margin; do not force child height.
        // A much taller expanded menu is a different layout, not a new baseline.
        if(stableSlotHeight==0||Math.abs(h-stableSlotHeight)>band)stableSlotHeight=h;
        else stableSlotHeight=Math.max(stableSlotHeight,h);
        int reserve=Math.max(0,Math.min(band,stableSlotHeight-h));
        int nextTop=stockMarginTop+top,nextBottom=stockMarginBottom+bottom+reserve;
        requestedTop=top;requestedBottom=bottom;
        if(p.topMargin!=nextTop||p.bottomMargin!=nextBottom){
            beforeRoot=root.getHeight();beforeSlot=h;beforeBody=body.getHeight();verticalBody=body;
            expectedGrowth=(nextTop-p.topMargin)+(nextBottom-p.bottomMargin);
            writtenMarginTop=nextTop;writtenMarginBottom=nextBottom;
            verifyPending=true;
            p.topMargin=nextTop;p.bottomMargin=nextBottom;slot.setLayoutParams(p);
            return "pending "+top+"/"+bottom+"px";
        }
        return "stable "+top+"/"+bottom+"px; headerReserve="+reserve+"px";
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
                    && top <= Math.round(48f * density)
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
            // Header replacement is transient; keep the existing outer slot until
            // a measured replacement is available. Never bounce the margins to zero.
            if(verticalRoot==root)return "toolbarOuter=pending-header";
            clear();
            return "toolbarInset=stock (header not measured)";
        }
        if (owned != header || relative != header.isPaddingRelative()) {
            clearHorizontal();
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
        int cap=Math.max(0,header.getWidth()/10);
        int nextStart=Math.max(stockStart,Math.min(cap,stockStart+Math.round(dp[0]*density)));
        int nextEnd=Math.max(stockEnd,Math.min(cap,stockEnd+Math.round(dp[1]*density)));
        writtenStart=nextStart;writtenEnd=nextEnd;
        write(header,nextStart,nextEnd);
        verticalStatus=expandVertical(root,header,Math.round(dp[2]*density),Math.round(dp[4]*density));
        return "toolbarInset="+(nextStart-stockStart)+"/"+(nextEnd-stockEnd)+"px"
                +"; toolbarOuter="+verticalStatus+"; iconSpacing="+spacing(header,dp[3],density)
                +"; header="+header.getClass().getSimpleName();
    }

    void clear() {
        clearHorizontal();clearVertical();stableSlotHeight=0;stableWidth=0;
    }
    private void clearHorizontal() {
        restoreMargins();
        ViewGroup header = owned;
        owned = null;
        if (header == null || relative != header.isPaddingRelative()) return;
        int s = start(header), e = end(header);
        write(header,s==writtenStart?stockStart:s,e==writtenEnd?stockEnd:e);
    }
}
