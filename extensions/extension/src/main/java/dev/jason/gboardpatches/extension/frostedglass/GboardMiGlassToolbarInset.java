/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/** Inset the contents of the measured keyboard toolbar, not the glass or the key grid. */
final class GboardMiGlassToolbarInset {
    private static final String HEADER = ".keyboard-header-area";
    private ViewGroup owned;
    // ABC and symbols may have different, still-attached header instances. Preserve
    // each one's stock baseline and applied insets until it actually leaves the tree.
    private final Map<ViewGroup,HeaderState> headers=new IdentityHashMap<>();
    private HeaderState active;
    private boolean layoutWritten;
    private long lastDeferred=-1000L;
    private long serial;
    private static final class HeaderState {
        final boolean relative;
        final Map<View,MarginState> margins=new IdentityHashMap<>();
        int stockStart,stockEnd,stockTop,stockBottom,writtenStart,writtenEnd,writtenTop,writtenBottom;
        long used;
        HeaderState(View v){
            relative=v.isPaddingRelative();
            stockStart=writtenStart=start(v);
            stockEnd=writtenEnd=end(v);
            stockTop=writtenTop=v.getPaddingTop();
            stockBottom=writtenBottom=v.getPaddingBottom();
        }
        int start(View v){return relative?v.getPaddingStart():v.getPaddingLeft();}
        int end(View v){return relative?v.getPaddingEnd():v.getPaddingRight();}
    }
    private static final class MarginState {
        final ViewGroup parent;
        final int[] values;
        MarginState(ViewGroup p,int s,int e){parent=p;values=new int[]{s,e,s,e};}
    }
    private final int[] rootLocation = new int[2];
    private final int[] headerLocation = new int[2];

    private void write(View v,HeaderState state,int start,int end,int top,int bottom,boolean live) {
        if(state.start(v)==start&&state.end(v)==end&&v.getPaddingTop()==top&&v.getPaddingBottom()==bottom)return;
        if(state.relative)v.setPaddingRelative(start,top,end,bottom);
        else v.setPadding(start,top,end,bottom);
        if(live)layoutWritten=true;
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
    private void restoreMargin(View v,MarginState saved,boolean live){
        int[] a=saved.values;
        if(v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp){
            boolean changed=false;
            if(lp.getMarginStart()==a[2]&&a[0]!=a[2]){lp.setMarginStart(a[0]);changed=true;}
            if(lp.getMarginEnd()==a[3]&&a[1]!=a[3]){lp.setMarginEnd(a[1]);changed=true;}
            if(changed){v.setLayoutParams(lp);if(live)layoutWritten=true;}
        }
    }
    private void restoreMargins(HeaderState state,boolean live){
        for(Map.Entry<View,MarginState> e:state.margins.entrySet())
            restoreMargin(e.getKey(),e.getValue(),live&&e.getKey().isShown());
        state.margins.clear();
    }
    private String spacing(ViewGroup header,HeaderState state,int dp,float density){
        if(dp==0){restoreMargins(state,true);return "0dp";}
        // A temporarily invisible or unmeasured row is not a release signal.
        Iterator<Map.Entry<View,MarginState>> it=state.margins.entrySet().iterator();
        while(it.hasNext()){
            Map.Entry<View,MarginState> e=it.next();
            if(e.getKey().getParent()!=e.getValue().parent||!e.getKey().isAttachedToWindow()){
                restoreMargin(e.getKey(),e.getValue(),false);it.remove();
            }
        }
        ViewGroup row=findIconRow(header,Math.round(80*density));
        if(row==null)return "held (row transition)";
        java.util.ArrayList<View> list=new java.util.ArrayList<>();
        int width=0;
        for(int i=0;i<row.getChildCount();i++){
            View c=row.getChildAt(i);
            if(c.getVisibility()!=View.VISIBLE)continue;
            ViewGroup.MarginLayoutParams lp=(ViewGroup.MarginLayoutParams)c.getLayoutParams();
            MarginState saved=state.margins.get(c);
            int st=lp.getMarginStart(),en=lp.getMarginEnd();
            if(saved==null){saved=new MarginState(row,st,en);state.margins.put(c,saved);}
            int[] a=saved.values;
            if(st!=a[2])a[0]=st;if(en!=a[3])a[1]=en;
            width+=c.getWidth()+a[0]+a[1];list.add(c);
        }
        int free=Math.max(0,row.getWidth()-row.getPaddingLeft()-row.getPaddingRight()-width);
        int gap=Math.min(Math.round(dp*density),free/Math.max(1,list.size()-1));
        for(int k=0;k<list.size();k++){
            View c=list.get(k);int[] a=state.margins.get(c).values;
            ViewGroup.MarginLayoutParams lp=(ViewGroup.MarginLayoutParams)c.getLayoutParams();
            a[2]=a[0]+(k==0?0:gap/2);a[3]=a[1]+(k==list.size()-1?0:gap-gap/2);
            if(lp.getMarginStart()!=a[2]||lp.getMarginEnd()!=a[3]){
                lp.setMarginStart(a[2]);lp.setMarginEnd(a[3]);c.setLayoutParams(lp);layoutWritten=true;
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

    private void restoreHeader(ViewGroup header,HeaderState state){
        restoreMargins(state,false);
        if(state.relative!=header.isPaddingRelative())return;
        int st=state.start(header),en=state.end(header),t=header.getPaddingTop(),b=header.getPaddingBottom();
        write(header,state,st==state.writtenStart?state.stockStart:st,
                en==state.writtenEnd?state.stockEnd:en,t==state.writtenTop?state.stockTop:t,
                b==state.writtenBottom?state.stockBottom:b,false);
    }

    private void pruneHeaders(){
        Iterator<Map.Entry<ViewGroup,HeaderState>> it=headers.entrySet().iterator();
        while(it.hasNext()){
            Map.Entry<ViewGroup,HeaderState> e=it.next();
            ViewGroup v=e.getKey();
            if(!v.isAttachedToWindow()||!HEADER.equals(v.getTag())||v.isPaddingRelative()!=e.getValue().relative){
                restoreHeader(v,e.getValue());it.remove();
                if(v==owned){owned=null;active=null;}
            }
        }
        // Bound retained headers, including hidden alternatives, within one IME session.
        while(headers.size()>8){
            ViewGroup oldest=null;long stamp=Long.MAX_VALUE;
            for(Map.Entry<ViewGroup,HeaderState> e:headers.entrySet()){
                if(e.getKey()!=owned&&!e.getKey().isShown()&&e.getValue().used<stamp){
                    oldest=e.getKey();stamp=e.getValue().used;
                }
            }
            if(oldest==null)break;
            restoreHeader(oldest,headers.remove(oldest));
        }
    }

    String apply(View root,float[] radiiDp) {return apply(root,radiiDp,new int[]{4,4,4,0,0});}
    String apply(View root,float[] radiiDp,int[] dp){
        if(dp==null||dp.length!=5||radiiDp==null||radiiDp.length!=4){
            clear();return "toolbarInset=stock";
        }
        pruneHeaders();
        if(root==null||!root.isShown()||!root.isAttachedToWindow()||root.getWidth()<=0)
            return "toolbarInset=held (root transition)";
        float density=root.getResources().getDisplayMetrics().density;
        root.getLocationInWindow(rootLocation);
        ViewGroup header=find(root,root,density);
        if(header==null){
            // Do not reset padding during a one-frame unmeasured header/layout change.
            owned=null;active=null;return "toolbarInset=held (header transition)";
        }
        owned=header;
        HeaderState h=headers.get(header);
        if(h==null){h=new HeaderState(header);headers.put(header,h);}
        active=h;h.used=++serial;
        if(h.start(header)!=h.writtenStart)h.stockStart=h.start(header);
        if(h.end(header)!=h.writtenEnd)h.stockEnd=h.end(header);
        if(header.getPaddingTop()!=h.writtenTop)h.stockTop=header.getPaddingTop();
        if(header.getPaddingBottom()!=h.writtenBottom)h.stockBottom=header.getPaddingBottom();
        int cap=Math.max(0,header.getWidth()/10);
        int nextStart=Math.max(h.stockStart,Math.min(cap,h.stockStart+Math.round(dp[0]*density)));
        int nextEnd=Math.max(h.stockEnd,Math.min(cap,h.stockEnd+Math.round(dp[1]*density)));
        int[] vertical=verticalExtras(header.getHeight(),h.stockTop,h.stockBottom,
                Math.round(dp[2]*density),Math.round(dp[4]*density));
        int nextTop=h.stockTop+vertical[0],nextBottom=h.stockBottom+vertical[1];
        h.writtenStart=nextStart;h.writtenEnd=nextEnd;h.writtenTop=nextTop;h.writtenBottom=nextBottom;
        write(header,h,nextStart,nextEnd,nextTop,nextBottom,true);
        String gap=spacing(header,h,dp[3],density);
        return "toolbarInset="+(nextStart-h.stockStart)+"/"+(nextEnd-h.stockEnd)+"/"+(nextTop-h.stockTop)
                +"px; toolbarBottom="+(nextBottom-h.stockBottom)+"px; iconSpacing="+gap
                +"; header="+header.getClass().getSimpleName()+"; toolbarStable="+headers.size();
    }

    // Padding/margin setters request another measure/layout. Do not present the
    // old child positions between that request and the next traversal. Limit to
    // one skipped frame per 96ms, never wait on native blur or an invisible header.
    boolean deferPendingLayoutFrame(){
        boolean changed=layoutWritten;layoutWritten=false;
        if(!changed||owned==null||active==null||!owned.isShown()||!owned.isLayoutRequested())return false;
        long now=SystemClock.uptimeMillis();
        if(now-lastDeferred<96L)return false;
        lastDeferred=now;
        return true;
    }

    ViewGroup currentHeader() { return owned; }

    // Translation, clipboard and other expanded headers can move the toolbar
    // below the first 16dp of the keyboard. That top limit belongs to *padding*
    // ownership, not to optical effects. Do not relax the layout mutation.
    ViewGroup effectHeader(View root) {
        if(root==null||!root.isShown()||!root.isAttachedToWindow()||root.getWidth()<=0)return null;
        float density=root.getResources().getDisplayMetrics().density;
        root.getLocationInWindow(rootLocation);
        // Prefer a header that actually contains the native access-point glyphs.
        // Expanded translation controls can expose another tagged header above them.
        ViewGroup found=findEffectHeader(root,root,density,0,false,true);
        if(found!=null)return found;
        found=findEffectHeader(root,root,density,0,true,true);
        if(found!=null)return found;
        found=findEffectHeader(root,root,density,0,false,false);
        if(found!=null)return found;
        return findEffectHeader(root,root,density,0,true,false);
    }
    private int officialGlyphs(View v,int depth){
        if(depth>18||!v.isShown())return 0;
        if(v instanceof ImageView image&&image.getDrawable()!=null
                &&v.getTag() instanceof String tag&&tag.contains(".icon.for-access-point-icon"))return 1;
        int n=0;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount()&&n<2;i++)
            n+=officialGlyphs(g.getChildAt(i),depth+1);
        return n;
    }
    private ViewGroup findEffectHeader(View v,View root,float density,int depth,boolean holder,boolean semantic) {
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
            if(match&&g.getChildCount()>0&&(!semantic||officialGlyphs(v,0)>=2)&&v.getHeight()>0
                    &&v.getHeight()<=Math.round(192f*density)&&v.getWidth()>0){
                v.getLocationInWindow(headerLocation);
                int left=headerLocation[0]-rootLocation[0],top=headerLocation[1]-rootLocation[1];
                int right=root.getWidth()-left-v.getWidth();
                if(left>=0&&right>=0&&left<=Math.round(12f*density)
                        &&right<=Math.round(12f*density)&&top>=0
                        &&top+v.getHeight()<=root.getHeight())return g;
            }
            for(int i=0;i<g.getChildCount();i++){
                ViewGroup result=findEffectHeader(g.getChildAt(i),root,density,depth+1,holder,semantic);
                if(result!=null)return result;
            }
        }
        return null;
    }

    void clear() {
        for(Map.Entry<ViewGroup,HeaderState> e:headers.entrySet())
            restoreHeader(e.getKey(),e.getValue());
        headers.clear();owned=null;active=null;layoutWritten=false;lastDeferred=-1000L;
    }
}
