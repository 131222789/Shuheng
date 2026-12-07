package org.calibreport.probe;
import java.io.*;
import java.nio.file.*;
public final class CacheMaintenanceTest {
 public static void main(String[] args)throws Exception{
  Path root=Files.createTempDirectory("rc6-cache-test-");long now=System.currentTimeMillis();
  try{
   String[] discard={"pdf-session-123.pdf","import-123.epub","convert-123.epub","research-123.zip","quote-backup-123.zip","quotes-restore-123.zip","fixed-geometry-123.tmp"};
   for(String name:discard)Files.write(root.resolve(name),new byte[]{1});
   for(String name:new String[]{"book.epub","records.db","fixed-geometry-pdf-v1.bin","other.zip"})Files.write(root.resolve(name),new byte[]{1});
   Path images=Files.createDirectory(root.resolve("image-shares"));Path old=Files.write(images.resolve("a".repeat(32)+".jpg"),new byte[]{1});old.toFile().setLastModified(now-2*86400000L);Path fresh=Files.write(images.resolve("b".repeat(32)+".jpg"),new byte[]{1});
   Path symlink=root.resolve("pdf-session-link.pdf");try{Files.createSymbolicLink(symlink,root.resolve("book.epub"));}catch(UnsupportedOperationException|IOException ignored){}
   if(CacheMaintenance.sweepTemporary(root.toFile(),now)!=8)throw new AssertionError("wrong sweep count");
   for(String name:discard)if(Files.exists(root.resolve(name)))throw new AssertionError(name);
   for(String name:new String[]{"book.epub","records.db","fixed-geometry-pdf-v1.bin","other.zip"})if(!Files.exists(root.resolve(name)))throw new AssertionError(name);
   if(Files.exists(old)||!Files.exists(fresh)||Files.isSymbolicLink(symlink)&&!Files.exists(symlink))throw new AssertionError("image/share/symlink safety");
   if(!CacheMaintenance.beginProcessSweep()||CacheMaintenance.beginProcessSweep())throw new AssertionError("once per process");
   System.out.println("PASS cache cleanup, active image preservation, non-cache and symbolic link safety, process guard");
  }finally{try(var walk=Files.walk(root)){for(Path f:walk.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
 }
}
