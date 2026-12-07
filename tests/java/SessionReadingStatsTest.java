package org.calibreport.probe;
public class SessionReadingStatsTest {
  static int n; static void check(boolean b,String name){if(!b)throw new AssertionError(name);System.out.println("PASS "+(++n)+" "+name);}
  public static void main(String[] args){
    ReadingStats.Session s=new ReadingStats.Session(false,1000,2000,0);
    check(s.summary().equals("本次阅读 0秒，0字，0单词"),"new mixed session");
    s.sample(0,true,0,0,true);s.sample(2000,true,.01,0,true);
    check(s.summary().equals("本次阅读 2秒，10字，20单词"),"session sum of sample deltas");
    s.sample(4000,false,.01,0,false);s.reset();
    check(s.summary().equals("本次阅读 2秒，10字，20单词"),"menu and lifecycle reset preserve session total");
    s.sample(10000,true,.01,0,false);s.sample(12000,true,.01,0,false);
    check(s.summary().equals("本次阅读 4秒，10字，20单词"),"reading resumes without counting gap");
    check(new ReadingStats.Session(false,0,2000,12000).summary().equals("本次阅读 0秒，0单词"),"reopening starts fresh");
    ReadingStats.Session p=new ReadingStats.Session(true,0,0,0);p.sample(0,true,3,0,false);for(int i=2;i<=8;i+=2)p.sample(i*1000,true,3,0,false);
    check(p.summary().equals("本次阅读 8秒，1页"),"PDF page and time");
    check(ReadingStats.amountText(s.total).equals("10 字，20 单词"),"aggregate label without qualifiers");
    check(ReadingStats.compactDuration(3661000).equals("1小时1分1秒"),"compact long duration");
  }
}
