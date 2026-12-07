"""Run the actual font cache implementation against a synthetic OpenType collection.
Requires a local test font or SHUHENG_TEST_TTF; no font assets enter the patch.
"""
from pathlib import Path
import tempfile, subprocess, os, hashlib, zipfile
from fontTools.ttLib import TTFont, TTCollection
root=Path(__file__).resolve().parents[2]; j=root/'app/src/main/java/org/calibreport/probe'
font=Path(os.environ.get('SHUHENG_TEST_TTF','/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'))
assert font.is_file(), 'Set SHUHENG_TEST_TTF to a valid local TTF'
with tempfile.TemporaryDirectory() as d:
    d=Path(d); c=d/'fixture.ttc'; col=TTCollection(); col.fonts=[TTFont(font)]; col.save(c); col.fonts[0].close(); cache=d/'cache';cache.mkdir()
    probe=d/'FontProbe.java';probe.write_text('''package org.calibreport.probe;
import java.io.*;import java.nio.file.*;import java.util.*;
public final class FontProbe {
 public static void main(String[] args)throws Exception{
  File font=new File(args[0]),cache=new File(args[1]);
  SystemFontCatalog a=SystemFontCatalog.readCached(List.of(font),cache);
  if(a.byId.isEmpty())throw new AssertionError("no font");
  SystemFontCatalog.Face f=a.byId.values().iterator().next();String old=f.version();
  byte[] first;try(InputStream in=f.open(cache)){first=in.readAllBytes();}
  File converted=new File(cache,"shuheng-font-faces-v1/"+old+".sfnt");if(!converted.isFile())throw new AssertionError("not persistent");
  File catalog=new File(cache,"shuheng-font-catalog-v1.bin");if(!catalog.isFile())throw new AssertionError("no catalog");long stamp=catalog.lastModified();Thread.sleep(40);
  SystemFontCatalog b=SystemFontCatalog.readCached(List.of(font),cache);SystemFontCatalog.Face g=b.byId.values().iterator().next();
  if(!old.equals(g.version())||stamp!=catalog.lastModified())throw new AssertionError("catalog not reused");
  try(InputStream in=g.open(cache)){if(!Arrays.equals(first,in.readAllBytes()))throw new AssertionError("cache changed");}
  if(!font.setLastModified(font.lastModified()+5000))throw new AssertionError("mtime");
  try(InputStream in=f.open(cache)){throw new AssertionError("stale font accepted");}catch(IOException expected){}
  SystemFontCatalog.Face h=SystemFontCatalog.readCached(List.of(font),cache).byId.values().iterator().next();if(old.equals(h.version()))throw new AssertionError("version not invalidated");
  try(InputStream in=h.open(cache)){if(!Arrays.equals(first,in.readAllBytes()))throw new AssertionError("rebuild changed bytes");}
  if(!SystemFontCatalog.readCached(List.of(),cache).byId.isEmpty())throw new AssertionError("removed font remained");
  System.out.println("PASS persistent catalog, face reuse, version invalidation, stale request rejection, removed font invalidation");
 }
}''')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(d),str(j/'SystemFontCatalog.java'),str(probe)],check=True)
    subprocess.run(['java','-cp',str(d),'org.calibreport.probe.FontProbe',str(c),str(cache)],check=True)
    for f in (cache/'shuheng-font-faces-v1').glob('*.sfnt'):
        with TTFont(f) as parsed: assert 'name' in parsed and 'head' in parsed
    print('PASS reconstructed standalone font parses with fontTools')
