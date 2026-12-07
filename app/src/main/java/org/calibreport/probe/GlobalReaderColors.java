package org.calibreport.probe;

/** Shared configuration access for the library and reader color management page.
 *  Appearance snapshots remain the only source of truth for reflowable books.
 */
final class GlobalReaderColors {
    static final String[] PRESETS={AppColors.DEFAULT,"#ffffff,#292929,#255b91","#dce7d9,#344438,#345d4b","#242424,#d1d1d1,#90bddf"};
    private static final String[] THEMES={"shuheng-app","shuheng-paper","shuheng-white","shuheng-green","shuheng-night","shuheng-custom"};
    private static final String[] LABELS={"跟随应用","暖纸","白色","浅绿","夜间","自定义"};
    private static final String KEY="shuheng.flow.appearance.v1";
    private static final String DEFAULTS="{theme:'shuheng-app',customColors:null,override:'smart',size:0,font:'思源宋体 CN VF',line:0,para:-1,left:18,right:18,top:12,bottom:12,color:'yellow',standard:'serif',serif:'',sans:'',mono:'',han:'',west:'',userCSS:''}";
    private static int index(String theme){for(int i=0;i<THEMES.length;i++)if(THEMES[i].equals(theme))return i;return -1;}
    static String label(String theme){int i=index(theme);return i<0?"未知":LABELS[i];}
    static boolean validReader(String raw){if(raw==null||!raw.matches("(?i)#[0-9a-f]{6},#[0-9a-f]{6},#[0-9a-f]{6}"))return false;String[] c=raw.split(",");int bg=rgb(c[0]);return AppColors.contrast(bg,rgb(c[1]))>=4.5&&AppColors.contrast(bg,rgb(c[2]))>=3;}
    private static int rgb(String hex){return 0xff000000|Integer.parseInt(hex.substring(1),16);}
    private static String prelude(){return "const k='"+KEY+"',defaults="+DEFAULTS+";if(location.origin!=='https://appassets.androidplatform.net'||!['/continuous-reader','/__library_backup__'].includes(location.pathname))throw Error('origin');const bookKey=x=>x&&x.startsWith(k+'.')&&/^[a-f0-9]{64}$/.test(x.slice(k.length+1));const parse=raw=>{if(raw===null)return {...defaults};const v=JSON.parse(raw);if(!v||typeof v!=='object'||Array.isArray(v))throw Error('appearance');return v;};const read=x=>parse(localStorage.getItem(x));";}
    static String readScript(){return "(function(){try{"+prelude()+"const global=read(k);let overrides=0;for(let i=0;i<localStorage.length;i++){const x=localStorage.key(i);if(bookKey(x)&&read(x).theme!=='shuheng-app')overrides++;}return {theme:global.theme||'shuheng-app',colors:Array.isArray(global.customColors)?global.customColors.join(','):'',overrides};}catch(e){return null;}})()";}
    static String writeScript(String theme,String colors,boolean all){
        if(index(theme)<0||("shuheng-custom".equals(theme)&&!validReader(colors))||all&&!"shuheng-app".equals(theme))throw new IllegalArgumentException("Invalid reader colors");
        String custom="null";if("shuheng-custom".equals(theme)){String[] c=colors.split(",");custom="['"+c[0]+"','"+c[1]+"','"+c[2]+"']";}
        return "(function(){const previous=[],written=[];try{"+prelude()+"const keys=[k];if("+all+"){for(let i=0;i<localStorage.length;i++){const x=localStorage.key(i);if(bookKey(x))keys.push(x);}}const next=keys.map(x=>{const raw=localStorage.getItem(x),v=parse(raw);previous.push([x,raw]);v.theme='"+theme+"';v.customColors="+custom+";return [x,JSON.stringify(v)];});for(const [x,v] of next){localStorage.setItem(x,v);written.push(x);if(localStorage.getItem(x)!==v)throw Error('write');}return true;}catch(e){for(let i=written.length-1;i>=0;i--){try{const [x,raw]=previous[i];if(raw===null)localStorage.removeItem(x);else localStorage.setItem(x,raw);}catch(ignored){}}return false;}})()";
    }
}
