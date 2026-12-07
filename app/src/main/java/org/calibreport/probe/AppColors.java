package org.calibreport.probe;

/** Platform-neutral, opaque RGB theme with a readable text/accent contrast. */
final class AppColors {
    static final String KEY="app_colors", DEFAULT="#f5f0e6,#302c27,#435d51";
    final int bg,fg,accent; final String value;
    private AppColors(String raw){value=raw;String[] v=raw.split(",");bg=rgb(v[0]);fg=rgb(v[1]);accent=rgb(v[2]);}
    private static int rgb(String s){return 0xff000000|Integer.parseInt(s.substring(1),16);}
    static boolean valid(String raw){if(raw==null||!raw.matches("(?i)#[0-9a-f]{6},#[0-9a-f]{6},#[0-9a-f]{6}"))return false;AppColors a=new AppColors(raw);return contrast(a.bg,a.fg)>=4.5&&contrast(a.bg,a.accent)>=4.5;}
    static AppColors read(String raw){return new AppColors(valid(raw)?raw:DEFAULT);}
    static double contrast(int a,int b){double x=lum(a),y=lum(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
    private static double channel(int v){double x=v/255d;return x<=.04045?x/12.92:Math.pow((x+.055)/1.055,2.4);}
    private static double lum(int c){return .2126*channel(c>>16&255)+.7152*channel(c>>8&255)+.0722*channel(c&255);}
}
