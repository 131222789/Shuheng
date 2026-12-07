package org.calibreport.probe;

/** Platform-independent split workspace state . */
final class SplitSessionState {
    final String primary, reference;
    final boolean sideBySide, swapped, activeReference, sync, syncPaused;
    final float fraction;
    SplitSessionState(String primary,String reference,boolean sideBySide,boolean swapped,float fraction,boolean activeReference,boolean sync){
        this(primary,reference,sideBySide,swapped,fraction,activeReference,sync,false);
    }
    SplitSessionState(String primary,String reference,boolean sideBySide,boolean swapped,float fraction,boolean activeReference,boolean sync,boolean syncPaused){
        if(syncPaused&&!sync)throw new IllegalArgumentException("Paused sync must be configured");
        if(primary==null||reference==null||!primary.matches("[a-f0-9]{64}")||!reference.matches("[a-f0-9]{64}")||primary.equals(reference)||!Float.isFinite(fraction)||fraction<.25f||fraction>.75f)throw new IllegalArgumentException("Invalid split state");
        this.primary=primary;this.reference=reference;this.sideBySide=sideBySide;this.swapped=swapped;this.fraction=fraction;this.activeReference=activeReference;this.sync=sync;this.syncPaused=syncPaused;
    }
    boolean validFor(ReadingSessions sessions){return primary.equals(sessions.active())&&sessions.get(primary)!=null&&sessions.get(reference)!=null;}
    String encode(){return String.join("\t",syncPaused?"SHUHENG_SPLIT_2":"SHUHENG_SPLIT_1",primary,reference,sideBySide?"1":"0",swapped?"1":"0",Float.toString(fraction),activeReference?"1":"0",sync?"1":"0")+(syncPaused?"\t1":"");}
    static SplitSessionState decode(String raw){
        if(raw==null||raw.length()>256)throw new IllegalArgumentException("Invalid split snapshot");
        String[] fields=raw.split("\t",-1);boolean v2=fields.length==9&&"SHUHENG_SPLIT_2".equals(fields[0]);if(!v2&&(fields.length!=8||!"SHUHENG_SPLIT_1".equals(fields[0])))throw new IllegalArgumentException("Unknown split snapshot");
        return new SplitSessionState(fields[1],fields[2],flag(fields[3]),flag(fields[4]),Float.parseFloat(fields[5]),flag(fields[6]),flag(fields[7]),v2&&flag(fields[8]));
    }
    private static boolean flag(String value){if("1".equals(value))return true;if("0".equals(value))return false;throw new IllegalArgumentException("Invalid split flag");}
}
