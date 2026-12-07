"""Compile the actual factory and service against the actual index constructor.
The book parser, JSON projection and Android Activity are outside this desktop fixture.
"""
from pathlib import Path
import re
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
p = root / 'app/src/main/java/org/calibreport/probe'
activity = (p / 'MainActivity.java').read_text(encoding='utf-8')
index = (p / 'LibraryTextIndex.java').read_text(encoding='utf-8')
factory = re.search(r'private BookSearchService bookSearch\(\)[^{]*\{[^}]*\}', activity).group()
# Retain the real constructor, file access, matcher and binary reader. Stub only the unused JSON-dependent builder.
index = index.replace('import org.json.*;', '')
index = index[:index.index('    static String flatten')] + index[index.index('    static int write('):index.index('    void build(')] + '    void build(EpubImporter.Result book,BooleanSupplier cancelled)throws Exception{throw new UnsupportedOperationException();}\n' + index[index.index('    void buildPdf('):]
index = re.sub(r'^\s*JSONObject json\(\).*?\n', '\n', index, flags=re.M)
fixture = '''package org.calibreport.probe;
import java.io.*;
import java.nio.file.*;
class BookLibrary {static class Entry {String key,format;}}
class EpubImporter {static class Result implements AutoCloseable {String key; public void close() {}}}
class BookAccess {EpubImporter.Result open(BookLibrary.Entry e)throws Exception {throw new UnsupportedOperationException();}}
public class SearchFactoryProbe {
    private final BookAccess bookAccess=new BookAccess();
    private final File cache;
    SearchFactoryProbe(File cache){this.cache=cache;}
    File getCacheDir(){return cache;}
    PdfTextDocument openPdfTextDocument(BookLibrary.Entry e)throws Exception {throw new UnsupportedOperationException();}
    FACTORY
    public static void main(String[] args)throws Exception {
        File dir=new File(args[0]);
        SearchFactoryProbe p=new SearchFactoryProbe(dir);
        if(p.bookSearch()==null || !new File(dir,"library-text-v1").isDirectory())throw new AssertionError("index init");
        File blocked=new File(dir,"blocked");Files.write(blocked.toPath(),new byte[]{1});
        try{new SearchFactoryProbe(blocked).bookSearch();throw new AssertionError("expected IOException");}
        catch(IOException expected){System.out.println("Index initialization failure propagated correctly");}
    }
}
'''
with tempfile.TemporaryDirectory() as t:
    d = Path(t)
    (d/'LibraryTextIndex.java').write_text(index,encoding='utf-8')
    probe=d/'SearchFactoryProbe.java'
    cmd=['javac','-encoding','UTF-8','-d',str(d),str(d/'LibraryTextIndex.java'),str(p/'BookSearchService.java'),str(p/'BookDocumentLoader.java'),str(p/'PdfTextDocument.java'),str(p/'PdfTextSelection.java'),str(p/'FixedTextSearch.java'),str(p/'TextAnchor.java'),str(probe)]
    # Prove the fixture catches the original checked-exception bug.
    probe.write_text(fixture.replace('FACTORY',re.sub(r'\s*throws\s+IOException','',factory)),encoding='utf-8')
    bad=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8',errors='replace')
    assert bad.returncode!=0 and 'unreported exception IOException' in bad.stderr, bad.stderr
    print('Original compile failure reproduced')
    probe.write_text(fixture.replace('FACTORY',factory),encoding='utf-8')
    subprocess.run(cmd,check=True)
    subprocess.run(['java','-cp',str(d),'org.calibreport.probe.SearchFactoryProbe',str(d)],check=True)
    print('Fixed factory compiles and initializes index')
