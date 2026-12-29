package dev.ringworld.client.menu;

import java.util.Random;
import static java.lang.Math.*;

/** The original DeepSky bake, evaluated once per texture load. Native ABGR pixels.
 *  Independent starting seeds let a pack replace or reload any layer in isolation. */
final class SkyPixels {
    static final int W=2400,H=1680;
    private static final long SEED=71093314;
    private static final long STEP=0x5deece66dL;
    // Star fields follow the original cloud grain in java.util.Random's stream.
    private static Random after(int draws){
        long seed=SEED^STEP, mul=STEP, add=11;
        for(;draws!=0;draws>>>=1){
            if((draws&1)!=0)seed=mul*seed+add;
            add*=mul+1;
            mul*=mul;
        }
        return new Random(seed^STEP);
    }
    static int[] pixels(int index){
        return switch(index){
            case 0 -> clouds();
            case 1 -> stars(after(W*H*2),6500,17,.91);
            case 2 -> stars(after(W*H*2+6500*8+17*4),840,15,1.30);
            default -> throw new IllegalArgumentException();
        };
    }
 static int c(double x){return (int)max(0,min(255,x));}
 static int rgb(double r,double g,double b){return 0xff000000|c(b)<<16|c(g)<<8|c(r);}
 static double mix(double a,double b,double t){return a+(b-a)*t;}
 static double sat(double v){return min(1,max(0,v));}
 static double sq(double v){return v*v;}
 static double step(double a){a=sat(a);return a*a*(3-2*a);}
 static double hash(int x,int y){
  int i=x*374761393+y*668265263;
  i=(i^(i>>>13))*1274126177;
  return ((i^(i>>>16)) & 0x7fffffff)/1073741824.-1;
 }

    // Precalculate the horizontal interpolation weights once. For every
    // octave only a single row of lattice values has to be hashed.
    private static final class Field {
        final int[][] col;
        final double[][] fraction;
        final double[] lattice=new double[513], value=new double[W];
        Field(int period,int octaves){
            col=new int[octaves][W];fraction=new double[octaves][W];
            for(int i=0;i<W;i++){
                double v=i/(double)W*period;
                for(int k=0;k<octaves;k++){
                    int cell=(int)floor(v);
                    col[k][i]=cell&((period<<k)-1);
                    fraction[k][i]=step(v-cell);
                    v=v*2+11.7;
                }
            }
        }
        void row(double x,int period){
            java.util.Arrays.fill(value,0);
            double amp=.6;
            for(int k=0;k<col.length;k++){
                int cell=(int)floor(x);
                double u=step(x-cell);
                for(int i=0;i<period;i++)lattice[i]=mix(hash(cell,i),hash(cell+1,i),u);
                lattice[period]=lattice[0];
                int[] ix=col[k];double[] t=fraction[k];
                for(int i=0;i<W;i++){
                    int j=ix[i];
                    value[i]+=amp*mix(lattice[j],lattice[j+1],t[i]);
                }
                amp*=.55;period*=2;x=x*2+9.3;
            }
        }
    }
    static int[] stars(Random r,int count,int bright,double size) {
        int[] im=new int[W*H];
        for(int i=0;i<count;i++){
            int x=r.nextInt(W),y=r.nextInt(H);
            double f=pow(r.nextDouble(),7);
            double radius=size*(.52+f*.79);
            double strength=37+81*r.nextDouble()+f*127;
            if(i<bright){radius=size*(1.55+1.65*r.nextDouble());strength=180+r.nextDouble()*140;}
            double tint=r.nextDouble();
            int extent=(int)ceil(radius*10);
            for(int j=max(0,y-extent);j<=min(H-1,y+extent);j++)for(int k=x-extent;k<=x+extent;k++){
                double dx=(k-x)/radius,dy=(j-y)/radius,d=dx*dx+dy*dy;
                double power=exp(-d*1.35)+.16*exp(-d*.12)+.035*exp(-d*.029);
                if(i<bright)power+=.18*exp(-dy*dy*6-abs(dx)*.42);
                int alpha=c(strength*power);
                if(alpha==0)continue;
                int col=rgb(135+90*tint+alpha*.34,177+42*tint+alpha*.23,255-20*tint);
                int xx=Math.floorMod(k,W);
                if((im[j*W+xx]>>>24)<alpha)im[j*W+xx]=(alpha<<24)|(col&0xffffff);
            }
        }
        return im;
    }

    private static int[] clouds(){
        int[] pixels=new int[W*H];
        Field cloudRow=new Field(8,7), puffRow=new Field(32,5);
        double[] arcs=new double[W];
        for(int i=0;i<W;i++)arcs[i]=sin(2*PI*(i/(double)W)+.95);
        long state=SEED^STEP;
        for(int j=0;j<H;j++){
            double y=j/(double)H;
            cloudRow.row(y*6+19,8);puffRow.row(y*21+14,32);
            for(int i=0;i<W;i++){
                double arc=arcs[i], cloud=cloudRow.value[i], puff=puffRow.value[i];
                double lane=y-.425+.225*arc+.13*cloud;
                double plume=exp(-sq(y-.69-.18*arc+cloud*.16)*29)*(.46+cloud*.56);
                double veil=exp(-sq(lane)*34)*(.34+abs(puff)+.15*cloud);
                double filament=exp(-sq(32*(lane+.05*puff)))*(.23+.32*cloud);
                double v=veil+.53*filament;
                state=state*STEP+11;
                long hi=(state>>>22)&0x3ffffffL;
                state=state*STEP+11;
                double grain=((hi<<27)|((state>>>21)&0x7ffffffL))*0x1.0p-52;
                pixels[j*W+i]=rgb(5+11*v+28*plume+6*cloud+grain,10+26*v+17*plume+9*cloud+grain,
                        22+53*v+53*plume+20*cloud+grain);
            }
        }
        return pixels;
    }
}
