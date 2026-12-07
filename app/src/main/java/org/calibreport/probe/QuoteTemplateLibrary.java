package org.calibreport.probe;

import java.io.*;
import java.util.*;

/** Named, validated templates stored independently of Android. */
final class QuoteTemplateLibrary {
    static final int MAX=100, NAME_MAX=80;
    private static final Object LOCK=QuoteStore.LOCK;
    interface Backend {LinkedHashMap<String,String> readTemplates()throws IOException;void writeTemplates(Map<String,String> map)throws IOException;}
    private final Backend backend;
    QuoteTemplateLibrary(Backend backend){this.backend=Objects.requireNonNull(backend);}
    Backend backend(){return backend;}
    static String name(String raw){if(raw==null)throw new IllegalArgumentException("模板名称缺失");String n=raw.trim();if(n.isEmpty()||n.length()>NAME_MAX||n.indexOf('\n')>=0||n.indexOf('\r')>=0)throw new IllegalArgumentException("模板名称无效");return n;}
    static Properties encode(Map<String,String> entries){if(entries.size()>MAX)throw new IllegalArgumentException("模板数量已达上限");Properties p=new Properties();p.setProperty("version","1");p.setProperty("count",Integer.toString(entries.size()));int i=0;for(Map.Entry<String,String> e:entries.entrySet()){String n=name(e.getKey());if(!n.equals(e.getKey()))throw new IllegalArgumentException("模板名称无效");QuoteTemplate.compile(e.getValue());p.setProperty("name."+i,n);p.setProperty("body."+i,e.getValue());i++;}return p;}
    static LinkedHashMap<String,String> decode(Properties p){if(!"1".equals(p.getProperty("version")))throw new IllegalArgumentException("模板目录版本无效");int count=Integer.parseInt(p.getProperty("count"));if(count<0||count>MAX)throw new IllegalArgumentException("模板数量无效");LinkedHashMap<String,String> out=new LinkedHashMap<>();for(int i=0;i<count;i++){String key=name(p.getProperty("name."+i)),body=p.getProperty("body."+i);QuoteTemplate.compile(body);if(out.put(key,body)!=null)throw new IllegalArgumentException("重复模板名称");}return out;}
    private LinkedHashMap<String,String> read()throws IOException{return backend.readTemplates();}
    private void write(Map<String,String> map)throws IOException{encode(map);backend.writeTemplates(map);}
    LinkedHashMap<String,String> snapshot()throws IOException{synchronized(LOCK){return read();}}
    void save(String raw,String body,boolean replace)throws IOException{synchronized(LOCK){String key=name(raw);QuoteTemplate.compile(body);LinkedHashMap<String,String> map=read();if(map.containsKey(key)&&!replace)throw new IllegalArgumentException("同名模板已存在");if(replace&&!map.containsKey(key))throw new IOException("模板已不存在");map.put(key,body);write(map);}}
    void rename(String old,String raw)throws IOException{synchronized(LOCK){String key=name(raw);LinkedHashMap<String,String> map=read();if(!map.containsKey(old))throw new IOException("模板已不存在");if(old.equals(key))return;if(map.containsKey(key))throw new IllegalArgumentException("同名模板已存在");LinkedHashMap<String,String> next=new LinkedHashMap<>();for(Map.Entry<String,String> e:map.entrySet())next.put(e.getKey().equals(old)?key:e.getKey(),e.getValue());write(next);}}
    void delete(String key)throws IOException{synchronized(LOCK){LinkedHashMap<String,String> map=read();if(map.remove(key)==null)throw new IOException("模板已不存在");write(map);}}
    void validateMerge(Map<String,String> incoming)throws IOException{synchronized(LOCK){encode(incoming);LinkedHashMap<String,String> map=read();incoming.forEach(map::putIfAbsent);encode(map);}}
    int merge(Map<String,String> incoming)throws IOException{synchronized(LOCK){validateMerge(incoming);LinkedHashMap<String,String> map=read();int before=map.size();incoming.forEach(map::putIfAbsent);write(map);return map.size()-before;}}
}
