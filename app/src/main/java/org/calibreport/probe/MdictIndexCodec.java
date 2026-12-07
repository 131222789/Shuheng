package org.calibreport.probe;

import java.nio.*;
import java.util.Arrays;

/** MDict 2.x public index masking (flag 2), not password/registration encryption. */
final class MdictIndexCodec {
    private static final int[] R={0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,7,4,13,1,10,6,15,3,12,0,9,5,2,14,11,8,3,10,14,4,9,15,8,1,2,7,0,6,13,11,5,12,1,9,11,10,0,8,12,4,13,3,7,15,14,5,6,2};
    private static final int[] S={11,14,15,12,5,8,7,9,11,13,14,15,6,7,9,8,7,6,8,13,11,9,7,15,7,12,15,9,11,7,13,12,11,13,6,7,14,9,13,15,14,8,13,6,5,12,7,5,11,12,14,15,14,15,9,8,9,14,5,6,8,6,5,12};
    private static final int[] RR={5,14,7,0,9,2,11,4,13,6,15,8,1,10,3,12,6,11,3,7,0,13,5,10,14,15,8,12,4,9,1,2,15,5,1,3,7,14,6,9,11,8,12,2,10,0,4,13,8,6,4,1,3,11,15,0,5,12,2,13,9,7,10,14};
    private static final int[] SS={8,9,9,11,13,15,15,5,7,7,8,11,14,14,12,6,9,13,15,7,12,8,9,11,7,7,12,7,6,15,13,11,9,7,15,11,8,6,6,14,12,13,5,14,13,13,7,5,15,5,8,11,14,14,6,14,6,9,12,9,12,5,15,8};
    private static int f(int round,int x,int y,int z){switch(round){case 0:return x^y^z;case 1:return (x&y)|(~x&z);case 2:return (x|~y)^z;default:return (x&z)|(y&~z);}}
    static byte[] digest(byte[] input){int len=((input.length+9+63)/64)*64;byte[] p=Arrays.copyOf(input,len);p[input.length]=(byte)128;ByteBuffer b=ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN);b.putLong(len-8,8L*input.length);int[] h={0x67452301,0xefcdab89,0x98badcfe,0x10325476},k={0,0x5a827999,0x6ed9eba1,0x8f1bbcdc},kk={0x50a28be6,0x5c4dd124,0x6d703ef3,0};for(int off=0;off<len;off+=64){int[] w=new int[16];for(int i=0;i<16;i++)w[i]=b.getInt(off+4*i);int a=h[0],c=h[2],d=h[3],e=h[1],aa=a,cc=c,dd=d,ee=e;for(int i=0;i<64;i++){int t=Integer.rotateLeft(a+f(i/16,e,c,d)+w[R[i]]+k[i/16],S[i]);a=d;d=c;c=e;e=t;t=Integer.rotateLeft(aa+f(3-i/16,ee,cc,dd)+w[RR[i]]+kk[i/16],SS[i]);aa=dd;dd=cc;cc=ee;ee=t;}int t=h[1]+c+dd;h[1]=h[2]+d+aa;h[2]=h[3]+a+ee;h[3]=h[0]+e+cc;h[0]=t;}ByteBuffer out=ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);for(int x:h)out.putInt(x);return out.array();}
    static void unmask(byte[] block){if(block.length<8)throw new IllegalArgumentException("short index");byte[] seed={block[4],block[5],block[6],block[7],(byte)0x95,0x36,0,0};byte[] key=digest(seed);int prev=0x36;for(int i=8;i<block.length;i++){int c=block[i]&255;block[i]=(byte)(((c>>>4)|(c<<4))^prev^(i-8)^key[(i-8)&15]);prev=c;}}
}
