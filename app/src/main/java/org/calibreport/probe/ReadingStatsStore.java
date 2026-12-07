package org.calibreport.probe;
import java.io.IOException;
import org.json.*;
import java.time.LocalDate;
import java.util.*;

final class ReadingStatsStore {
    static final String PREFIX="shuheng-stats-v1:";
    final ResearchStorage storage;
    ReadingStatsStore(ResearchStorage storage){this.storage=storage;}
    Map<String,String> all()throws IOException{return storage.readRecords(ReadingRecordStorage.STATS);}
    static JSONObject encode(ReadingStats.Amount a)throws JSONException{return new JSONObject().put("ms",a.millis).put("chars",a.chars).put("words",a.words).put("pages",a.pages);}
    static ReadingStats.Amount decode(JSONObject o)throws JSONException{ReadingStats.Amount a=new ReadingStats.Amount();a.millis=o.getLong("ms");a.chars=o.getDouble("chars");a.words=o.getDouble("words");a.pages=o.getLong("pages");if(a.millis<0||a.pages<0||a.millis>1_000_000_000_000_000L||a.pages>1_000_000_000L||!Double.isFinite(a.chars)||!Double.isFinite(a.words)||a.chars<0||a.words<0||a.chars>1e12||a.words>1e12)throw new JSONException("统计记录无效");return a;}
    static JSONObject validate(String raw)throws JSONException{JSONObject o=new JSONObject(raw);decode(o.getJSONObject("total"));JSONObject days=o.getJSONObject("days");if(days.length()>366)throw new JSONException("统计日期过多");Iterator<String> it=days.keys();while(it.hasNext()){String day=it.next();try{LocalDate.parse(day);}catch(Exception e){throw new JSONException("统计日期无效");}decode(days.getJSONObject(day));}return o;}
    JSONObject load(String key)throws JSONException,IOException{String raw=storage.readRecord(ReadingRecordStorage.STATS,key);return raw==null?new JSONObject().put("total",encode(new ReadingStats.Amount())).put("days",new JSONObject()):validate(raw);}
    void add(String key,LocalDate day,ReadingStats.Amount a)throws IOException{if(a.empty())return;storage.transaction(()->{try{JSONObject o=load(key),days=o.getJSONObject("days");ReadingStats.Amount all=decode(o.getJSONObject("total"));all.add(a);String date=day.toString();ReadingStats.Amount daily=days.has(date)?decode(days.getJSONObject(date)):new ReadingStats.Amount();daily.add(a);days.put(date,encode(daily));o.put("total",encode(all));ArrayList<String> dates=new ArrayList<>();days.keys().forEachRemaining(dates::add);Collections.sort(dates);while(dates.size()>366)days.remove(dates.remove(0));String raw=o.toString();validate(raw);storage.writeRecord(ReadingRecordStorage.STATS,key,raw);return null;}catch(JSONException ex){throw new IOException("阅读统计记录无效",ex);}});}
    ReadingStats.Amount range(JSONObject o,LocalDate start,LocalDate end)throws JSONException{if(start==null)return decode(o.getJSONObject("total"));ReadingStats.Amount a=new ReadingStats.Amount();JSONObject days=o.getJSONObject("days");for(LocalDate d=start;!d.isAfter(end);d=d.plusDays(1))if(days.has(d.toString()))a.add(decode(days.getJSONObject(d.toString())));return a;}
}
