package org.calibreport.probe;

/** Session-local request gate. Only the latest search may publish or jump. */
final class LiveBookQuery {
    private volatile long generation;
    private volatile boolean closed;
    long next(){return ++generation;}
    boolean isOpen(){return !closed;}
    boolean current(long token){return !closed&&generation==token;}
    void invalidate(){++generation;}
    void close(){closed=true;invalidate();}
    static String term(String text){if(text==null)return "";String t=text.replace("\u00ad", "").trim();return t.length()>500?"":t;}
}
