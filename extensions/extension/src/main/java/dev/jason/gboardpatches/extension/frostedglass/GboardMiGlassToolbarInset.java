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
    private View verticalSlot,verticalRoot,verticalHeader;
    private int stockMarginTop,stockMarginBottom,writtenMarginTop,writtenMarginBottom;
    private int beforeRoot,beforeHeader,beforeBody,expectedGrowth,requestedTop,requestedBottom;
    private View verticalBody;
    private View rejectedRoot;
    private int rejectedTop,rejectedBottom;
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
        View v=verticalSlot;verticalSlot=null;verticalRoot=null;verticalHeader=null;verticalBody=null;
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
    private String expandVertical(View root,ViewGroup header,int top,int bottom){
        if(top==0&&bottom==0){clearVertical();rejectedRoot=null;return "0/0px";}
        if(rejectedRoot==root&&rejectedTop==top&&rejectedBottom==bottom)return "stock (growth verification failed)";
        if(verticalSlot!=null&&(verticalRoot!=root||verticalHeader!=header
                ||requestedTop!=top||requestedBottom!=bottom))clearVertical();
        if(verticalSlot!=null){
            if(!(verticalSlot.getLayoutParams() instanceof LinearLayout.LayoutParams p)
                    ||p.topMargin!=writtenMarginTop||p.bottomMargin!=writtenMarginBottom){
                clearVertical();return "stock (outer margins changed by Gboard)";
            }
            if(verticalSlot.isLayoutRequested()||root.isLayoutRequested())return "pending "+top+"/"+bottom+"px";
            if(Math.abs(root.getHeight()-beforeRoot-expectedGrowth)>2
                    ||header.getHeight()<beforeHeader-1
                    ||verticalBody==null||verticalBody.getHeight()<beforeBody-1){
                rejectedRoot=root;rejectedTop=top;rejectedBottom=bottom;clearVertical();
                return "stock (growth verification failed)";
            }
            return "expanded "+top+"/"+bottom+"px";
        }
        View body=findBody(root);
        if(body==null)return "stock (body not identified)";
        View slot=header;
        while(slot!=root&&slot.getParent() instanceof ViewGroup parent){
            if(parent instanceof LinearLayout stack&&stack.getOrientation()==LinearLayout.VERTICAL
                    &&slot.getLayoutParams() instanceof LinearLayout.LayoutParams p&&p.weight==0f
                    &&p.height!=ViewGroup.LayoutParams.MATCH_PARENT){
                // Require a separate body in this same vertical stack, and no weighted
                // child that could lose height instead of the keyboard gaining height.
                boolean separate=false,weights=false;
                for(int i=0;i<stack.getChildCount();i++){
                    View child=stack.getChildAt(i);
                    if(child!=slot&&findBody(child)==body)separate=true;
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
                if(separate&&!weights&&wrap){
                    verticalSlot=slot;verticalRoot=root;verticalHeader=header;verticalBody=body;
                    stockMarginTop=p.topMargin;stockMarginBottom=p.bottomMargin;
                    beforeRoot=root.getHeight();beforeHeader=header.getHeight();beforeBody=body.getHeight();
                    requestedTop=top;requestedBottom=bottom;expectedGrowth=top+bottom;
                    writtenMarginTop=stockMarginTop+top;writtenMarginBottom=stockMarginBottom+bottom;
                    p.topMargin=writtenMarginTop;p.bottomMargin=writtenMarginBottom;slot.setLayoutParams(p);
                    return "pending "+top+"/"+bottom+"px";
                }
            }
            // Only ascend through a wrapper with the same measured header bounds.
            if(parent==root||parent.getWidth()!=header.getWidth()
                    ||Math.abs(parent.getHeight()-header.getHeight())>2)break;
            slot=parent;
        }
        return "stock (no verified wrap-content header stack: "+chain(header,root)+")";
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
            clear();
            return "toolbarInset=stock (header not measured)";
        }
        if (owned != header || relative != header.isPaddingRelative()) {
            clear();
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
        restoreMargins();
        clearVertical();
        ViewGroup header = owned;
        owned = null;
        if (header == null || relative != header.isPaddingRelative()) return;
        int s = start(header), e = end(header);
        write(header,s==writtenStart?stockStart:s,e==writtenEnd?stockEnd:e);
    }
}
