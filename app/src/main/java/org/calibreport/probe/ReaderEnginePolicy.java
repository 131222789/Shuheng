package org.calibreport.probe;

/** Unified reflow routing; full conversion is retained for text-index jumps. */
final class ReaderEnginePolicy {
    private ReaderEnginePolicy() {}
    static boolean reflowable(String format) {
        if(format==null)return false;
        switch(format.toUpperCase(java.util.Locale.ROOT)) {
            case "EPUB": case "TXT": case "FB2": case "FB2.ZIP": case "MOBI": case "AZW3":
            case "DOCX": case "RTF": case "HTML": case "MD": case "MARKDOWN": return true;
            default: return false;
        }
    }
    static boolean requested(String format) {return reflowable(format);}
    static boolean deferredRequested(String format,boolean crossHit) {
        return "EPUB".equalsIgnoreCase(format) && !crossHit;
    }
    static boolean compatible(boolean comic, String progression, boolean maths, boolean smil) {
        return !comic && !smil;
    }
    static boolean chapterCompatible(boolean html, boolean virtualized, long size) {
        return html && !virtualized && size>=0 && size<=BookLimits.REFLOW_CHAPTER;
    }
}
