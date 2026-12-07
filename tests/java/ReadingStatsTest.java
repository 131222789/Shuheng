package org.calibreport.probe;
public class ReadingStatsTest {
 static int n;static void ok(boolean b,String name){if(!b)throw new AssertionError(name);System.out.println("PASS "+(++n)+" "+name);}
 static boolean eq(double a,double b){return Math.abs(a-b)<0.00001;}
 public static void main(String[] args){
  ReadingStats.Amount a=ReadingStats.count("意识𠀀  чита́ю книги, hello world 123 日本語 한글");ok(a.chars==8,"Unicode Han including supplementary plane, kana/hangul count");ok(a.words==5,"Cyrillic, Latin, digits and combining accent");
  ReadingStats.Session s=new ReadingStats.Session(false,10000,5000,0);ok(s.sample(0,true,.20,0,false).empty(),"opening/restored position is baseline");ok(s.sample(2000,true,.20,0,false).millis==2000,"foreground dwell counted");s.swipe(3900);a=s.sample(4000,true,.202,0,false);ok(eq(a.chars,20)&&eq(a.words,10),"mixed language forward swipe estimate");
  a=s.sample(6000,true,.7,1,false);ok(a.chars==0&&a.words==0,"navigation epoch excludes skipped content");s.swipe(7900);a=s.sample(8000,true,.9,1,false);ok(a.chars==0&&a.words==0,"rapid large advance rejected");
  a=s.sample(10000,true,.85,1,false);ok(a.chars==0&&a.words==0,"backwards movement not credited");a=s.sample(12000,false,.85,1,false);ok(a.empty(),"menu or invisible sample not counted");a=s.sample(14000,true,.85,1,false);ok(a.empty(),"first sample after menu is baseline");a=s.sample(16000,true,.85,1,false);ok(a.millis==2000,"foreground time resumes");
  s.reset();ok(s.sample(50000,true,.86,1,false).empty(),"background interruption does not count");ok(s.sample(70000,true,.86,1,false).empty(),"long delayed callback rejected");ok(s.sample(140000,true,.86,1,false).empty(),"idle timeout");s.touch(142000);ok(s.sample(142000,true,.86,1,false).empty(),"first sample after idle excluded");ok(s.sample(144000,true,.86,1,false).millis==2000,"touch resumes timing");
  ReadingStats.Session auto=new ReadingStats.Session(false,1000,1000,0);auto.sample(0,true,0,0,true);a=auto.sample(2000,true,.01,0,true);ok(eq(a.chars,10)&&eq(a.words,10),"auto-scroll amount without touch");
  ReadingStats.Session p=new ReadingStats.Session(true,0,0,0);p.sample(0,true,10,0,false);long pages=0;for(int t=2000;t<=10000;t+=2000)pages+=p.sample(t,true,10,0,false).pages;ok(pages==1,"one page after eight seconds dwell");p.reset();p.sample(12000,true,10,0,false);for(int t=14000;t<=24000;t+=2000)pages+=p.sample(t,true,10,0,false).pages;ok(pages==1,"same page after background not double counted");p.sample(26000,true,100,0,false);ok(p.sample(28000,true,101,0,false).pages==0,"rapid browsing and skipped PDF pages not credited");for(int t=30000;t<=36000;t+=2000)pages+=p.sample(t,true,101,0,false).pages;ok(pages==2,"destination page counts only after dwell");
  ReadingStats.Amount total=new ReadingStats.Amount();total.add(a);ok(total.millis==a.millis&&total.words==a.words,"aggregation");
 }
}
