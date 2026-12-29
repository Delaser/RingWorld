package dev.ringworld.client.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import static java.lang.Math.*;

/** The surface and shell rotate together under a continuous orbit camera. */
public final class Orbit {
    private static final Identifier NEBULA=texture("nebula"), DUST=texture("distant"), STARS=texture("near"),
            SHADE=texture("shade"), PLANET=texture("planet"), PIXEL_LOGO=texture("block/ringworld");
    public static final String[] KEYS={"menu.singleplayer","menu.multiplayer","menu.online","menu.options","title.credits","menu.quit"};
    public static final String[] LABELS={"singleplayer","multiplayer","realms","options","credits","quit"};
    public static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("ringworld","textures/menu/"+name+".png");
    }
    public static float scale(int width,int height){return min(width/1850f,(height-26)/1080f);}
    public static void sprite(GuiGraphicsExtractor g,Identifier id,float cx,float cy,float w,float h,int color) {
        var p=g.pose();
        p.pushMatrix();
        p.translate(cx-w*.5f,cy-h*.5f);
        p.scale(w/128,h/32);
        MenuGraphics.sprite(g,id,color);
        p.popMatrix();
    }
    // Two abutting tiles keep the sky continuous while the camera banks.
    private static void layer(GuiGraphicsExtractor g,Identifier id,double phase,float y,float angle,int color){
        var p=g.pose();
        p.pushMatrix();
        p.rotate(angle);
        float shift=(float)(Sky.TILE*(phase-floor(phase)));
        sprite(g,id,-shift,y,Sky.TILE,2800,color);
        sprite(g,id,Sky.TILE-shift,y,Sky.TILE,2800,color);
        p.popMatrix();
    }
    private static void sky(GuiGraphicsExtractor g,int w,int h,Camera cam){
        // Stars share a distant reference frame. Only camera attitude moves
        // the sky. Translating the eye adds parallax for the nearby planet.
        double heading=Sky.heading(cam);
        float bank=(float)cam.roll();
        // Two seamless star tiles per revolution, including the heading wrap.
        double shift=heading/PI;
        float lift=(float)Sky.lift(cam);
        var p=g.pose();
        p.pushMatrix();
        p.translate(w*.5f,h*.5f);
        p.scale(max(w/1920f,h/1080f));
        layer(g,NEBULA,shift+.04,lift,bank,0xffffffff);
        layer(g,DUST,shift+.16,lift,bank,0xeeffffff);
        layer(g,STARS,shift+.56,lift,bank,0xffffffff);
        var planet=Sky.planet(cam);
        float size=(float)planet.size();
        // The entire rotated screen lies inside this circle. Cull only
        // when the planet is wholly outside it, including its halo.
        if(Math.abs(planet.x())<1102+size*.5){
            p.pushMatrix();
            p.rotate(bank);
            sprite(g,PLANET,(float)planet.x(),(float)planet.y(),size,size,0xffffffff);
            p.popMatrix();
        }
        sprite(g,SHADE,0,-28,2070,1280,0xffffffff);
        p.popMatrix();
    }
    // A cold disk or late resource reload must never reveal an empty sky.
    // These are exact opening frames from the same renderer, loaded lazily.
    private static final Identifier OPENING=texture("opening-large");
    static void opening(GuiGraphicsExtractor g,int w,int h){
        float fit=scale(w,h)/scale(534,300);
        sprite(g,OPENING,w*.5f,(h-26)*.5f+13*fit,534*fit,300*fit,0xffffffff);
    }
    public static void draw(GuiGraphicsExtractor g,int w,int h) {
        MenuAtlas.prepare(w,h);
        Camera camera=MenuAtlas.camera();
        sky(g,w,h,camera);
        MenuAtlas.draw(g,w,h);
        var p=g.pose();
        float scale=scale(w,h);
        p.pushMatrix();
        p.translate(w*.5f,(h-26)*.5f);
        p.scale(scale);
        p.translate(-960,-540);
        // Shade busy terrain behind the fixed controls on the low pass.
        int veil=(int)(255*(1-Camera.ease((camera.zoom()-.12)/.38)));
        if(veil>0) {
            sprite(g,SHADE,960,546,2200,1696,veil<<24|0xffffff);
            sprite(g,SHADE,960,570,1510,1470,(veil*3/4)<<24|0xffffff);
        }

        p.pushMatrix();
        p.translate(960,325);
        p.scale(.81f);
        p.translate(-960,-250);
        Identifier logo=PIXEL_LOGO;
        sprite(g,logo,960,257,1114,174,0xb3000712);
        sprite(g,logo,960,250,1110,174,0xffffffff);
        p.popMatrix();
        p.popMatrix();
    }
}
