package org.calibreport.probe;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;

/** Bounded, offline RTF text adapter. No OLE, field execution or external resources. */
final class RtfImporter {
    static final long MAX=64L*1024*1024;
    static final Set<String> IGNORE=new HashSet<>(Arrays.asList("fonttbl","colortbl","stylesheet","info","pict","object","objdata","filetbl","listtable","listoverridetable","generator","header","headerl","headerr","headerf","footer","footerl","footerr","footerf","fldinst","annotation","datastore","themedata","xmlnstbl","nonshppict","shppict","shp","shpinst","pntext","listtext","footnote","endnote","revtbl","rsidtbl","latentstyles","mmath","xmlopen","xmlclose","private","docvar"));
    static final class State {
        boolean skip,b,i,u,s; int uc=1,cp=1252; String align="";
        State copy(){State a=new State();a.skip=skip;a.b=b;a.i=i;a.u=u;a.s=s;a.uc=uc;a.cp=cp;a.align=align;return a;}
    }
    static Charset charset(int cp)throws IOException {try {switch(cp){case 65001:return StandardCharsets.UTF_8;case 10000:return Charset.forName("x-MacRoman");case 936:return Charset.forName("GBK");case 950:return Charset.forName("Big5");case 932:return Charset.forName("windows-31j");case 949:return Charset.forName("x-windows-949");case 1361:return Charset.forName("Johab");case 437:case 850:return Charset.forName("IBM"+cp);default:if(cp>=1250&&cp<=1258)return Charset.forName("windows-"+cp);throw new IOException("不支持的 RTF 代码页: "+cp);}}catch(IllegalArgumentException e){throw new IOException("设备不支持 RTF 代码页: "+cp,e);}}
    static void render(InputStream input, ExtraFormats.Pack pack)throws IOException {new Parser(input,pack).read();}
    private static final class Parser {
        final PushbackInputStream in; final ExtraFormats.Pack p; final Deque<State> stack=new ArrayDeque<>(); State st=new State();
        final ByteArrayOutputStream bytes=new ByteArrayOutputStream(); final StringBuilder run=new StringBuilder(), paragraph=new StringBuilder(), body=new StringBuilder();
        int fallback=0; long ops=0; boolean rootClosed=false;
        Parser(InputStream in,ExtraFormats.Pack p){this.in=new PushbackInputStream(new BufferedInputStream(in,65536),1);this.p=p;}
        IOException bad(String msg){return new IOException("RTF: "+msg);}
        void check()throws IOException{if((++ops&65535)==0)AdapterCache.check();}
        void decoded()throws IOException{if(bytes.size()==0)return;try{run.append(charset(st.cp).newDecoder().onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE).decode(ByteBuffer.wrap(bytes.toByteArray())));}finally{bytes.reset();}}
        void flushRun()throws IOException{decoded();if(run.length()==0)return;String v=ExtraFormats.esc(run.toString());run.setLength(0);if(st.b)v="<b>"+v+"</b>";if(st.i)v="<i>"+v+"</i>";if(st.u)v="<u>"+v+"</u>";if(st.s)v="<s>"+v+"</s>";paragraph.append(v);if(paragraph.length()>262144)flushParagraph();}
        void flushParagraph()throws IOException{if(paragraph.length()==0)return;body.append("<p");if(!st.align.isEmpty())body.append(" style=\"text-align:").append(st.align).append("\"");body.append('>').append(paragraph).append("</p>");paragraph.setLength(0);if(body.length()>=128000)page();}
        void page()throws IOException{if(body.length()>0){p.page(body.toString(),"第 "+(p.count+1)+" 节");body.setLength(0);}}
        void literal(int c)throws IOException{if(st.skip)return;if(fallback>0){fallback--;return;}bytes.write(c);if(bytes.size()>=65536){ // avoid splitting multibyte sequences: keep a bounded run, reject pathological text
                if(bytes.size()>262144)throw bad("单个连续字节文本过长");
            }}
        void unicode(char c)throws IOException{if(st.skip)return;if(fallback>0){fallback--;return;}decoded();run.append(c);if(run.length()>65536&&!Character.isHighSurrogate(c))flushRun();}
        void change()throws IOException{if(!st.skip)flushRun();}
        void groupOpen()throws IOException{change();if(stack.size()>=128)throw bad("分组嵌套过深");stack.push(st);st=st.copy();}
        void groupClose()throws IOException{if(stack.isEmpty())throw bad("多余右括号");change();if(stack.size()==1)flushParagraph();st=stack.pop();fallback=0;if(stack.isEmpty())rootClosed=true;}
        int hex(int c)throws IOException{int h=Character.digit((char)c,16);if(c<0||h<0)throw bad("十六进制转义损坏");return h;}
        static boolean letter(int c){return c>='a'&&c<='z'||c>='A'&&c<='Z';}
        static boolean digit(int c){return c>='0'&&c<='9';}
        void control()throws IOException{int c=in.read();if(c<0)throw bad("转义截断");if(!letter(c)){switch(c){case '\\':case '{':case '}':literal(c);break;case '\'':literal(hex(in.read())*16+hex(in.read()));break;case '*':change();st.skip=true;break;case '~':unicode('\u00a0');break;case '_':unicode('\u2011');break;case '-':unicode('\u00ad');break;case '\n':case '\r':break;default:break;}return;}
            StringBuilder w=new StringBuilder();while(letter(c)){if(w.length()>=64)throw bad("控制字过长");w.append((char)c);c=in.read();}boolean neg=c=='-';if(neg)c=in.read();long n=0;boolean arg=digit(c);while(digit(c)){n=n*10+c-'0';if(n>Integer.MAX_VALUE)throw bad("控制参数超限");c=in.read();}if(neg&&!arg)throw bad("控制参数无效");if(c!=-1&&c!=' ')in.unread(c);int v=(int)(neg?-n:n);String word=w.toString();
            if(word.equals("bin")){if(!arg||v<0||v>MAX)throw bad("二进制段大小无效");for(int k=0;k<v;k++){if(in.read()<0)throw bad("二进制段截断");check();}return;}
            if(IGNORE.contains(word)){change();st.skip=true;return;}if(st.skip)return;
            switch(word){case "ansi":change();st.cp=1252;break;case "mac":change();st.cp=10000;break;case "pc":change();st.cp=437;break;case "pca":change();st.cp=850;break;case "ansicpg":if(!arg)throw bad("缺失代码页");change();charset(v);st.cp=v;break;
                case "uc":if(!arg||v<0||v>32)throw bad("Unicode 回退长度无效");st.uc=v;break;
                case "u":if(!arg||v< -32768||v>65535)throw bad("Unicode 参数无效");fallback=0;unicode((char)v);fallback=st.uc;break;
                case "b":case "i":case "ul":case "ulnone":case "strike":case "plain":change();boolean on=!arg||v!=0;switch(word){case "b":st.b=on;break;case "i":st.i=on;break;case "ul":st.u=on;break;case "ulnone":st.u=false;break;case "strike":st.s=on;break;default:st.b=st.i=st.u=st.s=false;}break;
                case "pard":case "ql":case "qc":case "qr":case "qj":change();st.align=word.equals("qc")?"center":word.equals("qr")?"right":word.equals("qj")?"justify":"";break;
                case "par":case "sect":case "page":change();flushParagraph();if(!word.equals("par"))page();break;
                case "line":change();paragraph.append("<br/>");break;case "tab":unicode('\t');break;
                case "emdash":unicode('—');break;case "endash":unicode('–');break;case "lquote":unicode('‘');break;case "rquote":unicode('’');break;case "ldblquote":unicode('“');break;case "rdblquote":unicode('”');break;case "bullet":unicode('•');break;
                default:break;
            }
        }
        void read()throws IOException{byte[] sig=new byte[6];for(int i=0;i<sig.length;i++){int c=in.read();if(c<0)throw bad("文件头截断");sig[i]=(byte)c;}if(!Arrays.equals(sig,new byte[]{'{','\\','r','t','f','1'}))throw bad("不是 RTF 1.x 文档");groupOpen();int c;while((c=in.read())!=-1){check();if(rootClosed){if(c!=' '&&c!='\r'&&c!='\n'&&c!='\t'&&c!=0)throw bad("根分组后有多余数据");continue;}switch(c){case '{':groupOpen();break;case '}':groupClose();break;case '\\':control();break;case '\r':case '\n':break;default:literal(c);}}
            if(!rootClosed)throw bad("分组未闭合");flushRun();flushParagraph();page();}
    }
}
