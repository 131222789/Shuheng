package org.calibreport.probe;

/** Virtual vertical document, with optional two-page rows; no page bitmaps. */
final class PdfStripLayout {
    final int[] widths, heights;
    final double[] tops;
    final float[] ws, hs, offsets, rowWidths, rowHeights;
    final int[] firsts, lasts;
    float vw,vh,zoom,gap;int turns;
    boolean widthFit, spread;
    double total;
    PdfStripLayout(int[] widths,int[] heights){if(widths.length==0||widths.length!=heights.length)throw new IllegalArgumentException("page dimensions");this.widths=widths;this.heights=heights;int n=widths.length;tops=new double[n];ws=new float[n];hs=new float[n];offsets=new float[n];rowWidths=new float[n];rowHeights=new float[n];firsts=new int[n];lasts=new int[n];}
    int count(){return tops.length;}
    void build(float width,float height,float zoom,boolean widthFit,int turns,float gap){build(width,height,zoom,widthFit,turns,gap,false,true,false);}
    void build(float width,float height,float zoom,boolean widthFit,int turns,float gap,boolean spread,boolean cover,boolean rtl){
        this.vw=Math.max(1,width);this.vh=Math.max(1,height);this.zoom=zoom;this.widthFit=widthFit;this.turns=turns;this.gap=Math.max(0,gap);this.spread=spread;
        double y=0;
        for(int i=0;i<count();){
            int last=spread&&!(cover&&i==0)&&i+1<count()?i+1:i;
            float rawW=0,rawH=0;
            for(int p=i;p<=last;p++){float w=Math.max(1,widths[p]),h=Math.max(1,heights[p]);rawW+=(turns&1)==0?w:h;rawH=Math.max(rawH,(turns&1)==0?h:w);}
            float gutter=last==i?0:Math.min(this.gap,vw/4);
            float scale=PdfViewState.fit(Math.max(1,vw-gutter),vh,rawW,rawH,widthFit,0)*zoom;
            float rowW=0,rowH=0;
            for(int p=i;p<=last;p++){float w=Math.max(1,widths[p]),h=Math.max(1,heights[p]);ws[p]=Math.max(1,((turns&1)==0?w:h)*scale);hs[p]=Math.max(1,((turns&1)==0?h:w)*scale);rowW+=ws[p];rowH=Math.max(rowH,hs[p]);}
            rowW+=gutter;float x=-rowW/2;
            for(int p=i;p<=last;p++){tops[p]=y;firsts[p]=i;lasts[p]=last;rowWidths[p]=rowW;rowHeights[p]=rowH;float off=x+ws[p]/2;offsets[p]=rtl?-off:off;x+=ws[p]+gutter;}
            y+=rowH+this.gap;i=last+1;
        }
        total=y-this.gap;
    }
    int first(int p){return firsts[p];}
    int last(int p){return lasts[p];}
    int adjacent(int p,int direction){return direction<0?first(p)-1:last(p)+1;}
    double maxScroll(){return Math.max(0,total-vh);}
    double clamp(double y){return Math.max(0,Math.min(maxScroll(),y));}
    int at(double y){int lo=0,hi=count()-1;while(lo<hi){int m=(lo+hi+1)>>>1;if(tops[m]<=y)lo=m;else hi=m-1;}return first(lo);}
    int focus(double scroll,float screenY){double y=scroll+screenY;int p=at(y),next=last(p)+1;if(next<count()&&y>tops[p]+rowHeights[p]+gap/2)p=next;return p;}
    int current(double scroll){if(scroll<=0)return 0;if(scroll>=maxScroll())return spread?first(count()-1):count()-1;return focus(scroll,vh/2);}
    int current(double scroll,int preferred){int p=current(scroll);if(!spread)return p;if(preferred>=first(p)&&preferred<=last(p)&&visible(preferred,scroll))return preferred;for(int i=first(p);i<=last(p);i++)if(visible(i,scroll))return i;return p;}
    boolean visible(int p,double scroll){return tops[p]+hs[p]>scroll&&tops[p]<scroll+vh;}
    float savedFraction(int p,double scroll){return maxScroll()>0&&scroll>=maxScroll()?-2f:fraction(p,scroll+vh/2);}
    double restore(int p,float fraction){return fraction==-2f?maxScroll():fraction<0?jump(p):anchor(p,fraction,vh/2);}
    float fraction(int p,double y){return (float)Math.max(0,Math.min(1,(y-tops[p])/hs[p]));}
    double anchor(int p,float fraction,float screenY){p=Math.max(0,Math.min(count()-1,p));return clamp(tops[p]+hs[p]*Math.max(0,Math.min(1,fraction))-screenY);}
    double jump(int p){return clamp(tops[p]-Math.max(0,(vh-rowHeights[p])/2));}
    // A paged row is centered when shorter than the viewport; taller rows pan locally.
    double pagedTop(int p){return tops[p]-Math.max(0,(vh-rowHeights[p])/2);}
    double pagedBottom(int p){return pagedTop(p)+Math.max(0,rowHeights[p]-vh);}
    double pagedClamp(int p,double y){return Math.max(pagedTop(p),Math.min(pagedBottom(p),y));}
    double pagedAnchor(int p,float fraction,float screenY){return pagedClamp(p,tops[p]+hs[p]*Math.max(0,Math.min(1,fraction))-screenY);}
    double pagedRestore(int p,float fraction){return fraction==-2f?pagedBottom(p):fraction<0?pagedTop(p):pagedAnchor(p,fraction,vh/2);}
    float unrotatedW(int p){return (turns&1)==0?ws[p]:hs[p];}
    float unrotatedH(int p){return (turns&1)==0?hs[p]:ws[p];}
    float limitX(int p){return Math.max(0,(rowWidths[p]-vw)/2);}
    float centerX(int p,float pan){return vw/2+offsets[p]+Math.max(-limitX(p),Math.min(limitX(p),pan));}
    float centerY(int p,double scroll){return (float)(tops[p]-scroll+hs[p]/2);}
    int hit(double scroll,float x,float y,float pan){int first=at(scroll+y);for(int p=first;p<=last(first);p++)if(scroll+y>=tops[p]&&scroll+y<=tops[p]+hs[p]&&Math.abs(x-centerX(p,pan))<=ws[p]/2)return p;return -1;}
}
