package dev.ringworld.client.menu;

import static java.lang.Math.*;

/** A backward dolly looking up the rising arc from the middle of the band. */
final class RingFlight {
    // The opening orientation can be determined without the height grid.
    // The camera is still on the centreline. Clearance affects only its position.
    private static final double DIVE=-.065;
    static Camera opening(){
        return new Camera(-cos(DIVE),-sin(DIVE),0,0,-DIVE,-PI*.5,0,0,0,false);
    }
    final int n;
    final double radius;
    final float[] clearance;
    final int origin;
    RingFlight(Globe g) {
        n=g.n;
        radius=g.radius;
        // Opening longitude of the retreat.
        origin=11643;
        float[] roof=new float[n];
        for(int x=0;x<n;x++){
            int base=x*g.w+g.w/2;
            for(int z=-15;z<=15;z++)roof[x]=max(roof[x],g.top[base+z]-64);
        }
        // Only vary radial clearance to clear high terrain. Three circular box filters
        // smooth out individual tree crowns and keep the seam continuous.
        float[] lift=new float[n];
        // A running maximum from each direction gives a slope-limited
        // envelope in linear time. Prime each pass around the seam.
        for(int dir:new int[]{1,-1}){
            double h=43;
            for(int i=-n;i<n;i++){
                int x=(i*dir)&(n-1);
                h=max(43,max(h-.095,roof[x]+30));
                lift[x]=max(lift[x],(float)h);
            }
        }
        clearance=smooth(lift,105);
    }
    private float[] smooth(float[] a,int length){
        for(int j=0;j<3;j++){
            float[] b=new float[n];
            double s=0;
            for(int i=-length;i<=length;i++)s+=a[i&(n-1)];
            for(int i=0;i<n;i++){
                b[i]=(float)(s/(2*length+1));
                s+=a[(i+length+1)&(n-1)]-a[(i-length)&(n-1)];
            }
            a=b;
        }
        return a;
    }
    double get(float[] a,double x){
        int i=(int)floor(x);
        return Camera.blend(a[i&(n-1)],a[(i+1)&(n-1)],x-i);
    }
    Camera pose(Camera c){
        double t=c.zoom();
        if(t>=1)return c;
        // Face increasing X while the camera retreats towards decreasing X.
        // Keep the angular drift slower than the spin for the whole loop.
        double drift=-.025*sin(c.clock());
        double bearing=c.yaw()-.03;
        double x=origin+n*c.turn()+radius*(bearing+drift);
        double rho=1-get(clearance,x)/radius;
        // Look above the local tangent so the ascending band leads the eye.
        double dive=DIVE;
        if(c.inward())return spiral(c,rho,dive,drift);
        // Distance increases geometrically, keeping apparent size changes
        // gradual even in the first few metres above the treetops.
        double travel=Camera.distance(t);
        double arc=Camera.ease(t);
        // Fade out height tracking once the camera is clear of the forest.
        double eye=Camera.blend(rho,1-60/radius,Camera.ease(travel/.04));
        double side=-eye*cos(dive)*(1-travel);
        double back=Camera.blend(-eye*sin(dive),c.back(),travel);
        double height=c.altitude()*travel;
        double run=back+sqrt(1-side*side);
        double pitch=atan2(height,run)+atan(415/c.focal())*arc;
        double yaw=bearing+Camera.blend(drift-dive,.03,arc);
        return new Camera(side,back,height,pitch,yaw,-PI*.5*(1-arc),t,c.clock(),c.turn(),false);
    }
    private Camera spiral(Camera c,double rho,double dive,double drift){
        double t=c.zoom(), shoulder=1-t*t*t*t*t;
        // Move sideways before closing the distance. The integral of
        // shoulder against the remaining orbit angle determines range.
        // Its derivative is zero at the wide end, where there is no
        // sideways lever arm yet to keep the dolly moving backwards.
        double range=pow(t,1.8)*(1+.36*shoulder);
        // Clear the wall before easing onto the local terrain envelope.
        // Leave the horizon steady while distant ground races underneath.
        double follow=1-Camera.ease(range/.06);
        double rim=Camera.blend(1-64/radius,rho,follow);
        double tuck=.12+.62*(1-range)*(1-range);
        double side=-rim*cos(dive)*shoulder*(1-tuck*range);
        double back=Camera.blend(-rim*sin(dive),c.back(),range);
        double height=c.altitude()*range;
        double arc=Camera.ease(t);
        double pitch=atan2(height,back+sqrt(1-side*side))+atan(415/c.focal())*arc;
        double yaw=c.yaw()+(drift-dive-.03)*(1-arc);
        return new Camera(side,back,height,pitch,yaw,-PI*.5*(1-arc),t,c.clock(),c.turn(),true);
    }
}
