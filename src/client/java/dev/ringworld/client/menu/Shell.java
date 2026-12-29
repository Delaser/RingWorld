package dev.ringworld.client.menu;

import java.io.*;
import java.util.zip.InflaterInputStream;

/**
 * Seed 297, default industrial panels. Same integer sampling as RingWallPattern
 * and same filters as RingWallTexture and ExportHull. Only relief changes on
 * the inner faces and the collapsed rim profile need to travel with the map.
 */
final class Shell {
    static final int COLS=16384, ROWS=768, HALF=256;
    private static final long BODY=0x52494D5F4D41544CL, FINE=0x46494E455F4D4154L,
            COARSE=0x434F415253454D41L, LIGHT=0x52494D5F41434354L;
    private static final int[] MATERIAL={4868682,3684408,5987165,6645857,10710354};

    private static long hash(long salt,int x,int y,int depth){
        long v=297L ^ salt ^ x*0x9E3779B97F4A7C15L ^ y*0xC2B2AE3D27D4EB4FL
                ^ depth*0x165667B19E3779F9L ^ (4L<<41);
        v=(v^(v>>>30))*0xBF58476D1CE4E5B9L;
        v=(v^(v>>>27))*0x94D049BB133111EBL;
        return v^(v>>>31);
    }
    private static int noise(long salt,int x,int y,int d){
        return (int)Long.remainderUnsigned(hash(salt,x,y,d),100);
    }
    // Per-column layout and rare accents. Keep the unfiltered 4-column
    // stripe for the hull so the 4x4 level never incurs double rounding.
    private static void column(int x,int d,int[] out,int base,int length){
        int w=11+noise(COARSE,x/67,d,3)%13;
        int offset=x+noise(BODY,x/67,d,4)%w, panel=offset/w, rel=offset%w;
        int h=8+noise(COARSE,panel,d,5)%11, dy=noise(BODY,panel,d,6)%h;
        for(int i=0;i<length;i++){
            int y=i-64;
            boolean rib=rel==0 || rel==w-1 && noise(FINE,panel,Math.floorDiv(y,5),d)<74
                    || (y+dy)%h==0;
            int roll=rib?76+noise(FINE,x,y,d+17)/4:
                    (7*noise(BODY,panel,Math.floorDiv(y+dy,h),d)+3*noise(FINE,x,y,d))/10;
            out[base+i]=roll<40?0:roll<68?1:roll<86?2:roll<97?3:4;
        }
    }
    final byte[] sides=new byte[COLS*ROWS], crest=new byte[COLS*10];
    final int[] mip=new int[COLS/4*192], hull=new int[COLS*128], far=new int[COLS*32];
    int[] palette;
    void generate(int[] colors)throws IOException{
        palette=colors;
        int[] index=new int[MATERIAL.length];
        for(int i=0;i<index.length;i++){
            while(index[i]<colors.length&&colors[index[i]]!=MATERIAL[i])index[i]++;
            if(index[i]==colors.length)throw new IOException("Unknown hull palette");
        }
        int[] stripe=new int[HALF*4], inside=new int[160];
        for(int x=0;x<COLS*2;x++){
            int base=(x&3)*HALF;
            column(x,0,stripe,base,HALF);
            if((x&1)!=0){
                column(x,4,inside,0,160);
                int off=(x>>1)*ROWS;
                for(int r=0;r<256;r++){
                    int y=(r*10+5)>>4;
                    sides[off+r]=sides[off+r+256]=(byte)index[inside[y]];
                    sides[off+r+512]=(byte)index[stripe[base+y]];
                }
            }
            for(int z=0;z<HALF;z++)stripe[base+z]=Long.remainderUnsigned(hash(LIGHT,x,z-64,0),1000)==0
                    ?0xd4fff5:MATERIAL[stripe[base+z]];
            if((x&3)==3){
                int first=(x>>2)*256;
                for(int z=0;z<HALF;z+=4){
                    int rb=0,g=0;
                    for(int dx=0;dx<4;dx+=2)for(int dz=0;dz<4;dz+=2){
                        int k=dx*HALF+z+dz;
                        int a=stripe[k],b=stripe[k+1],c=stripe[k+HALF],d=stripe[k+HALF+1];
                        int r=(a&0xff00ff)+(b&0xff00ff)+(c&0xff00ff)+(d&0xff00ff);
                        int t=(a&0xff00)+(b&0xff00)+(c&0xff00)+(d&0xff00);
                        rb+=r;g+=t;
                        hull[first+dx*64+((z+dz)>>1)]=(((r+0x20002)>>2)&0xff00ff)|(((t+512)>>2)&0xff00);
                    }
                    far[first/4+z/4]=(((rb+0x80008)>>4)&0xff00ff)|(((g+2048)>>4)&0xff00);
                }
            }
        }
    }
    private static int avg(int a,int b,int c,int d){
        int r=(a&0xff00ff)+(b&0xff00ff)+(c&0xff00ff)+(d&0xff00ff);
        int g=(a&0xff00)+(b&0xff00)+(c&0xff00)+(d&0xff00);
        return (((r+0x20002)>>2)&0xff00ff)|(((g+512)>>2)&0xff00);
    }
    void filter(){
        int[] t=new int[ROWS];
        for(int x=0;x<COLS;x+=4){
            for(int j=0;j<2;j++)for(int r=0;r<ROWS;r+=2){
                int i=(x+j*2)*ROWS+r;
                t[j*(ROWS/2)+r/2]=avg(palette[sides[i]],palette[sides[i+1]],palette[sides[i+ROWS]],palette[sides[i+ROWS+1]]);
            }
            for(int r=0;r<ROWS/2;r+=2)mip[x*48+r/2]=avg(t[r],t[r+1],t[r+ROWS/2],t[r+ROWS/2+1]);
        }
    }
    static Shell load()throws IOException{
        Shell s=new Shell();
        try(var in=new DataInputStream(new BufferedInputStream(new InflaterInputStream(
                Shell.class.getResourceAsStream("/assets/ringworld/menu/rim.bin"))))){
            int[] colors=new int[in.readUnsignedByte()];
            for(int i=0;i<colors.length;i++)colors[i]=in.readInt();
            s.generate(colors);
            for(int i=0;i<s.crest.length;i+=10){
                in.readFully(s.crest,i,5);
                System.arraycopy(s.crest,i,s.crest,i+5,5);
            }
            for(int pos=0;;){
                int delta=in.readInt();
                if(delta<0)break;
                pos+=delta;
                s.sides[pos]=in.readByte();
            }
            if(in.read()!=-1)throw new IOException("Rim trailing data");
        }
        s.filter();
        return s;
    }
}
