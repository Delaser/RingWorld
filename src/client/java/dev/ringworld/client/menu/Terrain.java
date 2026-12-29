package dev.ringworld.client.menu;

import java.io.*;
import static java.lang.Math.*;

/**
 * Lossless Large display snapshot. Heights use a median edge predictor.
 * Colours repeat a neighbour or use a local palette, with a global fallback.
 * The five cap cells at each edge are reconstructed from the shell as before.
 * Only the offline tool computes frequencies. One rANS stream is read once,
 * before the first frame. No lookup tables are retained during animation.
 */
final class Terrain {
    static final int COLS=32768, ROWS=512, BORDER=5, END=ROWS-BORDER;
    static final int LOWER=1<<22, HEIGHT=250, COPY=1024, LOCAL=513;
    static final int HEADER=0x524D0002;

    private static int grad(int d){return min(2,max(-2,d))+2;}
    static int predictor(int a,int b,int c){
        return max(min(a,b),min(max(a,b),a+b-c));
    }
    static int heightModel(int a,int b,int c,int d){
        return ((grad(a-c)*5+grad(b-c))*5+grad(b-d))*2+(a==63 || b==63?1:0);
    }
    static int copyModel(int a,int b,int c,int d,int left,int up,int t,int h){
        int m=(a==b?1:0)|(a==c?2:0)|(b==c?4:0)|(b==d?8:0);
        return m | (left==h?16:0) | (up==h?32:0) | (t==h?64:0)
                | (h==63?128:0) | (min(a,b)<8?256:0) | (a==d?512:0);
    }
    static int localModel(int a,int b,int left,int up,int h){
        return min(LOCAL-1,abs(h-left)<=abs(h-up)?a:b);
    }

    private final byte[] stream;
    private int pos,state;
    private Terrain(DataInputStream s)throws IOException{
        state=s.readInt();
        stream=s.readAllBytes();
    }
    private int next(long[] tab,int bits){
        int v=state;
        long entry=tab[v&((1<<bits)-1)];
        v=(int)(entry>>>32)*(v>>>bits)+((int)entry>>>16);
        while(v<LOWER)v=v<<8|(stream[pos++]&255);
        state=v;
        return (int)entry&65535;
    }
    private static long[][] tables(DataInputStream s,int n,int bits)throws IOException{
        long[][] r=new long[n][];
        for(int i=0;i<n;i++){
            int count=s.readUnsignedShort();
            if(count==0)continue;
            long[] t=r[i]=new long[1<<bits];
            int j=0;
            while(count-->0){
                int symbol=s.readUnsignedShort(),freq=s.readUnsignedShort()+1;
                if(freq>t.length-j)throw new IOException("Oversized atlas interval");
                for(int k=0;k<freq;k++)t[j++]=((long)freq<<32)|(k<<16)|symbol;
            }
            if(j!=t.length)throw new IOException("Incomplete atlas model");
        }
        return r;
    }
    // The exported RGB factors into the original material, a tree flag and
    // deterministic slope lighting from the height field. Use exactly the
    // game's two rounding steps. Sparse edge exceptions carry literal RGB.
    static int light(int base,short[] h,int i){
        if((base&0x2000000)!=0)return base&0xffffff;
        int y=h[i],a=h[(i-ROWS)&(h.length-1)],b=h[(i+ROWS)&(h.length-1)],c=h[i-1],d=h[i+1];
        int rgb=base&0xffffff;
        if(a!=y||b!=y||c!=y||d!=y){
            int x=b-a,z=d-c;
            double normal=1.0/sqrt(1+(x*x+z*z)*.25);
            double rise=max(-1.,min(1.,(y-(a+b+c+d)*.25)/12.));
            double f=max(.72,min(1.04,.82+.18*normal+.045*rise));
            rgb=min(255,(int)((rgb>>16)*f+.5))<<16
                    | min(255,(int)((rgb>>8&255)*f+.5))<<8 | min(255,(int)((rgb&255)*f+.5));
        }
        if((base&0x1000000)!=0){
            int dy=h[i|513]-y;
            if(dy>=-2){
                int cover=min(4,max(0,a-y))+min(4,max(0,b-y))+min(4,max(0,c-y))+min(4,max(0,d-y));
                int bright=256-min(161,79+9*cover+6*min(6,max(0,dy)));
                rgb=(((rgb&0xff00ff)*bright+0x800080)>>>8&0xff00ff)
                        |(((rgb&0xff00)*bright+0x8000)>>>8&0xff00);
            }
        }
        return rgb;
    }
    static void load(short[] heights,int[] rgb)throws IOException{
        try(var in=new DataInputStream(new BufferedInputStream(Terrain.class.getResourceAsStream("/assets/ringworld/menu/large.bin"),65536))){
            if(in.readInt()!=HEADER||in.readInt()!=COLS||in.readInt()!=ROWS)throw new IOException("Wrong display map");
            int[] palette=new int[in.readUnsignedShort()];
            for(int i=0;i<palette.length;i++)palette[i]=in.readInt();
            var height=tables(in,HEIGHT,12);
            var copy=tables(in,COPY,9);
            var local=tables(in,LOCAL,11);
            var global=tables(in,1,16)[0];
            Terrain t=new Terrain(in);
            // Row zero is stored explicitly, all unused edge samples stay zero.
            for(int i=BORDER;i<END;i++)heights[i]=(short)(t.next(height[0],12)-512);
            for(int x=1;x<COLS;x++)for(int i=x*ROWS+BORDER,last=x*ROWS+END;i<last;i++){
                int a=heights[i-1],b=heights[i-ROWS],c=heights[i-ROWS-1],d=heights[i-ROWS+1];
                int sym=t.next(height[heightModel(a,b,c,d)],12);
                heights[i]=(short)(predictor(a,b,c)+sym-512);
            }
            for(int i=BORDER;i<END;i++)rgb[i]=t.next(global,16);
            for(int x=1;x<COLS;x++)for(int i=x*ROWS+BORDER,last=x*ROWS+END;i<last;i++){
                int a=rgb[i-1],b=rgb[i-ROWS],c=rgb[i-ROWS-1],d=rgb[i-ROWS+1];
                int l=heights[i-1],u=heights[i-ROWS],h=heights[i];
                int model=copyModel(a,b,c,d,l,u,heights[i-ROWS-1],h);
                rgb[i]=switch(t.next(copy[model],9)){
                    case 0 -> a;
                    case 1 -> b;
                    case 2 -> c;
                    case 3 -> d;
                    case 4 -> rgb[i-2];
                    case 5 -> rgb[i-2*ROWS];
                    default -> {
                        int k=t.next(local[localModel(a,b,l,u,h)],11);
                        yield k==65535?t.next(global,16):k;
                    }
                };
            }
            if(t.pos!=t.stream.length||t.state!=LOWER)throw new IOException("Damaged terrain stream");
            for(int x=0;x<COLS;x++)for(int i=x*ROWS+BORDER,last=x*ROWS+END;i<last;i++)rgb[i]=light(palette[rgb[i]],heights,i);
        }
    }
}
