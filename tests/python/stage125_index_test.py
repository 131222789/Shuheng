"""Exercise the exact cache search/matching code on desktop, omitting the Android book parser."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[2];p=root/'app/src/main/java/org/calibreport/probe';s=(p/'LibraryTextIndex.java').read_text()
# Index building and JSON projection are not part of this fixture. Retain actual binary
# reader, matcher and cancellation code, with the same Hit fields (minus JSON conversion).
parts=s[s.index('    static final int MAGIC'):s.index('    static String flatten')]+s[s.index('    static int write('):s.index('    void build(')]+s[s.index('    static final class Hit {'):]
parts=parts.replace('        JSONObject json()throws JSONException{return new JSONObject().put("path",path).put("offset",offset).put("text",text).put("before",before).put("after",after);}\n','')
java='''package org.calibreport.probe;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.*;import java.util.*;import java.util.function.BooleanSupplier;import java.util.regex.*;import java.util.concurrent.locks.ReentrantLock;import java.util.concurrent.TimeUnit;
final class LibraryTextIndex {\n'''+parts
fixture='''package org.calibreport.probe;
import java.io.*;import java.nio.file.*;import java.util.*;
public class LiveIndexTest {
 static int n;static void check(boolean b){if(!b)throw new AssertionError("assertion "+(n+1));n++;}
 static void write(LibraryTextIndex index,String key,String text)throws Exception{try(DataOutputStream out=new DataOutputStream(new FileOutputStream(index.file(key)))){out.writeInt(LibraryTextIndex.MAGIC);out.writeInt(1);LibraryTextIndex.write(out,"chapter.xhtml");LibraryTextIndex.write(out,"第一章");LibraryTextIndex.write(out,text);}}
 public static void main(String[]args)throws Exception{File tmp=Files.createTempDirectory("live-idx").toFile();LibraryTextIndex index=new LibraryTextIndex(tmp);String a="a".repeat(64),b="b".repeat(64);write(index,a,"自由 自由 СОЗНАНИЕ сознание");write(index,b,"сознание [a] [a]");LiveBookQuery gate=new LiveBookQuery();long first=gate.next();var hits=index.search(a,"сознание",false,100,()->!gate.current(first));check(hits.size()==2);check(hits.get(0).text.equals("СОЗНАНИЕ"));check(hits.get(0).offset==6);check(hits.get(1).before.endsWith("СОЗНАНИЕ "));check(hits.get(1).chapter.equals("第一章"));check(index.search(b,"自由",false,100,()->false).isEmpty());check(index.search(b,"[a]",false,100,()->false).size()==2);check(index.search(b,"[a]",false,1,()->false).size()==1);long next=gate.next();try{index.search(a,"自由",false,100,()->!gate.current(first));throw new AssertionError("stale query accepted");}catch(InterruptedIOException ex){n++;}check(index.search(a,"自由",false,100,()->!gate.current(next)).size()==2);gate.close();try{index.search(a,"自由",false,100,()->!gate.current(next));throw new AssertionError("closed query accepted");}catch(InterruptedIOException ex){n++;}try(DataOutputStream out=new DataOutputStream(new FileOutputStream(index.file(a)))){out.writeInt(LibraryTextIndex.MAGIC);out.writeInt(3);for(String x:new String[]{"前言","原文😀第一段","第二段附录"}){LibraryTextIndex.write(out,"p"+x);LibraryTextIndex.write(out,x);LibraryTextIndex.write(out,x);}}
 var sections=CorpusSource.sections(index.file(a),()->false);check(sections.size()==3);check(sections.get(1).length==7);check(CorpusSource.section(index.file(a),1,()->false).equals("原文😀第一段"));
 var range=new CorpusRange(new CorpusRange.Span(new CorpusRange.Point(1,0),new CorpusRange.Point(2,3)),List.of(new CorpusRange.Span(new CorpusRange.Point(1,2),new CorpusRange.Point(1,4))));var preview=CorpusSource.preview(index.file(a),range,12000,()->false);check(preview.text.equals("原文\\n第一段\\n第二段"));check(preview.length==8);check(preview.first.offset==0&&preview.first.section==1&&preview.first.text.equals("原文"));
 try{CorpusSource.preview(index.file(a),new CorpusRange(new CorpusRange.Span(new CorpusRange.Point(1,3),new CorpusRange.Point(1,7)),List.of()),0,()->false);throw new AssertionError("split surrogate");}catch(IOException expected){n++;}
 index.remove(a);index.remove(b);index.root.delete();tmp.delete();System.out.println(n+" actual binary-index search assertions passed");}
}'''
with tempfile.TemporaryDirectory() as d:
 d=Path(d);(d/'LibraryTextIndex.java').write_text(java);(d/'LiveIndexTest.java').write_text(fixture);subprocess.run(['javac','-encoding','UTF-8','-d',str(d),str(d/'LibraryTextIndex.java'),str(d/'LiveIndexTest.java'),str(p/'LiveBookQuery.java'),str(p/'CorpusSource.java'),str(p/'CorpusRange.java'),str(p/'TextAnchor.java')],check=True);subprocess.run(['java','-cp',str(d),'org.calibreport.probe.LiveIndexTest'],check=True)
