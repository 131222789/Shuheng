package org.calibreport.probe;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Native, theme-aware grouped results. No book text is executed as HTML. */
final class BookLookupResults extends LinearLayout {
    static final class Hit {
        final String key,title,chapter,before,match,after;
        final Runnable jump,collect;
        Hit(String key,String title,LibraryTextIndex.Hit hit,Runnable jump,Runnable collect){this.key=key;this.title=title;chapter=hit.chapter;before=hit.before;match=hit.text;after=hit.after;this.jump=jump;this.collect=collect;}
    }
    private static final class Group {
        final String key,title;final List<Hit> hits=new ArrayList<>();
        Group(Hit h){key=h.key;title=h.title;}
    }
    private final TextView summary;
    private final Button collectAll,exportFull;private final LinearLayout actions;private Runnable collectAction,exportAction;private java.util.function.Consumer<String> collectGroup;
    private final ListView list;
    private final List<Object> rows=new ArrayList<>();
    private final List<Group> groups=new ArrayList<>();
    private final Set<String> expanded=new HashSet<>();
    private final BaseAdapter adapter;
    private int bg=0xfff5f0e6,fg=0xff302c27;
    BookLookupResults(Context context){
        super(context);setOrientation(VERTICAL);summary=new TextView(context);summary.setTextSize(13);summary.setPadding(dp(12),dp(8),dp(12),dp(8));addView(summary,new LayoutParams(-1,-2));
        actions=new LinearLayout(context);actions.setOrientation(HORIZONTAL);collectAll=new Button(context);collectAll.setText("批量收集引文");collectAll.setVisibility(GONE);collectAll.setOnClickListener(v->{if(collectAction!=null)collectAction.run();});actions.addView(collectAll,new LayoutParams(0,dp(44),1));exportFull=new Button(context);exportFull.setText("完整结果导出");exportFull.setVisibility(GONE);exportFull.setOnClickListener(v->{if(exportAction!=null)exportAction.run();});LayoutParams exportLp=new LayoutParams(0,dp(44),1);exportLp.leftMargin=dp(8);actions.addView(exportFull,exportLp);actions.setVisibility(GONE);addView(actions,new LayoutParams(-1,-2));
        list=new ListView(context);addView(list,new LayoutParams(-1,0,1));
        adapter=new BaseAdapter(){
            public int getCount(){return rows.size();}public Object getItem(int n){return rows.get(n);}public long getItemId(int n){return n;}
            public View getView(int n,View old,ViewGroup parent){Object item=rows.get(n);LinearLayout row=new LinearLayout(context);row.setOrientation(VERTICAL);row.setPadding(dp(12),dp(10),dp(12),dp(10));row.setMinimumHeight(dp(44));
                if(item instanceof Group){Group g=(Group)item;TextView t=text((expanded.contains(g.key)?"⌄  ":"›  ")+"《"+g.title+"》："+g.hits.size()+" 条结果",15);t.setTypeface(null,Typeface.BOLD);row.addView(t);}
                else{Hit h=(Hit)item;TextView t=text(h.chapter,12);t.setTextColor(UiStyle.mix(bg,fg,.74));row.addView(t);TextView body=text("",15);SpannableString span=new SpannableString(h.before+h.match+h.after);int a=h.before.length(),b=a+h.match.length();if(b>a){span.setSpan(new BackgroundColorSpan(fg),a,b,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);span.setSpan(new ForegroundColorSpan(bg),a,b,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}body.setText(span);row.addView(body);}
                return row;}
        };list.setAdapter(adapter);list.setOnItemClickListener((p,v,n,id)->{if(n<0||n>=rows.size())return;Object item=rows.get(n);if(item instanceof Group){Group g=(Group)item;if(!expanded.add(g.key))expanded.remove(g.key);rebuild();}else ((Hit)item).jump.run();});list.setOnItemLongClickListener((p,v,n,id)->{if(n<0||n>=rows.size())return true;Object item=rows.get(n);if(item instanceof Group){if(collectGroup!=null)collectGroup.accept(((Group)item).key);}else ((Hit)item).collect.run();return true;});colors(bg,fg);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size){TextView t=new TextView(getContext());t.setText(value);t.setTextSize(size);t.setTextColor(fg);return t;}
    void colors(int paper,int ink){bg=paper;fg=ink;setBackgroundColor(bg);summary.setTextColor(fg);UiStyle.button(collectAll,UiStyle.mix(bg,fg,.045),fg,0);UiStyle.button(exportFull,UiStyle.mix(bg,fg,.045),fg,0);list.setDivider(new android.graphics.drawable.ColorDrawable(UiStyle.mix(bg,fg,.22)));list.setDividerHeight(dp(1));list.setSelector(UiStyle.ripple(getContext(),bg,fg,0));adapter.notifyDataSetChanged();}
    void clear(){collectAction=null;collectGroup=null;exportAction=null;actions.setVisibility(GONE);collectAll.setVisibility(GONE);exportFull.setVisibility(GONE);rows.clear();groups.clear();expanded.clear();summary.setVisibility(GONE);adapter.notifyDataSetChanged();}
    void message(String value){clear();summary.setText(value);summary.setVisibility(value.isEmpty()?GONE:VISIBLE);}
    void showHits(String value,List<Hit> hits,Runnable collect,java.util.function.Consumer<String> group,Runnable export){clear();collectAction=collect;collectGroup=group;exportAction=export;collectAll.setVisibility(hits.isEmpty()?GONE:VISIBLE);exportFull.setVisibility(export==null?GONE:VISIBLE);actions.setVisibility(hits.isEmpty()&&export==null?GONE:VISIBLE);summary.setText(value);summary.setVisibility(value.isEmpty()?GONE:VISIBLE);Map<String,Group> byBook=new LinkedHashMap<>();for(Hit h:hits){Group g=byBook.get(h.key);if(g==null){g=new Group(h);byBook.put(h.key,g);}g.hits.add(h);}groups.addAll(byBook.values());if(groups.size()==1)expanded.add(groups.get(0).key);rebuild();list.setSelection(0);}
    private void rebuild(){rows.clear();for(Group g:groups){rows.add(g);if(expanded.contains(g.key))rows.addAll(g.hits);}adapter.notifyDataSetChanged();}
}
