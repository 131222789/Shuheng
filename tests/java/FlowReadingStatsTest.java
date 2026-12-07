package org.calibreport.probe;

public class FlowReadingStatsTest {
    private static void verify(boolean value,String name){
        if(!value)throw new AssertionError(name);
        System.out.println("PASS "+name);
    }

    public static void main(String[] args){
        ReadingStats.Session s=new ReadingStats.Session(false,0,0,0);
        verify(s.sampleText(0,true,0,false,"already visible",-1).empty(),"opening is a baseline");
        verify(s.summary().equals("本次阅读 0秒，0字，0单词"),"deferred metadata still displays zero counts");
        verify(s.sampleText(2000,true,0,false,"unassisted movement",-1).words==0,"no gesture means time only");
        s.swipe(3800);
        ReadingStats.Amount mixed=s.sampleText(4000,true,0,false,"чита́ю 中文 𠀀 word",-1);
        verify(mixed.chars==3&&mixed.words==2&&mixed.millis==2000,"mixed scripts use the text interval");
        ReadingStats.Amount continued=s.sampleText(6000,true,0,true,"́ю книгу",'а');
        verify(continued.words==1,"a word spanning the sample boundary counts once");
        verify(s.sampleText(8000,true,0,true,"中文",'文').chars==2,"Han characters count independently");
        verify(s.sampleText(10000,true,1,true,"skipped chapter",-1).words==0,"direct navigation gives no reading volume");
        verify(s.sampleText(12000,false,1,true,"menu",-1).empty(),"hidden view gives no time or volume");
        verify(s.sampleText(14000,true,1,true,"resume",-1).empty(),"return from menu is a baseline");
        verify(s.sampleText(16000,true,1,true,"字".repeat(200),-1).chars==0,"old speed threshold still rejects flings");
        verify(s.sampleText(18000,true,1,true,"字".repeat(4097),-1).chars==0,"oversize intervals are ignored");
        s.reset();
        verify(s.sampleText(20000,true,1,true,"background interval",-1).empty(),"background interval is ignored");
        verify(s.sampleText(22000,true,1,true,"",-1).millis==2000,"time still counts on an image or stationary page");
        verify(s.summary().contains("5字，3单词"),"session totals include the observed characters and words");
    }
}
