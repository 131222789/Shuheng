package org.calibreport.probe;
public final class TextSyncMapTest {
    static int n;
    static void eq(double a,double b){if(Math.abs(a-b)>1e-8||!Double.isFinite(a))throw new AssertionError(a+" != "+b);n++;}
    static void ok(boolean v){if(!v)throw new AssertionError();n++;}
    public static void main(String[] args){
        TextSyncMap m=new TextSyncMap(2.25,12,4.5,15);
        eq(m.map(2.25,false,12),4.5);eq(m.map(4.5,true,15),2.25);
        eq(m.map(2.125,false,12),4.25);eq(m.map(2.625,false,12),4.75);
        eq(m.map(3.7,false,12),5.7);eq(m.map(5.7,true,15),3.7);
        eq(m.map(1.2,false,12),3.2);eq(m.map(3.2,true,15),1.2);
        for(int k=1;k<100;k++){double p=2+k/100.0;eq(m.map(m.map(p,false,12),true,15),p);}
        ok(Double.isNaN(m.map(1.5,false,13)));ok(Double.isNaN(m.map(0,true,15)));ok(Double.isNaN(m.map(Double.NaN,false,12)));
        TextSyncMap edge=new TextSyncMap(0,3,2.2,3);eq(edge.map(0,false,3),2.2);ok(Double.isNaN(edge.map(1,false,3)));
        System.out.println("Text sync map assertions: "+n);
    }
}
