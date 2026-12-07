package org.calibreport.probe;

import java.util.*;

/** Shared result identity, scope selection and grouping. No Activity or UI state. */
final class CrossSearchScope {
    private CrossSearchScope() {}
    static final class CrossRow {
        final BookLibrary.Entry book;final LibraryTextIndex.Hit hit;
        CrossRow(BookLibrary.Entry b,LibraryTextIndex.Hit h){book=b;hit=h;}
    }
    static final class CrossGroup {
        final BookLibrary.Entry book;final List<CrossRow> hits=new ArrayList<>();
        CrossGroup(BookLibrary.Entry book){this.book=book;}
    }
    interface CrossListItem {}
    static final class CrossGroupItem implements CrossListItem {
        final CrossGroup group;
        CrossGroupItem(CrossGroup group){this.group=group;}
    }
    static final class CrossHitItem implements CrossListItem {
        final CrossRow row;
        CrossHitItem(CrossRow row){this.row=row;}
    }
    static List<CrossGroup> buildCrossGroups(List<CrossRow> rows){
        LinkedHashMap<String,CrossGroup> groups=new LinkedHashMap<>();
        for(CrossRow row:rows){
            CrossGroup group=groups.get(row.book.key);
            if(group==null){group=new CrossGroup(row.book);groups.put(row.book.key,group);} 
            group.hits.add(row);
        }
        return new ArrayList<>(groups.values());
    }
    static List<CrossListItem> flattenCrossGroups(List<CrossGroup> groups,Set<String> expanded){
        List<CrossListItem> items=new ArrayList<>();
        for(CrossGroup group:groups){
            items.add(new CrossGroupItem(group));
            if(expanded.contains(group.book.key))for(CrossRow row:group.hits)items.add(new CrossHitItem(row));
        }
        return items;
    }
    static boolean searchableFormat(String format){return "PDF".equals(format)||!NativeFormats.fixed(format);}
    static List<BookLibrary.Entry> searchableBooks(List<BookLibrary.Entry> all){
        List<BookLibrary.Entry> books=new ArrayList<>();for(BookLibrary.Entry entry:all)if(searchableFormat(entry.format))books.add(entry);return books;
    }
    static List<BookLibrary.Entry> freshFilteredBooks(List<BookLibrary.Entry> all,List<BookLibrary.Entry> filtered){
        Map<String,BookLibrary.Entry> current=new HashMap<>();for(BookLibrary.Entry entry:all)current.put(entry.key,entry);
        List<BookLibrary.Entry> books=new ArrayList<>();for(BookLibrary.Entry entry:filtered){BookLibrary.Entry fresh=current.remove(entry.key);if(fresh!=null)books.add(fresh);}return books;
    }
    static List<BookLibrary.Entry> resolveCrossScope(List<BookLibrary.Entry> all,List<BookLibrary.Entry> filtered,Set<String> selected,int mode){
        if(mode==0)return new ArrayList<>(all);
        if(mode==1)return new ArrayList<>(filtered);
        List<BookLibrary.Entry> books=new ArrayList<>();
        for(BookLibrary.Entry book:all)if(selected.contains(book.key)&&searchableFormat(book.format))books.add(book);
        return books;
    }
    static String crossSelectedBooksSummary(List<BookLibrary.Entry> source,Set<String> selected){
        if(selected.isEmpty())return "未选择书籍";
        List<String> titles=new ArrayList<>();
        for(BookLibrary.Entry entry:source)if(selected.contains(entry.key))titles.add("《"+entry.title+"》");
        if(titles.isEmpty())return "未选择书籍";
        if(titles.size()==1)return titles.get(0);
        if(titles.size()==2)return titles.get(0)+"、"+titles.get(1);
        return titles.get(0)+" 等 "+titles.size()+" 本";
    }
}
