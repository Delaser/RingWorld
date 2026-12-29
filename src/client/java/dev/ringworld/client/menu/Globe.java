package dev.ringworld.client.menu;

import java.io.*;
import java.util.Arrays;
import java.util.concurrent.*;
import static java.lang.Math.*;

/** Display-only copy of High's RGB and the captured block heights. Coordinates are X-major. */
public final class Globe {
    public static final int W=1920,H=1080;
    final int n,w;
    final RingFlight flight;
    public Camera track(Camera c){return flight.pose(c);}
    final int[] rgb;
    final short[] top;
    record Grid(int columns,int rows,int[] colors,short[] heights) {}
    final Grid original, middle, distant;
    final short[] middleBase, distantBase;
    private final java.util.concurrent.ConcurrentLinkedQueue<int[]> scratch=new java.util.concurrent.ConcurrentLinkedQueue<>();
    final int[] hull, hullFar;
    final double radius;
    final byte[] sides,crest;
    final int[] palette,mip;
    final int stride;
    public Globe() throws IOException { this(Runnable::run); }
    Globe(Executor executor) throws IOException {
        n=Terrain.COLS;w=Terrain.ROWS;
        radius=n/(2*PI);
        top=new short[n*w];rgb=new int[n*w];
        var shell=CompletableFuture.supplyAsync(()->{
            try{return Shell.load();}
            catch(IOException e){throw new CompletionException(e);}
        },executor);
        Terrain.load(top,rgb);
        Shell data=shell.join();
        stride=n/Shell.COLS;
        palette=data.palette;sides=data.sides;mip=data.mip;crest=data.crest;
        hull=data.hull;hullFar=data.far;
        for(int x=0;x<n;x++)for(int d=0;d<Terrain.BORDER;d++){
            int t=crest[5*x+d],color=face(x,t,2);
            int i=x*w+d,j=x*w+w-1-d;
            top[i]=top[j]=(short)t;rgb[i]=rgb[j]=color;
        }
        // Zero map colours (e.g. isolated village roof decorations) become
        // black vertical faces from a low angle. Borrow the closest colour on
        // this elevation in our display copy, preserving all sample heights.
        for(int i=0;i<rgb.length;i++)if(rgb[i]==0)rgb[i]=adjacentColor(i);
        flight=new RingFlight(this);
        original=new Grid(n,w,rgb,top);
        middle=reduce(original);
        distant=reduce(middle);
        middleBase=baseHeights(middle);
        distantBase=baseHeights(distant);
    }
    // Outside the ring, the same four neighbours determine the bottom
    // of every vertical face in every frame. Calculate that once per grid.
    private short[] baseHeights(Grid grid){
        int rows=grid.rows,step=n/grid.columns;
        short[] h=grid.heights,base=new short[h.length];
        for(int i=0;i<h.length;i++){
            int z=i&(rows-1),lo=min(h[(i-rows)&(h.length-1)],h[(i+rows)&(h.length-1)]);
            if(z>0)lo=min(lo,h[i-1]);
            if(z+1<rows)lo=min(lo,h[i+1]);
            base[i]=(short)(z*step!=4 && h[i]>lo+step?lo:h[i]);
        }
        return base;
    }
    private int adjacentColor(int index){
        int z=index%w, x=index/w, best=Integer.MAX_VALUE, result=0x5b594d;
        for(int i=-4;i<=4;i++)for(int j=max(-4,-z);j<=min(4,w-1-z);j++){
            int k=((x+i)&(n-1))*w+z+j;
            int cost=i*i+j*j+4*abs(top[k]-top[index]);
            if(rgb[k]!=0 && cost<best){best=cost;result=rgb[k];}
        }
        return result;
    }
    private Grid reduce(Grid g){
        int width=g.columns/2, height=g.rows/2;
        int[] c=new int[width*height]; short[] t=new short[c.length];
        int step=n/width;
        for(int x=0;x<width;x++)for(int z=0;z<height;z++){
            int i=2*(x*g.rows+z),j=i+g.rows;
            // Each rim ends at block 4. The last cap sample shares a filter
            // footprint with terrain in both coarser grids. It is still a
            // wall, never a shelf halfway between the crest and sea level.
            if(min(z,height-1-z)==4/step){
                int s=(z<height/2?0:1);
                int a=g.colors[i+s],b=g.colors[j+s];
                c[x*height+z]=tint(a,b,128);
                t[x*height+z]=(short)((g.heights[i+s]+g.heights[j+s]+1)>>1);
                continue;
            }
            int a=g.colors[i],b=g.colors[i+1],d=g.colors[j],e=g.colors[j+1];
            int rb=(a&0xff00ff)+(b&0xff00ff)+(d&0xff00ff)+(e&0xff00ff);
            int green=(a&0xff00)+(b&0xff00)+(d&0xff00)+(e&0xff00);
            c[x*height+z]=((rb>>2)&0xff00ff)|((green>>2)&0xff00);
            t[x*height+z]=(short)((g.heights[i]+g.heights[i+1]+g.heights[j]+g.heights[j+1]+2)>>2);
        }
        return new Grid(width,height,c,t);
    }
    static int light(int c,int b){
        int r=min(255,((c>>16&255)*b>>8)+2),g=min(255,((c>>8&255)*b>>8)+4),v=min(255,((c&255)*(b+21)>>8)+10);
        return 0xff000000|r<<16|g<<8|v;
    }
    static void dot(int[] dst,int x,int y,int c) {
        if(x<0||x>=W-1||y<0||y>=H-1)return;
        int i=y*W+x;
        dst[i]=dst[i+1]=dst[i+W]=dst[i+1+W]=c;
    }
    // Keep a single upload size during resize. The projection accounts for
    // both pixel pitches, so stretching the texture into the window restores
    // square screen pixels and reveals extra scenery along the longer axis.
    record Viewport(double sx,double sy,double centerY) {
        static Viewport fit(int width,int height) {
            double scale=min(width/1850.,(height-26)/1080.);
            return new Viewport(scale*W/width,scale*H/height,H*.5-13.*H/height);
        }
    }
    // Exercise both detail transitions, oblique views and the underside
    // while the first world loads. Reuse these buffers in the blend pool.
    void prime(Viewport view){
        int[] pixels=new int[W*H];
        // Include both directions of the wall crossing and repeat after
        // the wider views. This warms the mixed-resolution path with the
        // same surfaces and mask combinations used during playback.
        for(double sec:new double[]{0,11,17,18.3,20,23,42,75,79,81,91,10.9,17.4,18.5,20,22,74.7,78,79,18.2,18.22,18.26,18.3,18.4,18.57,19.1,19.9})
            paint(pixels,track(Camera.auto(sec)),view);
        scratch.offer(pixels);
    }
    void reserveBlends(int workers){
        // The first transition can have one concurrent blend per worker.
        // Reserve scratch on the loader, not on the first frame of the blend.
        for(int i=scratch.size();i<workers;i++)scratch.offer(new int[W*H]);
    }
    // All workers share immutable geometry. Pixel buffers and viewport are per frame.
    void paint(int[] dst,Camera cam,Viewport view){
        double r=cam.radius();
        if(r>=2360)draw(dst,cam,middle,true,view);
        else if(r>1740)blend(dst,cam,view,middle,middle,true,transition(r,1740,2360));
        else if(r>=1700)draw(dst,cam,middle,false,view);
        else if(r>1270)blend(dst,cam,view,distant,middle,false,transition(r,1270,1700));
        else draw(dst,cam,distant,false,view);
    }
    static double transition(double range,double low,double high){
        double t=max(0.,min(1.,(range-low)/(high-low)));
        return t*t*(3-2*t);
    }
    private static int tint(int a,int b,int q){
        int p=256-q;
        return ((((a&0xff00ff)*p+(b&0xff00ff)*q)>>>8)&0xff00ff)
             | ((((a&0xff00)*p+(b&0xff00)*q)>>>8)&0xff00);
    }
    // Both projection paths use the same light at a given view.
    private static int sunlight(double angle,double close){
        double near=249+17*cos(angle+1);
        if(close>=1)return (int)near;
        double sunAngle=IEEEremainder(angle,2*PI);
        int orbit=(int)(235+41*cos(sunAngle+.4)-43*exp(-pow((sunAngle-.34)/.21,2))-63*Camera.ease((abs(sunAngle)-.86)/.73));
        return (int)Camera.blend(orbit,near,close);
    }
    private void blend(int[] dst,Camera cam,Viewport view,Grid a,Grid b,boolean inside,double t){
        draw(dst,cam,a,false,view);
        int[] other=scratch.poll();
        if(other==null)other=new int[W*H];
        draw(other,cam,b,inside,view);
        mix(dst,other,t);
        scratch.offer(other);
    }
    private static void mix(int[] dst,int[] other,double t){
        int q=(int)(t*256),p=256-q;
        for(int i=0;i<dst.length;i++){
            int a=dst[i],b=other[i];
            if(a==b)continue;
            if(a==0)dst[i]=(b&0xffffff)|((q*255>>8)<<24);
            else if(b==0)dst[i]=(a&0xffffff)|((p*255>>8)<<24);
            else dst[i]=0xff000000|((((a&0xff00ff)*p+(b&0xff00ff)*q)>>>8)&0xff00ff)
                    |((((a&0xff00)*p+(b&0xff00)*q)>>>8)&0xff00);
        }
    }

    // Pinhole projection of the cylinder in the camera basis. Depth and
    // foreshortening come from the eye position, including on the close pass.
    private void draw(int[] dst,Camera cam,Grid grid,boolean inside,Viewport view){
        double sx=view.sx,sy=view.sy,centerY=view.centerY;
        Arrays.fill(dst,0);
        double side=cam.side(),back=cam.back(),height=cam.altitude();
        double sp=sin(cam.pitch()),cp=cos(cam.pitch()),cr=cos(cam.roll()),sr=sin(cam.roll());
        int strideX=inside?1:n/grid.columns;
        // Visibility is a property of the eye and the five-block rim.
        // Using a rounded row here makes the parent and child disagree
        // for a few frames when the camera travels over the wall.
        boolean seeLeft=height*radius>5-w*.5,seeRight=height*radius<w*.5-5;
        boolean outside=height*radius>w*.5;
        double phase=flight.origin+n*.25+n*cam.turn()+radius*cam.yaw();
        double centerX=W*.5, focal=cam.focal();
        double close=transition(cam.radius(),1200,2900);
        double haze=1-Camera.ease(cam.zoom()/.5);
        int first=(int)floor(phase/strideX);
        for(int half=0;half<2;half++){
            int dir=half==0?1:-1;
            for(int j=half;j<=n/(2*strideX)-half;j++){
                int index=(first+j*dir)*strideX;
                double a=(index-phase)/radius;
                double sa=sin(a),ca=cos(a);
                double forward=back+ca, depth=cp*forward+sp*height;
                if(depth<.001 || forward<.001)continue;
                Grid samples=grid, parent=null;
                double amount=0;
                if(inside){
                    double range=depth*radius;
                    if(original!=middle && range<430){
                        samples=original;
                        if(range>260){parent=middle;amount=transition(range,260,430);}
                    }else if(range<1170){
                        samples=middle;
                        if(range>720){parent=distant;amount=transition(range,720,1170);}
                    }else samples=distant;
                }
                int step=n/samples.columns;
                if((index&(step-1))!=0)continue;
                // Collapse each 2x2 group onto its parent longitude before
                // dropping the redundant samples. Keep X periodic at the seam.
                if(parent!=null && (index&step)!=0){
                    a-=amount*step/radius;
                    sa=sin(a);ca=cos(a);
                    forward=back+ca;depth=cp*forward+sp*height;
                }
                double inv=1/depth, scale=focal*inv;
                double horizontal=sa-side, vertical=cp*height-sp*forward;
                double dx=(cr*horizontal-sr*vertical)*scale*sx,dy=(sr*horizontal+cr*vertical)*scale*sy;
                double px=centerX+dx,py=centerY+dy;
                double bound=scale*.125;
                if(px < -bound || px>W+bound || py < -bound || py>H+bound)continue;
                int count=samples.columns,rows=samples.rows,maxZ=rows-1,k=index/step;
                int[] colors=samples.colors;
                short[] heights=samples.heights;
                // Local derivatives of the same perspective divide, per block.
                double unit=inv/radius;
                double vx=unit*(sx*focal*(cr*sa+sr*sp*ca)-dx*cp*ca);
                double vy=unit*(sy*focal*(sr*sa-cr*sp*ca)-dy*cp*ca);
                double axisX=unit*(sx*focal*sr*cp+dx*sp);
                double axisY=unit*(-sy*focal*cr*cp+dy*sp);
                double margin=168*max(abs(vx),abs(vy))+5;
                double ax=axisX*step,ay=axisY*step;
                double ox=px+vx*64-axisX*w*.5,oy=py+vy*64-axisY*w*.5;
                int col=k&(count-1),base=col*rows,x=col*step;
                int outer=crest[x*5],inner=crest[x*5+4];
                boolean detail=grid!=distant;
                int fog=haze==0?0:(int)((108*Camera.ease((depth-.07)/.48)+67*cam.flight()*Camera.ease((depth-.009)/.131))*haze);
                if(inside) {
                    int prev=((col-1)&(count-1))*rows,next=((col+1)&(count-1))*rows;
                    int sun=sunlight(a+cam.yaw()+Camera.OUT,close);
                    double axisPixel=unit*focal*step*(1+amount);
                    double dzx=sx*focal*sr*cp*unit,dzy=-sy*focal*cr*cp*unit;
                    double drx=sx*focal*(cr*sa+sr*sp*ca)*unit,dry=sy*focal*(sr*sa-cr*sp*ca)*unit;
                    double az=sp*unit,ar=cp*ca*unit;
                    int q=(int)(amount*256+.5);
                    int wallMip=(int)(transition(depth*radius,950,2100)*256+.5);
                    int pRows=rows>>1, pBase=(col>>1)*pRows;
                    int pNeighbor=(((col>>1)+(half==1?-1:1))&((count>>1)-1))*pRows;
                    double pitch=step*(1+amount);
                    int pivot=min(maxZ,max(0,(int)((w*.5+height*radius)/step)));
                    for(int jz=0;jz<rows;jz++){
                        int z=jz<pivot?jz:maxZ-(jz-pivot);
                        int i=base+z,pz=z>>1;
                        // The odd rim width leaves one terrain sample paired
                        // with the cap. Collapse that sample toward the next
                        // terrain row, never up the vertical wall.
                        if(parent!=null){
                            int last=4/step;
                            if(z==last+1)pz++;
                            else if(z==maxZ-last-1)pz--;
                        }
                        int pi=pBase+pz;
                        double t=heights[i];
                        if(parent!=null)t+=amount*(parent.heights[pi]-t);
                        double fz=(z+((pz<<1)-z)*amount)*step-w*.5;
                        double rx=dx+dzx*fz,ry=dy+dzy*fz,rz=1-az*fz;
                        double heightDelta=64-t;
                        if(rz+ar*heightDelta<.25)continue;
                        double div=1/(rz+ar*heightDelta);
                        double xp=centerX+(rx+drx*heightDelta)*div,yp=centerY+(ry+dry*heightDelta)*div;
                        int extent=max(2,min(128,(int)ceil(axisPixel*div*1.23)));
                        if(xp < -extent*3 || xp>W+extent*3 || yp>H+extent*3)continue;
                        double lo=heights[(half==1?prev:next)+z];
                        if(z<pivot && z<maxZ)lo=min(lo,heights[i+1]);
                        if(z>pivot && z>0)lo=min(lo,heights[i-1]);
                        if(parent!=null){
                            int pPivot=pivot>>1;
                            int lower=parent.heights[pNeighbor+pz];
                            if(pz<pPivot)lower=min(lower,parent.heights[pi+1]);
                            if(pz>pPivot)lower=min(lower,parent.heights[pi-1]);
                            lo+=amount*(lower-lo);
                        }
                        boolean left=seeLeft && z==4/step;
                        boolean right=seeRight && z==rows-1-4/step;
                        boolean exterior=outside && z==maxZ;
                        boolean wall=left||right||exterior;
                        boolean parentWall=parent!=null && (wall || (outside && pz==pRows-1));
                        if(exterior)lo=-64;
                        if(yp < -extent*(t-lo+3))continue;
                        int colr=colors[i];
                        if(parent!=null)colr=tint(colr,parent.colors[pi],q);
                        if(fog>0)colr=tint(colr,0x4c66a6,fog);
                        int rock=light(colr,sun*6/10);
                        // Wall texels stay locked to block Y as adjacent
                        // terrain morphs. Otherwise a changing floor height
                        // slides the whole material pattern up and down.
                        boolean fixed=wall||parentWall;
                        double rowPitch=fixed?min(step,2):pitch;
                        if(t>lo)for(double h=fixed?floor(lo/rowPitch)*rowPitch:lo;h<t-1e-6;h+=rowPitch){
                            // Pair the unit-height rows into the very same
                            // two-block rows sampled after the detail change.
                            // This keeps both texels and screen coverage
                            // continuous at the last full-resolution column.
                            double merge=fixed && step==1 && ((int)h&1)!=0?amount:0;
                            double rH=64-h+merge,kH=1/(rz+ar*rH);
                            int c=rock;
                            if(fixed){
                                int strip=exterior||(outside && pz==pRows-1)?2:z<rows/2?0:1;
                                int y=(int)h;
                                int ink=face(x,y,strip);
                                if(parentWall)ink=tint(ink,face(x&~step,step==1?y&~1:y,strip),q);
                                if(wallMip!=0)ink=tint(ink,distantFace(x,y,strip),wallMip);
                                int lit=light(ink,188);
                                c=wall?lit:0xff000000|tint(rock,lit,q);
                            }
                            dab(dst,centerX+(rx+drx*rH)*kH,centerY+(ry+dry*rH)*kH,extent,c);
                        }
                        dab(dst,xp,yp,extent,light(colr,sun));
                    }
                    continue;
                }
                if(1+back*ca-side*sa>=0){
                    double ix=ox+4*axisX,iy=oy+4*axisY;
                    int floor=max(-64,heights[base+4/step+1]-6);
                    for(int h=floor;h<=inner;h+=step){
                        int c=detail?face(x,h,0):distantFace(x,h,0);
                        dot(dst,(int)(ix-h*vx),(int)(iy-h*vy),light(c,175));
                    }
                    short[] bottom=detail?middleBase:distantBase;
                    // Broad fixed sunlight gives landmarks a changing value as they rotate.
                    int sun=sunlight(a+cam.yaw()+Camera.OUT,close);
                    int low=0,high=rows;
                    if(abs(ax)>.01){
                        double l=(-margin-ox)/ax,q=(W+margin-ox)/ax;
                        low=max(low,(int)min(l,q));high=min(high,(int)max(l,q)+2);
                    }
                    if(abs(ay)>.01){
                        double l=(-margin-oy)/ay,q=(H+margin-oy)/ay;
                        low=max(low,(int)min(l,q));high=min(high,(int)max(l,q)+2);
                    }
                    for(int z=low;z<high;z++){
                        int i=base+z,t=heights[i];
                        double u=ox+ax*z,v=oy+ay*z;
                        int b=z*step<5||z*step>=w-5?223:sun;
                        int color=fog>0?tint(colors[i],0x4c66a6,fog):colors[i];
                        int lo=bottom[i];
                        if(t>lo){
                            int rock=light(color,b*6/10);
                            for(int h=lo;h<t;h+=step)dot(dst,(int)(u-h*vx),(int)(v-h*vy),rock);
                        }
                        dot(dst,(int)(u-t*vx),(int)(v-t*vy),light(color,b));
                    }
                }else {
                    int bounce=(int)(94+56*(1+sa)+69*exp(-pow((sa-.53)/.22,2)));
                    int[] skin=detail?hull:hullFar;
                    int halfRows=rows/2,start=col*halfRows;
                    double bx=ox+vx*64,by=oy+vy*64;
                    for(int z=0;z<rows;z++){
                        int color=skin[start+min(z,maxZ-z)];
                        dot(dst,(int)(bx+ax*z),(int)(by+ay*z),light(color,bounce));
                    }
                }
                double ex=ox+(w-1)*axisX,ey=oy+(w-1)*axisY;
                int b=(int)(177+23*ca+28*sa);
                for(int h=-64;h<=outer;h+=step){
                    int c=detail?face(x,h,2):distantFace(x,h,2);
                    dot(dst,(int)(ex-h*vx),(int)(ey-h*vy),light(c,b));
                }
            }
        }
        seal(dst);
        if(inside && cam.flight()>.05) bridge(dst);
    }
    // Thin subpixel cracks can grow wider at low altitude. Only close
    // short vertical gaps with opaque terrain on both sides.
    static void bridge(int[] image){
        for(int y=1;y<H-1;y++){
            int base=y*W;
            for(int i=base;i<base+W;i++){
                if(image[i]!=0||image[i-W]==0)continue;
                int end=min(image.length,i+42*W);
                int j=i+W;
                while(j<end && image[j]==0)j+=W;
                if(j<end)for(int p=i;p<j;p+=W)image[p]=image[j];
            }
        }
    }
    static void dab(int[] dst,double x,double y,int d,int color){
        if(d==3 && x>1 && y>1 && x<W-2 && y<H-2){
            int i=(int)y*W+(int)x;
            dst[i-W-1]=dst[i-W]=dst[i-W+1]=dst[i-1]=dst[i]=dst[i+1]=dst[i+W-1]=dst[i+W]=dst[i+W+1]=color;
            return;
        }
        if(d<=2){dot(dst,(int)x,(int)y,color);return;}
        int left=(int)x-d/2,top=(int)y-d/2;
        if(left>=W||top>=H||left+d<=0||top+d<=0)return;
        int right=min(W,left+d),bottom=min(H,top+d);
        left=max(0,left);top=max(0,top);
        int start=top*W+left,end=bottom*W+left,width=right-left;
        // Most close terrain spans cover four to eight pixels. Store
        // four at each end, overlapping in the middle for short spans.
        if(width>=4 && width<=8){
            for(int i=start;i<end;i+=W){
                int j=i+width-4;
                dst[i]=dst[i+1]=dst[i+2]=dst[i+3]=color;
                dst[j]=dst[j+1]=dst[j+2]=dst[j+3]=color;
            }
        }else for(int i=start;i<end;i+=W)Arrays.fill(dst,i,i+width,color);
    }
    int face(int x,int y,int strip) {
        int col=(x&(n-1))/stride;
        int v=max(0,min(255,(y+64)*256/160));
        return palette[sides[col*768+strip*256+v]&255];
    }
    int distantFace(int x,int y,int strip) {
        int col=(x&(n-1))/(stride*4);
        return mip[col*192+strip*64+max(0,min(63,(y+64)*64/160))];
    }
    // Seal isolated pinholes from discrete sample centres, never bridge the open centre.
    static void seal(int[] dst) {
        for(int y=1;y<H-1;y++){
            int last=-100;
            for(int x=0;x<W;x++){
                int i=y*W+x;
                if(dst[i]==0)continue;
                if(x-last>1 && x-last<18)
                    Arrays.fill(dst,y*W+last+1,i,dst[i]);
                last=x;
            }
        }
    }
}
