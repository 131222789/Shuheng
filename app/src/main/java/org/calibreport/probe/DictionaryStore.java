package org.calibreport.probe;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import java.io.*;
import java.util.*;

/** Private dictionary files and per-archive disk indexes; never modify imported originals. */
final class DictionaryStore {
    static final class Source {final String id,title;Source(String i,String t){id=i;title=t;}}
    static final class Input {final String name;final InputStream stream;Input(String n,InputStream s){name=n;stream=s;}}
    private final File root;
    DictionaryStore(Context c){root=new File(c.getFilesDir(),"dictionaries-v1");root.mkdirs();}
    private File dir(String id)throws IOException{if(id==null||!id.matches("[a-f0-9-]{36}"))throw new IOException("无效词典标识");return new File(root,id);}
    synchronized List<Source> sources(){List<Source> out=new ArrayList<>();File[] files=root.listFiles();if(files!=null)for(File f:files){if(!f.isDirectory()||!f.getName().matches("[a-f0-9-]{36}")||!new File(f,"title").isFile())continue;try{byte[] b=new byte[(int)Math.min(new File(f,"title").length(),4096)];try(DataInputStream in=new DataInputStream(new FileInputStream(new File(f,"title")))){in.readFully(b);}out.add(new Source(f.getName(),new String(b,java.nio.charset.StandardCharsets.UTF_8)));}catch(IOException ignored){}}out.sort(Comparator.comparing(s->s.title,String.CASE_INSENSITIVE_ORDER));return out;}
    private static String stem(String name){return name.substring(0,name.length()-4).toLowerCase(Locale.ROOT);}
    synchronized Source install(List<Input> inputs)throws IOException{
        if(sources().size()>=32)throw new IOException("最多导入32部词典");Input mdx=null;List<Input> mdds=new ArrayList<>();
        for(Input i:inputs){String n=i.name.toLowerCase(Locale.ROOT);if(n.endsWith(".mdx")){if(mdx!=null)throw new IOException("每次请选择一份 MDX 及其 MDD");mdx=i;}else if(n.endsWith(".mdd"))mdds.add(i);else throw new IOException("请选择 MDX 或 MDD 文件");}
        if(mdx==null||mdds.size()>16)throw new IOException("需要一份 MDX，最多16份配套 MDD");String base=stem(mdx.name);Set<String> names=new HashSet<>();for(Input i:mdds){String s=stem(i.name);if(!(s.equals(base)||s.matches(java.util.regex.Pattern.quote(base)+"\\.\\d+"))||!names.add(s))throw new IOException("MDD 必须与 MDX 同名或为编号分卷");}mdds.sort(Comparator.comparing(i->i.name));
        String id=UUID.randomUUID().toString();File stage=new File(root,".pending-"+id);if(!stage.mkdir())throw new IOException("无法创建词典目录");boolean done=false;
        try{long total=0;List<Input> all=new ArrayList<>();all.add(mdx);all.addAll(mdds);String title="";
            for(int j=0;j<all.size();j++){Input input=all.get(j);File archive=new File(stage,j+".bin");try(OutputStream out=new FileOutputStream(archive)){byte[] b=new byte[65536];int n;long size=0;while((n=input.stream.read(b))!=-1){size+=n;total+=n;if(size>MdictFile.FILE_LIMIT||total>2L*MdictFile.FILE_LIMIT)throw new IOException("词典文件或组合大小超限");out.write(b,0,n);}}
                try(MdictFile reader=new MdictFile(archive,j!=0)){if(j==0)title=reader.title;buildIndex(reader,new File(stage,j+".db"));}}
            if(title.trim().isEmpty())title=mdx.name;title=title.substring(0,Math.min(title.length(),160));try(OutputStream out=new FileOutputStream(new File(stage,"title"))){out.write(title.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            if(!stage.renameTo(dir(id)))throw new IOException("无法提交词典目录");done=true;return new Source(id,title);
        }catch(RuntimeException e){throw new IOException("词典索引失败："+e.getMessage(),e);}finally{if(!done)erase(stage);}
    }
    private static void buildIndex(MdictFile reader,File target)throws IOException{
        SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(target,null);try{db.execSQL("CREATE TABLE entries (k TEXT NOT NULL, off INTEGER NOT NULL)");db.beginTransaction();try(SQLiteStatement put=db.compileStatement("INSERT INTO entries VALUES (?,?)")){reader.keys((key,offset)->{put.bindString(1,MdictFile.normalize(key,reader.resource));put.bindLong(2,offset);put.executeInsert();});db.execSQL("CREATE INDEX key_index ON entries(k)");db.execSQL("CREATE INDEX off_index ON entries(off)");db.setTransactionSuccessful();}finally{db.endTransaction();}}finally{db.close();}
    }
    private static List<byte[]> fetch(File folder,int index,String query,boolean resource)throws IOException{
        File data=new File(folder,index+".bin"),dbfile=new File(folder,index+".db");if(!data.isFile()||!dbfile.isFile())return Collections.emptyList();List<byte[]> out=new ArrayList<>();
        try(MdictFile r=new MdictFile(data,resource,false);SQLiteDatabase db=SQLiteDatabase.openDatabase(dbfile.getPath(),null,SQLiteDatabase.OPEN_READONLY);Cursor c=db.rawQuery("SELECT DISTINCT off FROM entries WHERE k=? ORDER BY off LIMIT 12",new String[]{MdictFile.normalize(query,resource)})){
            long total=0;while(c.moveToNext()){long start=c.getLong(0),end=r.total;try(Cursor next=db.rawQuery("SELECT off FROM entries WHERE off>? ORDER BY off LIMIT 1",new String[]{Long.toString(start)})){if(next.moveToFirst())end=next.getLong(0);}if(end-start>MdictFile.RECORD_LIMIT||total+end-start>MdictFile.RECORD_LIMIT)break;out.add(r.record(start,end));total+=end-start;if(resource)break;}}
        catch(RuntimeException e){throw new IOException("词典读取失败",e);}return out;
    }
    synchronized String lookup(String id,String term)throws IOException{
        File folder=dir(id);try(MdictFile reader=new MdictFile(new File(folder,"0.bin"),false,false)){Set<String> seen=new HashSet<>();for(int depth=0;depth<8;depth++){if(!seen.add(MdictFile.normalize(term,false)))break;List<byte[]> defs=fetch(folder,0,term,false);if(defs.isEmpty())return null;StringBuilder html=new StringBuilder();String redirect=null;for(byte[] d:defs){String s=reader.text(d);if(s.startsWith("@@@LINK=")){redirect=s.substring(8).trim();continue;}if(html.length()>0)html.append("<hr>");html.append(reader.plain?"<div style='white-space:pre-wrap'>"+escape(s)+"</div>":s);if(html.length()>2000000)throw new IOException("释义过长");}if(html.length()>0)return html.toString();if(redirect==null||redirect.isEmpty())break;term=redirect;}return null;}
    }
    synchronized byte[] resource(String id,String path)throws IOException{if(path==null||path.length()>2048)return null;File folder=dir(id);for(int i=1;i<=16;i++){List<byte[]> rows=fetch(folder,i,path,true);if(!rows.isEmpty())return rows.get(0);}return null;}
    synchronized void remove(String id)throws IOException{File f=dir(id);if(!f.exists())return;erase(f);if(f.exists())throw new IOException("部分词典文件未能删除");}
    private static void erase(File f){File[] files=f.listFiles();if(files!=null)for(File child:files)erase(child);f.delete();}
    static String escape(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");}
}
