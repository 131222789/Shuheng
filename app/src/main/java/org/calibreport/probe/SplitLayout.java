package org.calibreport.probe;

/** UI-independent two-pane geometry; fraction describes the first displayed pane. */
final class SplitLayout {
    private SplitLayout() {}
    static boolean sideBySide(int width,int height){return width>height;}
    static float clamp(float fraction,int available,int minPane){
        if(!Float.isFinite(fraction)||available<=0)return .5f;
        float lower=Math.min(.5f,Math.max(.25f,Math.max(0,minPane)/(float)available));
        return Math.max(lower,Math.min(1f-lower,fraction));
    }
    static float drag(float original,float delta,int available,int minPane){
        if(available<=0||!Float.isFinite(delta))return clamp(original,available,minPane);
        return clamp(original+delta/available,available,minPane);
    }
    static boolean distinct(String primary,String reference){return primary!=null&&reference!=null&&!primary.equals(reference);}
}
