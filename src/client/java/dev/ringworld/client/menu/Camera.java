package dev.ringworld.client.menu;

import static java.lang.Math.*;

/** Position in ring radii. The eye is at (side,-back,altitude) in the yawed frame.
 *  Pitch looks down from the horizon. The wider lens blends out during the climb. */
public record Camera(double side, double back, double altitude, double pitch,
                     double yaw, double roll, double zoom, double clock, double turn, boolean inward) {
    public static final double LOW=12, LEG=36, WIDE=12, ROTATION=480, F=1550;
    public static final double TOP=LOW/2+LEG, RETURN=TOP+WIDE, LAND=RETURN+LEG, PERIOD=LAND+LOW/2;
    public double flight(){double t=max(0,1-zoom/.44);return t*t;}
    public double focal(){return blend(1300,F,ease(zoom));}
    public static double ease(double t) {
        t=max(0,min(1,t));
        return t*t*t*(10+t*(-15+6*t));
    }
    static double blend(double a,double b,double weight){ return a+(b-a)*weight; }
    public static double automatic(double seconds){
        double t=seconds-PERIOD*floor(seconds/PERIOD);
        return ramp((t-LOW/2)/LEG)-ramp((t-RETURN)/LEG);
    }
    // Nearly constant travel through the shot, feather both ends.
    private static double ramp(double t){
        t=max(0.,min(1.,t));
        double edge=.22;
        if(t>1-edge)return 1-ramp(1-t);
        if(t>=edge)return (t-edge*.5)/(1-edge);
        double x=t/edge;
        return edge*x*x*x*(1-.5*x)/(1-edge);
    }
    // Local sample density at the centre of the far arc, for level selection only.
    public double radius(){
        return focal()/((back+sqrt(1-side*side))*cos(pitch)+altitude*sin(pitch));
    }
    static final double SWEEP=4*PI/3;
    static final double OUT=2*PI-SWEEP;
    static double distance(double t){
        double d=expm1(5*t)/expm1(5);
        return 3*d/(1+2*d);
    }
    // The projected far band crosses the frame as the eye moves sideways.
    // Follow its longitude, then spend the remaining sweep at altitude.
    static double outbound(double climb){
        double d=distance(climb);
        double start=asin(.99);
        return start-asin(.99*(1-d))+(OUT-start)*d;
    }
    public static Camera auto(double seconds){
        return onPath(seconds,automatic(seconds),seconds);
    }
    public static Camera at(double seconds,double zoom){
        return onPath(seconds,zoom,0);
    }
    static Camera onPath(double seconds,double zoom,double route){
        // A full camera orbit per shot, with the Atlas still turning
        // independently. Use the same angle at every wide hold.
        double phase=route-PERIOD*floor(route/PERIOD);
        double climb=ramp((phase-LOW/2)/LEG);
        double remaining=1-ramp((phase-RETURN)/LEG);
        double heading=.03-outbound(climb)-SWEEP*(1-pow(remaining,1.8));
        boolean inbound=phase>=RETURN && phase<LAND;
        double t=seconds-PERIOD*floor(seconds/PERIOD);
        double u=2*PI*t/PERIOD;
        // Advance the Atlas at all times. Keep the wide camera fixed so
        // motion of the terrain is visible even when the horizon is still.
        double turn=floor(seconds/ROTATION)-seconds/ROTATION;
        double halfWidth=831,halfHeight=415;
        double sinP=halfHeight*hypot(1,F/halfWidth)/hypot(F,halfHeight);
        double cosP=sqrt(1-sinP*sinP);
        double depth=F*sinP/halfHeight, up=sinP*cosP/depth;
        double farRun=1+depth*cosP+up*sinP;
        double farElevation=atan2(depth*sinP-up*cosP,farRun);
        return new Camera(0,farRun-1,farRun*tan(farElevation),
            farElevation+atan(halfHeight/F),heading,0,zoom,u,turn,inbound);
    }
}
