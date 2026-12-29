package dev.ringworld.client.menu;

import static java.lang.Math.*;

/** The sky is two repeats of a cylindrical panorama per revolution. */
final class Sky {
    static final int TILE=4000;
    private static final double DISTANCE_X=-7.9,DISTANCE_Z=7.85,ALTITUDE=10.5;
    static double heading(Camera camera){return camera.yaw()+Camera.OUT;}
    static double lift(Camera camera){
        return max(-275.,min(275.,camera.focal()*(.53-camera.pitch())));
    }
    private record Direction(double x,double forward,double down){
        double longitude(){return atan2(x,forward);}
        double latitude(){return atan2(down,hypot(x,forward));}
        double range(){return sqrt(x*x+forward*forward+down*down);}
    }
    private static Direction direction(Camera c){
        double h=heading(c),a=cos(h),b=sin(h);
        return new Direction(DISTANCE_X*a-DISTANCE_Z*b-c.side(),
                DISTANCE_Z*a+DISTANCE_X*b+c.back(),ALTITUDE+c.altitude());
    }
    // Preserve the approved wide composition. Only the reference view
    // uses the original pinhole projection, never a moving depth divisor.
    private static final Camera WIDE=Camera.auto(Camera.TOP);
    private static final Direction ANCHOR=direction(WIDE);
    private static final double SIN=sin(WIDE.pitch()),COS=cos(WIDE.pitch());
    private static final double SCALE=WIDE.focal()/(ANCHOR.forward*COS+ANCHOR.down*SIN);
    private static final double BASE_X=ANCHOR.x*SCALE;
    private static final double BASE_Y=(ANCHOR.down*COS-ANCHOR.forward*SIN)*SCALE;
    private static final double BASE_SIZE=3.54*SCALE/.444;
    record Planet(double x,double y,double size){}
    static Planet planet(Camera camera){
        Direction d=direction(camera);
        // Longitudes unwrap behind the viewer. Bank is applied once to
        // both layers by the GUI. Only translation changes angular size.
        double longitude=IEEEremainder(d.longitude()-ANCHOR.longitude(),2*PI);
        double x=BASE_X+longitude*TILE/PI;
        double y=BASE_Y+lift(camera)-lift(WIDE)+(d.latitude()-ANCHOR.latitude())*WIDE.focal();
        return new Planet(x,y,BASE_SIZE*ANCHOR.range()/d.range());
    }
}
