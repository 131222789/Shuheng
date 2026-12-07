package org.calibreport.probe;
import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;

/** Cold-process cleanup of explicitly disposable files only. Never receives filesDir. */
final class CacheMaintenance {
    private static final AtomicBoolean STARTED=new AtomicBoolean();
    private static final long DAY=24L*60*60*1000;
    static boolean beginProcessSweep(){return STARTED.compareAndSet(false,true);}
    private static boolean plain(File f){return f.isFile()&&!Files.isSymbolicLink(f.toPath());}
    private static boolean old(File f,long now){return f.lastModified()>0&&f.lastModified()<=now-DAY;}
    static int sweepTemporary(File cache,long now){
        int n=0;File[] list=cache.listFiles();if(list!=null)for(File f:list){
            String name=f.getName();if(plain(f)&&name.matches("(?:pdf-session-.+\\.pdf|(?:convert|import)-.+\\.epub|(?:research|quote-backup|quotes-restore)-.+\\.zip|fixed-geometry-.+\\.tmp)")&&f.delete())n++;
        }
        File images=new File(cache,"image-shares");if(images.isDirectory()&&!Files.isSymbolicLink(images.toPath())){File[] shares=images.listFiles();if(shares!=null)for(File f:shares)if(plain(f)&&old(f,now)&&f.getName().matches("[0-9a-f]{32}\\.[a-zA-Z0-9]{1,10}")&&f.delete())n++;}
        return n;
    }
}
