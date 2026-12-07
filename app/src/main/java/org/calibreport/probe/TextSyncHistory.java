package org.calibreport.probe;
import java.util.ArrayDeque;
/** Bounded pairs of actual viewports. Explicit anchor always wins. */
final class TextSyncHistory<T> {
    static final class Position<T> {
        final String chapter,layout; final int page,offset; final double y; final T payload;
        Position(String chapter,String layout,int page,int offset,double y,T payload){this.chapter=chapter;this.layout=layout;this.page=page;this.offset=offset;this.y=y;this.payload=payload;}
        boolean settled(Position<T> p){
            if(p==null||!chapter.equals(p.chapter))return false;
            if(!layout.isEmpty()&&layout.equals(p.layout))return page>=0?page==p.page:p.page<0&&Double.isFinite(y)&&Double.isFinite(p.y)&&Math.abs(y-p.y)<=2;
            return false;
        }
        boolean same(Position<T> p){
            if(settled(p))return true;
            if(p==null||!chapter.equals(p.chapter)||offset<0||offset!=p.offset)return false;
            // Same visible text line is also a valid return, even if a manual
            // reverse swipe ended a few pixels short of its exact old position.
            return !layout.equals(p.layout)||(page<0&&p.page<0&&Math.abs(y-p.y)<=32);
        }
    }
    static final class Pair<T> {
        final Position<T> primary,reference;
        Pair(Position<T> a,Position<T> b){primary=a;reference=b;}
        Position<T> side(boolean ref){return ref?reference:primary;}
    }
    private Pair<T> anchor;
    private final ArrayDeque<Pair<T>> recent=new ArrayDeque<>();
    void reset(Position<T> a,Position<T> b){recent.clear();anchor=a==null||b==null?null:new Pair<>(a,b);}
    Position<T> match(Position<T> p,boolean ref){
        if(anchor!=null&&anchor.side(ref).same(p))return anchor.side(!ref);
        for(Pair<T> pair:recent)if(pair.side(ref).same(p))return pair.side(!ref);
        return null;
    }
    void remember(Position<T> a,Position<T> b){
        if(a==null||b==null)return;
        recent.removeIf(pair->pair.primary.same(a)&&pair.reference.same(b));
        recent.addFirst(new Pair<>(a,b));while(recent.size()>128)recent.removeLast();
    }
}
