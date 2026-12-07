package org.calibreport.probe;

public final class PdfViewStateTest {
    private static int checks;
    private static void check(boolean b,String name){if(!b)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    private static boolean reject(String s){try{PdfViewState.decode(s);return false;}catch(IllegalArgumentException e){return true;}}
    public static void main(String[] args){
        PdfViewState a=PdfViewState.load("");check(!a.widthFit&&!a.dark&&a.turns==0&&a.zoom==1&&a.bookmarks.isEmpty(),"old records use default viewport");
        check(PdfViewState.fit(400,800,600,1200,false,0)==400f/600,"fit page portrait");
        check(PdfViewState.fit(400,800,600,1800,true,0)==400f/600,"fit width on tall page");
        check(PdfViewState.fit(400,800,600,1800,false,1)==400f/1800,"rotated full page");
        check(PdfViewState.fit(400,800,600,1800,true,2)==400f/600,"180 degree rotation");
        check(PdfViewState.fit(400,800,600,1800,true,3)==400f/1800,"270 degree rotation");
        check(PdfViewState.fit(0,800,600,1200,false,0)==1,"initial zero-size view");
        check(a.toggle(19)&&a.toggle(3)&&a.bookmarks.first()==3,"ordered page bookmarks");
        check(a.toggle(19)&&!a.bookmarks.contains(19),"toggle remove bookmark");
        check(!a.toggle(-1),"negative page rejected");
        a.toggle(120);a.widthFit=true;a.dark=true;a.turns=3;a.zoom=2.75f;
        PdfViewState b=PdfViewState.decode(a.encode());check(b.widthFit&&b.dark&&b.turns==3&&b.zoom==2.75f&&b.bookmarks.equals(a.bookmarks),"persistent settings and bookmarks round trip");
        b.restrict(100);check(b.bookmarks.size()==1&&b.bookmarks.contains(3),"out-of-range bookmark removed");
        check(reject("1;0;4;1;0;"),"invalid rotation rejected");
        check(reject("1;0;0;NaN;0;"),"NaN zoom rejected");
        check(reject("1;0;0;5;0;"),"excessive zoom rejected");
        check(reject("1;0;0;1;0;3,3"),"duplicate bookmark rejected");
        check(reject("1;0;0;1;0;-1"),"invalid bookmark rejected");
        check(reject("2;0;0;1;0;"),"unknown schema rejected");
        a.bookmarks.clear();for(int i=0;i<1000;i++)a.toggle(i);check(!a.toggle(1000)&&a.bookmarks.size()==1000,"bookmark limit");
        check(PdfViewState.decode(a.encode()).bookmarks.size()==1000,"maximum bookmark round trip");
        check(a.toggle(999)&&a.toggle(1000),"deleting bookmark frees slot");
        System.out.println(checks+" checks passed");
    }
}
