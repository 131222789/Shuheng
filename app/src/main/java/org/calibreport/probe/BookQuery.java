package org.calibreport.probe;

import java.text.Collator;
import java.text.CollationKey;
import java.text.Normalizer;
import java.util.*;

/** In-memory queries on the library index. Never opens or writes book files. */
final class BookQuery {
    enum Category {
        ALL("全部书籍"), AUTHOR("作者"), PUBLISHER("出版社"), LANGUAGE("语言"), TAG("标签"), STORAGE("存储方式");
        final String label; Category(String label){this.label=label;}
    }
    enum Order {
        RECENT("最近阅读"), TITLE("书名 A–Z"), AUTHOR("作者 A–Z"), DATE("出版日期（新到旧）");
        final String label; Order(String label){this.label=label;}
    }
    static String norm(String s){return Normalizer.normalize(s==null?"":s,Normalizer.Form.NFKC).trim().toLowerCase(Locale.ROOT);}
    static List<String> parseTags(String text){
        List<String> result=new ArrayList<>();Set<String> seen=new HashSet<>();
        if(text==null)return result;
        for(String t:text.split("[,，、;；\\r\\n]+")){t=t.trim();if(t.isEmpty())continue;int len=t.codePointCount(0,t.length());if(len>80)t=t.substring(0,t.offsetByCodePoints(0,80));if(seen.add(norm(t)))result.add(t);if(result.size()==30)break;}
        return result;
    }
    static String display(String v){return v.isEmpty()?"未设置":v;}
    private static List<String> fields(BookLibrary.Entry e,Category c){
        switch(c){case AUTHOR:return Arrays.asList(e.author.trim().split("\\s*、\\s*"));case PUBLISHER:return Collections.singletonList(e.publisher.trim());case LANGUAGE:return Collections.singletonList(e.language.trim());case TAG:return e.tags.isEmpty()?Collections.singletonList(""):e.tags;case STORAGE:return Collections.singletonList(e.uri.isEmpty()?"托管":"引用");default:return Collections.singletonList("");}
    }
    static boolean matches(BookLibrary.Entry e,Category c,String v){if(c==Category.ALL)return true;for(String x:fields(e,c))if(norm(x).equals(norm(v)))return true;return false;}
    static Map<String,Integer> counts(List<BookLibrary.Entry> all,Category c){
        Map<String,Integer> out=new HashMap<>();for(BookLibrary.Entry e:all){Set<String> seen=new HashSet<>();for(String s:fields(e,c)){String k=norm(s);if(seen.add(k))out.merge(k,1,Integer::sum);}}return out;
    }
    static List<String> values(List<BookLibrary.Entry> all,Category c){
        Map<String,String> unique=new LinkedHashMap<>();for(BookLibrary.Entry e:all)for(String s:fields(e,c))unique.putIfAbsent(norm(s),s);
        List<String> out=new ArrayList<>(unique.values());Collator collator=Collator.getInstance(Locale.SIMPLIFIED_CHINESE);out.sort((a,b)->{if(a.isEmpty()!=b.isEmpty())return a.isEmpty()?1:-1;return collator.compare(a,b);});return out;
    }
    private static boolean search(BookLibrary.Entry e,String[] tokens){
        if(tokens.length==0)return true;
        String hay=norm(String.join("\n",e.title,e.author,e.publisher,e.language,e.date,String.join("\n",e.tags)));
        for(String token:tokens)if(!hay.contains(token))return false;return true;
    }
    // Common EPUB dates: YYYY, YYYY-MM, YYYY-MM-DD or ISO datetime; unknown text sorts last.
    private static String dateKey(String date){String s=date.trim();if(!s.matches("[0-9]{4}(-[0-9]{2}(-[0-9]{2}([Tt ].*)?)?)?"))return "";return s.length()>=10?s.substring(0,10):s.length()==7?s+"-00":s+"-00-00";}
    static List<BookLibrary.Entry> select(List<BookLibrary.Entry> all,String q,Category c,String v,Order order){
        String normalized=norm(q);String[] tokens=normalized.isEmpty()?new String[0]:normalized.split("\\s+");
        String filter=norm(v);
        List<BookLibrary.Entry> out=new ArrayList<>();
        for(BookLibrary.Entry e:all){
            boolean included=c==Category.ALL;
            if(!included)for(String field:fields(e,c))if(norm(field).equals(filter)){included=true;break;}
            if(included&&search(e,tokens))out.add(e);
        }
        Collator collator=Collator.getInstance(Locale.SIMPLIFIED_CHINESE);
        // Memoize collation/date keys on first comparison; recent-only sorting need not compute most titles.
        Map<BookLibrary.Entry,CollationKey> titles=new IdentityHashMap<>(),authors=new IdentityHashMap<>();
        Map<BookLibrary.Entry,String> dates=new IdentityHashMap<>();
        Comparator<BookLibrary.Entry> byTitle=Comparator.comparing(e->titles.computeIfAbsent(e,k->collator.getCollationKey(k.title))), comparator;
        switch(order){case TITLE:comparator=byTitle;break;case AUTHOR:comparator=Comparator.comparing(e->authors.computeIfAbsent(e,k->collator.getCollationKey(k.author)));break;case DATE:comparator=Comparator.comparing((BookLibrary.Entry e)->dates.computeIfAbsent(e,k->dateKey(k.date))).reversed();break;default:comparator=Comparator.comparingLong((BookLibrary.Entry e)->e.recent).reversed();}
        out.sort(comparator.thenComparing(byTitle).thenComparing(e->e.key));return out;
    }
}
