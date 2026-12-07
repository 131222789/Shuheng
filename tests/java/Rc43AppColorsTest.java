package org.calibreport.probe;
public class Rc43AppColorsTest {
 public static void main(String[] args){String[] good={AppColors.DEFAULT,"#ffffff,#292929,#255b91","#dce7d9,#344438,#345d4b","#242424,#d1d1d1,#90bddf","#101010,#eeeeee,#aaccff"};for(String s:good)if(!AppColors.valid(s)||!AppColors.read(s).value.equals(s))throw new AssertionError(s);for(String s:new String[]{null,"#ffffff,#ffffff,#000000","#101010,#eeeeee,#111111","#ffffff,#000000,#00000000","#fff,#000,#333"})if(AppColors.valid(s)||!AppColors.read(s).value.equals(AppColors.DEFAULT))throw new AssertionError(s);if(Math.abs(AppColors.contrast(0xff000000,0xffffffff)-21)>1e-8)throw new AssertionError();System.out.println("PASS app color validation and contrast: 11 cases");}
}
