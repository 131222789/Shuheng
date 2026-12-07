package org.calibreport.probe;

import java.io.IOException;
import java.text.BreakIterator;
import java.util.*;

/** Reconstruct the reader's sanitized light-DOM text and its search projection.
 * Keep the allowlist in sync with continuous_reader.js. Never treat index offsets
 * as reader offsets, or guess a match at another location. */
final class SearchQuoteExtractor {
    private static Set<String> tags(String s){return new HashSet<>(Arrays.asList(s.split(" ")));}
    static final Set<String> ALLOWED=tags("div span p h1 h2 h3 h4 h5 h6 a img br hr b i u s em strong small big sub sup blockquote pre code kbd samp var q cite abbr dfn del ins mark ruby rt rp rtc ul ol li dl dt dd table caption colgroup col thead tbody tfoot tr td th section article aside header footer nav main figure figcaption address wbr center font svg g path rect circle ellipse line polyline polygon image text tspan defs clipPath linearGradient radialGradient stop use symbol desc");
    static final Set<String> MATH_ALLOWED=tags("math mrow mi mn mo mtext mspace ms mfrac msqrt mroot msub msup msubsup munder mover munderover mmultiscripts mprescripts none mtable mtr mtd mstyle merror mpadded mphantom menclose mfenced semantics");
    private static final Set<String> IGNORE=tags("script style title head img math rt rp rtc"),SEMANTIC=tags("p h1 h2 h3 h4 h5 h6 li dt dd pre caption figcaption td th"),CONTAINER=tags("div section article blockquote aside header footer main figure address");
    static final String[] LABELS={"命中词句","完整句子","完整段落","段内前后各一句","段内前后各三句","前后各 50 字符","前后各 150 字符","前后各 300 字符","前后各 500 字符"};
    static final class Node {
        final String tag,text,tail; final List<Node> children;
        Node(String tag,String text,String tail,List<Node> children){this.tag=tag;this.text=text;this.tail=tail;this.children=children;}
    }
    private static final class Block {final int start; int end;Block(int s){start=s;}}
    private static final class Part {final int start,end,raw;final Block block;Part(int s,int e,int r,Block b){start=s;end=e;raw=r;block=b;}}
    static final class Slice {
        final int start;final String text,before,after;
        Slice(int s,String t,String b,String a){start=s;text=t;before=b;after=a;}
    }
    static List<String> identity(String book,String path,Slice slice){return Arrays.asList(book,path,Integer.toString(slice.start),slice.text);}
    static final class Chapter {
        final String raw,flat;final List<Part> parts;
        Chapter(Node body)throws IOException{
            if(!"body".equals(body.tag))throw new IOException("缺少正文");Builder b=new Builder();b.add(body.text,false,null);for(Node n:body.children){b.walk(n,false,null,null,0);b.add(n.tail,false,null);}raw=b.raw.toString();flat=b.flat.toString();parts=b.parts;
        }
        private Part find(int offset){int lo=0,hi=parts.size()-1;while(lo<=hi){int i=(lo+hi)>>>1;Part p=parts.get(i);if(offset<p.start)hi=i-1;else if(offset>=p.end)lo=i+1;else return p;}return null;}
        Map<String,Slice> extract(int offset,String match,String before,String after)throws IOException{return extract(offset,match,before,after,null);}
        Slice extractRange(int offset,String match,String before,String after,String range)throws IOException{return extract(offset,match,before,after,range).get(range);}
        private Map<String,Slice> extract(int offset,String match,String before,String after,String only)throws IOException{
            if(match==null||match.isEmpty()||offset<0||offset>flat.length()-match.length())throw new IOException("索引位置无效");int end=offset+match.length();
            if(!flat.substring(offset,end).equals(match)||!flat.substring(Math.max(0,offset-75),offset).equals(before)||!flat.substring(end,Math.min(flat.length(),end+75)).equals(after))throw new IOException("索引与正文不一致，请重建索引");
            Part a=find(offset),b=find(end-1);if(a==null||b==null)throw new IOException("命中位置不可映射");int start=a.raw+offset-a.start,stop=b.raw+end-b.start;
            if(!boundary(raw,start)||!boundary(raw,stop))throw new IOException("命中字符边界无效");
            LinkedHashMap<String,Slice> out=new LinkedHashMap<>();put(out,LABELS[0],start,stop,start,stop,false);
            if(!out.containsKey(LABELS[0]))throw new IOException("引文过长或为空");
            if((only==null||only.equals(LABELS[1])||only.equals(LABELS[2])||only.equals(LABELS[3])||only.equals(LABELS[4]))&&a.block!=null&&b.block!=null&&a.block.start<=start&&b.block.end>=stop){
                if(only==null||!only.equals(LABELS[2])){List<int[]> left=sentences(a.block),right=a.block==b.block?left:sentences(b.block);int i=sentence(left,start),j=sentence(right,stop-1);
                if(i>=0&&j>=0){put(out,LABELS[1],left.get(i)[0],right.get(j)[1],start,stop,true);for(int k:new int[]{1,3})put(out,LABELS[k==1?3:4],left.get(Math.max(0,i-k))[0],right.get(Math.min(right.size()-1,j+k))[1],start,stop,true);}}
                if(only==null||only.equals(LABELS[2]))put(out,LABELS[2],a.block.start,b.block.end,start,stop,true);
            }
            int[] lengths={50,150,300,500};for(int i=0;i<lengths.length;i++)if(only==null||only.equals(LABELS[5+i]))put(out,LABELS[5+i],Math.max(0,start-lengths[i]),Math.min(raw.length(),stop+lengths[i]),start,stop,false);
            LinkedHashMap<String,Slice> ordered=new LinkedHashMap<>();for(String label:LABELS)if(out.containsKey(label))ordered.put(label,out.get(label));return ordered;
        }
        private List<int[]> sentences(Block b){List<int[]> out=new ArrayList<>();if(b.end-b.start>100000)return out;BreakIterator it=BreakIterator.getSentenceInstance(Locale.ROOT);it.setText(raw.substring(b.start,b.end));int a=it.first();for(int z=it.next();z!=BreakIterator.DONE;a=z,z=it.next())out.add(new int[]{b.start+a,b.start+z});return out;}
        private static int sentence(List<int[]> list,int offset){for(int i=0;i<list.size();i++)if(list.get(i)[0]<=offset&&offset<list.get(i)[1])return i;return -1;}
        private void put(Map<String,Slice> out,String label,int a,int b,int start,int end,boolean trim){
            if(a<0||b>raw.length()||a>start||b<end||b<=a)return;
            if(trim){while(a<start&&Character.isWhitespace(raw.charAt(a)))a++;while(b>end&&Character.isWhitespace(raw.charAt(b-1)))b--;}
            if(!boundary(raw,a))a--;if(!boundary(raw,b))b++;if(b-a>QuoteStore.MAX_TEXT)return;String text=raw.substring(a,b);if(text.trim().isEmpty())return;
            int x=Math.max(0,a-QuoteStore.MAX_CONTEXT),y=Math.min(raw.length(),b+QuoteStore.MAX_CONTEXT);if(!boundary(raw,x))x++;if(!boundary(raw,y))y--;
            out.put(label,new Slice(a,text,raw.substring(x,a),raw.substring(b,y)));
        }
    }
    private static boolean boundary(String s,int i){return TextAnchor.boundary(s,i);}
    private static final class Builder {
        final StringBuilder raw=new StringBuilder(),flat=new StringBuilder();final List<Part> parts=new ArrayList<>();int count;
        void add(String text,boolean ignored,Block block)throws IOException{if(text.isEmpty())return;int r=raw.length();raw.append(text);if(raw.length()>BookLimits.REFLOW_CHAPTER)throw new IOException("章节过大");if(!ignored){int s=flat.length();flat.append(text);parts.add(new Part(s,flat.length(),r,block));}}
        void walk(Node n,boolean ignored,Block semantic,Block container,int depth)throws IOException{
            if(++count>100000||depth>100)throw new IOException("章节结构超过安全上限");if(!ALLOWED.contains(n.tag)&&!MATH_ALLOWED.contains(n.tag))return;
            ignored|=IGNORE.contains(n.tag);Block own=null;if(SEMANTIC.contains(n.tag)){own=semantic=new Block(raw.length());}else if(CONTAINER.contains(n.tag)){own=container=new Block(raw.length());}Block current=semantic!=null?semantic:container;
            add(n.text,ignored,current);for(Node c:n.children){walk(c,ignored,semantic,container,depth+1);add(c.tail,ignored,current);}if(own!=null)own.end=raw.length();
        }
    }
}
