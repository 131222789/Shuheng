package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.nio.file.*;
import java.security.MessageDigest;

/** Read actual OpenType family names. No guessed family names or external file routes. */
final class SystemFontCatalog {
    private static final long MAX_FONT=64L*1024*1024;
    private static final int TTC=0x74746366, TTF=0x00010000, OTF=0x4f54544f, HEAD=0x68656164, NAME=0x6e616d65, OS2=0x4f532f32;
    static final class Table {
        final int tag, checksum; final long offset,length;
        Table(int tag,int checksum,long offset,long length){this.tag=tag;this.checksum=checksum;this.offset=offset;this.length=length;}
    }
    static final class Face {
        final File file; final int index, magic, weight; final boolean italic; final String family; final List<Table> tables;
        String id;
        final long sourceSize,sourceModified;
        final String resourceVersion;
        private String currentVersion(){return digest("face-v1\n"+file.getPath()+"\n"+file.length()+"\n"+file.lastModified()+"\n"+index);}
        Face(File file,int index,int magic,String family,int weight,boolean italic,List<Table> tables){this.file=file;this.index=index;this.magic=magic;this.family=family;this.weight=weight;this.italic=italic;this.tables=tables;sourceSize=file.length();sourceModified=file.lastModified();resourceVersion=currentVersion();}
        String version(){return resourceVersion;}
        String mime(){return magic==OTF?"font/otf":"font/ttf";}
        InputStream open(File cache)throws IOException{
            if(!file.isFile()||file.length()!=sourceSize||file.lastModified()!=sourceModified)throw new IOException("font file changed");
            if(index<0)return new FileInputStream(file);
            return openCollection(this,cache);
        }
    }
    final Map<String,List<Face>> families;
    final Map<String,Face> byId;
    private SystemFontCatalog(Map<String,List<Face>> families,Map<String,Face> byId){this.families=Collections.unmodifiableMap(families);this.byId=Collections.unmodifiableMap(byId);}
    static SystemFontCatalog read(Collection<File> files){
        TreeMap<String,List<Face>> groups=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        TreeSet<File> unique=canonicalFiles(files);
        int seen=0;
        for(File file:unique){if(++seen>2048)break;try(RandomAccessFile in=new RandomAccessFile(file,"r")){
            if(in.length()<12||in.length()>MAX_FONT)continue;
            int magic=in.readInt();if(magic==TTC){in.readInt();long count=u32(in);if(count<1||count>128||12+4*count>in.length())continue;long[] offsets=new long[(int)count];for(int i=0;i<count;i++)offsets[i]=u32(in);for(int i=0;i<count;i++)try{add(groups,readFace(file,in,offsets[i],i));}catch(IOException|RuntimeException ignored){}}
            else add(groups,readFace(file,in,0,-1));
        }catch(IOException|RuntimeException ignored){}}
        // One best face per weight/style. Retain regular and genuine bold/italic faces.
        Map<String,Face> ids=new LinkedHashMap<>();Map<String,List<Face>> result=new LinkedHashMap<>();int next=0;
        for(Map.Entry<String,List<Face>> entry:groups.entrySet()){
            List<Face> all=entry.getValue(),chosen=new ArrayList<>();
            for(boolean italic:new boolean[]{false,true})for(int target:new int[]{400,700}){
                Face best=null;int distance=Integer.MAX_VALUE;
                for(Face face:all){if(face.italic!=italic)continue;int d=Math.abs(face.weight-target);if(d<distance){distance=d;best=face;}}
                if(best!=null&&!chosen.contains(best)&&(target==400||distance<=150))chosen.add(best);
            }
            if(chosen.isEmpty())continue;
            // A family with only an italic face is still a genuine installed family.
            for(Face face:chosen){face.id=Integer.toString(++next);ids.put(face.id,face);}
            result.put(entry.getKey(),Collections.unmodifiableList(chosen));
        }
        return new SystemFontCatalog(result,ids);
    }
    private static TreeSet<File> canonicalFiles(Collection<File> files){
        TreeSet<File> unique=new TreeSet<>(Comparator.comparing(File::getPath));
        for(File file:files)try{if(file!=null&&file.isFile()&&file.canRead())unique.add(file.getCanonicalFile());}catch(IOException|SecurityException ignored){}
        return unique;
    }
    private static String digest(String value){
        try{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));StringBuilder b=new StringBuilder(64);for(byte x:bytes){int n=x&255;b.append(Character.forDigit(n>>>4,16)).append(Character.forDigit(n&15,16));}return b.toString();}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static String fingerprint(Collection<File> files){StringBuilder b=new StringBuilder("catalog-v1\n");for(File f:files)b.append(f.getPath()).append('\n').append(f.length()).append('\n').append(f.lastModified()).append('\n');return digest(b.toString());}
    private static final long MAX_CATALOG=8L*1024*1024, MAX_CONVERTED=128L*1024*1024;
    static SystemFontCatalog readCached(Collection<File> files,File cache){
        TreeSet<File> allowed=canonicalFiles(files);String fp=fingerprint(allowed);File data=new File(cache,"shuheng-font-catalog-v1.bin");
        if(data.isFile()&&data.length()<=MAX_CATALOG)try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(data)))){
            if(!fp.equals(in.readUTF()))throw new IOException("font list changed");int count=in.readInt();if(count<0||count>8192)throw new IOException("font count");
            Map<String,List<Face>> groups=new LinkedHashMap<>();Map<String,Face> ids=new LinkedHashMap<>();Set<File> permitted=new HashSet<>(allowed);
            for(int i=0;i<count;i++){
                File f=new File(in.readUTF());int index=in.readInt(),magic=in.readInt(),weight=in.readInt();boolean italic=in.readBoolean();String name=in.readUTF();int tables=in.readInt();
                if(!permitted.contains(f)||index< -1||index>=128||(magic!=TTF&&magic!=OTF)||weight<100||weight>900||!validName(name)||tables<1||tables>256)throw new IOException("invalid cached font");
                List<Table> ts=new ArrayList<>();long total=12+16L*tables;for(int k=0;k<tables;k++){int tag=in.readInt(),sum=in.readInt();long off=in.readLong(),len=in.readLong();if(!range(off,len,f.length()))throw new IOException("cached table range");total+=(len+3)&~3L;if(total>MAX_FONT)throw new IOException("cached font size");ts.add(new Table(tag,sum,off,len));}
                Face face=new Face(f,index,magic,name,weight,italic,ts);face.id=Integer.toString(i+1);ids.put(face.id,face);add(groups,face);
            }
            if(in.read()!=-1)throw new IOException("trailing catalog data");groups.replaceAll((k,v)->Collections.unmodifiableList(v));return new SystemFontCatalog(groups,ids);
        }catch(IOException|RuntimeException ignored){}
        SystemFontCatalog result=read(allowed);File temp=null;
        try{if(!cache.isDirectory()&&!cache.mkdirs())return result;temp=File.createTempFile("font-catalog-", ".tmp",cache);try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))){
            out.writeUTF(fp);out.writeInt(result.byId.size());for(Face f:result.byId.values()){out.writeUTF(f.file.getPath());out.writeInt(f.index);out.writeInt(f.magic);out.writeInt(f.weight);out.writeBoolean(f.italic);out.writeUTF(f.family);out.writeInt(f.tables.size());for(Table t:f.tables){out.writeInt(t.tag);out.writeInt(t.checksum);out.writeLong(t.offset);out.writeLong(t.length);}}
        }if(temp.length()<=MAX_CATALOG&&fp.equals(fingerprint(allowed)))replace(temp,data);}catch(IOException|RuntimeException ignored){}finally{if(temp!=null)temp.delete();}return result;
    }
    private static void replace(File temp,File dest)throws IOException{try{Files.move(temp.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(temp.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING);}}
    private static synchronized InputStream openCollection(Face face,File cache)throws IOException{
        File dir=new File(cache,"shuheng-font-faces-v1");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("font cache directory");
        String version=face.version();File dest=new File(dir,version+".sfnt");long expected=12+16L*face.tables.size();for(Table t:face.tables)expected+=(t.length+3)&~3L;
        if(!dest.isFile()||dest.length()!=expected){File temp=File.createTempFile("face-", ".tmp",dir);try{writeStandalone(face,temp);if(temp.length()!=expected||!version.equals(face.currentVersion()))throw new IOException("font changed while converting");replace(temp,dest);}finally{temp.delete();}}
        dest.setLastModified(System.currentTimeMillis());InputStream stream=new FileInputStream(dest);trimFaces(dir,dest);return stream;
    }
    private static void trimFaces(File dir,File keep){File[] files=dir.listFiles(f->f.isFile()&&f.getName().matches("[a-f0-9]{64}\\.sfnt"));if(files==null)return;long size=0;for(File f:files)size+=f.length();Arrays.sort(files,Comparator.comparingLong(File::lastModified));for(File f:files){if(size<=MAX_CONVERTED)break;if(keep==null||!f.equals(keep)){long n=f.length();if(f.delete())size-=n;}}}
    static synchronized void sweepCache(File cache){
        long cutoff=System.currentTimeMillis()-24L*60*60*1000;
        File dir=new File(cache,"shuheng-font-faces-v1");for(File parent:new File[]{cache,dir}){File[] files=parent.listFiles(f->f.isFile()&&f.lastModified()<cutoff&&f.getName().matches(parent.equals(cache)?"(?:font-catalog-.+\\.tmp|shuheng-font-.+\\.sfnt)":"face-.+\\.tmp"));if(files!=null)for(File f:files)f.delete();}trimFaces(dir,null);
    }
    private static void add(Map<String,List<Face>> groups,Face f){if(f!=null)groups.computeIfAbsent(f.family,k->new ArrayList<>()).add(f);}
    private static long u32(RandomAccessFile in)throws IOException{return Integer.toUnsignedLong(in.readInt());}
    private static boolean range(long off,long len,long size){return off>=0&&len>=0&&off<=size&&len<=size-off;}
    private static Face readFace(File file,RandomAccessFile in,long base,int index)throws IOException{
        long size=in.length();if(!range(base,12,size))return null;in.seek(base);int magic=in.readInt();if(magic!=TTF&&magic!=OTF)return null;
        int count=in.readUnsignedShort();in.skipBytes(6);if(count<1||count>256||!range(base+12,16L*count,size))return null;
        List<Table> tables=new ArrayList<>();Table name=null,os2=null,head=null;long total=12+16L*count;
        for(int i=0;i<count;i++){int tag=in.readInt(),checksum=in.readInt();long off=u32(in),len=u32(in);if(!range(off,len,size))return null;total+=(len+3)&~3L;if(total>MAX_FONT)return null;Table t=new Table(tag,checksum,off,len);tables.add(t);if(tag==NAME)name=t;else if(tag==OS2)os2=t;else if(tag==HEAD)head=t;}
        if(name==null||head==null||head.length<54)return null;
        String family=readName(in,name,16);if(family==null)family=readName(in,name,1);if(!validName(family))return null;
        int weight=400;boolean italic=false;
        in.seek(head.offset+44);int style=in.readUnsignedShort();if((style&1)!=0)weight=700;italic=(style&2)!=0;
        if(os2!=null&&os2.length>=64){in.seek(os2.offset+4);int w=in.readUnsignedShort();if(w>=100&&w<=900)weight=w;in.seek(os2.offset+62);int selection=in.readUnsignedShort();italic=italic||(selection&1)!=0||(selection&512)!=0;}
        return new Face(file,index,magic,family,weight,italic,tables);
    }
    static boolean validName(String s){if(s==null||s.isEmpty()||s.length()>160)return false;for(int i=0;i<s.length();i++)if(Character.isISOControl(s.charAt(i)))return false;
        String n=s.toLowerCase(Locale.ROOT);return !Arrays.asList("serif","sans-serif","sans","monospace","mono","system-ui","cursive","fantasy","default","inherit","initial","unset","revert").contains(n)&&!n.startsWith("@");}
    private static String readName(RandomAccessFile in,Table t,int wanted)throws IOException{
        if(t.length<6)return null;in.seek(t.offset);int format=in.readUnsignedShort(),count=in.readUnsignedShort(),strings=in.readUnsignedShort();if(format>1||count>4096||6L+12L*count>t.length||strings>t.length)return null;
        String best=null;int rank=-1;
        for(int i=0;i<count;i++){in.seek(t.offset+6L+12L*i);int platform=in.readUnsignedShort(),encoding=in.readUnsignedShort(),language=in.readUnsignedShort(),id=in.readUnsignedShort(),len=in.readUnsignedShort(),off=in.readUnsignedShort();if(id!=wanted||len==0||len>2048||!range((long)strings+off,len,t.length))continue;
            int score;java.nio.charset.Charset charset;
            if(platform==3&&(encoding==0||encoding==1||encoding==10)){charset=StandardCharsets.UTF_16BE;score=language==0x409?100:language==0x804?85:70;}
            else if(platform==0){charset=StandardCharsets.UTF_16BE;score=90;}
            else if(platform==1&&encoding==0){charset=java.nio.charset.Charset.forName("x-MacRoman");score=language==0?60:40;}else continue;
            if(score<=rank||(charset==StandardCharsets.UTF_16BE&&(len&1)!=0))continue;byte[] data=new byte[len];in.seek(t.offset+strings+off);in.readFully(data);String s=new String(data,charset).trim();if(validName(s)&&s.indexOf('\ufffd')<0){best=s;rank=score;}
        }return best;
    }
    private static void writeStandalone(Face face,File dest)throws IOException{
        try(RandomAccessFile in=new RandomAccessFile(face.file,"r");RandomAccessFile out=new RandomAccessFile(dest,"rw")){
            int n=face.tables.size(),power=Integer.highestOneBit(n),search=power*16;out.writeInt(face.magic);out.writeShort(n);out.writeShort(search);out.writeShort(Integer.numberOfTrailingZeros(power));out.writeShort(n*16-search);
            long pos=12+16L*n,head=-1;for(Table t:face.tables){out.writeInt(t.tag);out.writeInt(t.checksum);out.writeInt((int)pos);out.writeInt((int)t.length);if(t.tag==HEAD)head=pos;pos+=(t.length+3)&~3L;}
            byte[] buffer=new byte[32768];for(Table t:face.tables){in.seek(t.offset);long left=t.length;while(left>0){int size=(int)Math.min(left,buffer.length);in.readFully(buffer,0,size);out.write(buffer,0,size);left-=size;}for(int p=0;p<((4-t.length%4)%4);p++)out.writeByte(0);}
            if(head<0)throw new IOException("missing head table");out.seek(head+8);out.writeInt(0);out.seek(0);long sum=0;while(out.getFilePointer()<out.length()){int len=(int)Math.min(buffer.length,out.length()-out.getFilePointer());out.readFully(buffer,0,len);for(int i=0;i<len;i+=4)sum=(sum+(((long)(buffer[i]&255)<<24)|((long)(buffer[i+1]&255)<<16)|((long)(buffer[i+2]&255)<<8)|(buffer[i+3]&255)))&0xffffffffL;}out.seek(head+8);out.writeInt((int)(0xb1b0afbaL-sum));
        }
    }
}
