package org.calibreport.probe;

/** Conservative estimates; elapsedRealtime timestamps, never wall-clock intervals. */
final class ReadingStats {
    static final long IDLE=120_000, MAX_GAP=5_000, PDF_DWELL=8_000;
    static final class Amount {
        long millis, pages; double chars, words;
        void add(Amount a){millis+=a.millis;pages+=a.pages;chars+=a.chars;words+=a.words;}
        boolean empty(){return millis==0&&pages==0&&chars==0&&words==0;}
    }
    static Amount count(CharSequence text){return count(text,false);}
    private static boolean cjk(int cp){
        Character.UnicodeScript script=Character.UnicodeScript.of(cp);
        return script==Character.UnicodeScript.HAN||script==Character.UnicodeScript.HIRAGANA||
            script==Character.UnicodeScript.KATAKANA||script==Character.UnicodeScript.HANGUL;
    }
    private static Amount count(CharSequence text,boolean word){
        Amount amount=new Amount();
        for(int i=0;i<text.length();){
            int cp=Character.codePointAt(text,i);
            i+=Character.charCount(cp);
            if(cjk(cp)){amount.chars++;word=false;}
            else if(Character.isLetterOrDigit(cp)){if(!word)amount.words++;word=true;}
            else if(Character.getType(cp)!=Character.NON_SPACING_MARK&&
                    Character.getType(cp)!=Character.COMBINING_SPACING_MARK)word=false;
        }
        return amount;
    }
    static final int MAX_TEXT_INTERVAL=4096;
    // UI uses compact units without redundant estimate qualifiers.
    static String amountText(Amount a){java.util.List<String> units=new java.util.ArrayList<>();if(Math.round(a.chars)>0)units.add(String.format(java.util.Locale.CHINA,"%,d 字",Math.round(a.chars)));if(Math.round(a.words)>0)units.add(String.format(java.util.Locale.CHINA,"%,d 单词",Math.round(a.words)));if(a.pages>0)units.add(String.format(java.util.Locale.CHINA,"%,d 页",a.pages));return units.isEmpty()?"阅读量：0":String.join("，",units);}
    static String compactDuration(long ms){long sec=ms/1000;return (sec>=3600?sec/3600+"小时":"")+(sec>=60?sec/60%60+"分":"")+sec%60+"秒";}
    static final class Session {
        final boolean pdf; final double chars,words; final Amount total=new Amount();
        long last=-1, activity, swipe=-1, dwell, budget; boolean active, pageCounted, flowText; double position=Double.NaN; int epoch=-1;
        Session(boolean pdf,double chars,double words,long now){this.pdf=pdf;this.chars=chars;this.words=words;activity=now;}
        String summary(){StringBuilder b=new StringBuilder("本次阅读 ").append(compactDuration(total.millis));if(pdf){b.append("，").append(String.format(java.util.Locale.CHINA,"%,d页",total.pages));if(total.chars>0)b.append("，约").append(Math.round(total.chars)).append("字");if(total.words>0)b.append("，约").append(Math.round(total.words)).append("单词");}else{if(flowText||chars>0||total.chars>0)b.append("，").append(String.format(java.util.Locale.CHINA,"%,d字",Math.round(total.chars)));if(flowText||words>0||total.words>0)b.append("，").append(String.format(java.util.Locale.CHINA,"%,d单词",Math.round(total.words)));}return b.toString();}
        void touch(long now){activity=now;}
        void swipe(long now){touch(now);swipe=now;}
        void reset(){last=-1;active=false;if(!pdf)position=Double.NaN;budget=0;swipe=-1;dwell=0;}
        Amount sample(long now,boolean visible,double pos,int nav,boolean auto){
            return sample(now,visible,pos,nav,auto,null,-1);
        }
        Amount sampleFixed(long now,boolean visible,int page,Amount text){Amount a=sample(now,visible,page,0,false);if(a.pages>0&&text!=null){a.chars=text.chars;a.words=text.words;total.chars+=a.chars;total.words+=a.words;}return a;}
        Amount sampleText(long now,boolean visible,int nav,boolean auto,String text,int preceding){
            flowText=true;
            // No usable interval still permits foreground time to accumulate.
            return sample(now,visible,0,nav,auto,text,preceding);
        }
        private Amount sample(long now,boolean visible,double pos,int nav,boolean auto,String text,int preceding){
            Amount a=new Amount();boolean valid=Double.isFinite(pos)&&pos>=0&&(pdf||pos<=1);boolean ready=visible&&valid&&(auto||now-activity<=IDLE);
            long dt=last<0?0:now-last;boolean continuous=ready&&active&&dt>0&&dt<=MAX_GAP;last=now;active=ready;
            if(continuous){a.millis=dt;budget=Math.min(IDLE,budget+dt);}else budget=0;
            if(pdf){if(valid&&pos!=position){dwell=0;pageCounted=false;}if(continuous&&pos==position){dwell+=dt;if(!pageCounted&&dwell>=PDF_DWELL){a.pages=1;pageCounted=true;}}else if(!continuous)dwell=0;}
            else if(!continuous||nav!=epoch||!Double.isFinite(position)){budget=0;swipe=-1;}
            else if(pos!=position||(text!=null&&!text.isEmpty())){
                double delta=pos-position;
                boolean gesture=auto||(swipe>=0&&now-swipe<=8_000);
                if(gesture&&(text!=null?text.length()<=MAX_TEXT_INTERVAL:delta>0&&delta<=0.15)){
                    Amount interval=text==null?null:count(text,Character.isLetterOrDigit(preceding)&&!cjk(preceding));
                    double c=interval==null?delta*chars:interval.chars;
                    double w=interval==null?delta*words:interval.words;
                    double seconds=c/35+w/12;
                    if(seconds<=budget/1000.0){
                        a.chars=c;a.words=w;
                        budget=Math.max(0,budget-(long)Math.ceil(seconds*1000));
                    }else budget=0;
                }else budget=0;
            }
            if(!ready){swipe=-1;budget=0;}
            if(valid)position=pos;else if(!pdf)position=Double.NaN;epoch=nav;total.add(a);return a;
        }
    }
}
