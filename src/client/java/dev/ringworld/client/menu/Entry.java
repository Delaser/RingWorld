package dev.ringworld.client.menu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.resources.Identifier;

public final class Entry extends MenuButton {
    private final Button original;
    private final Identifier block;
    private final int index;
    private final float scale;
    private final OrbitalMenu state;

    public Entry(int x,int y,int w,int h,Button original,int index,float scale,OrbitalMenu state) {
        super(x,y,w,h,original.getMessage());
        this.original=original;
        this.index=index;
        this.block=Orbit.texture("block/"+Orbit.LABELS[index]);
        this.scale=scale;
        this.state=state;
        active=original.active;
    }
    @Override public void onPress(InputWithModifiers input) {
        if (original.active) state.press(index, () -> original.onPress(input));
    }
    @Override protected void drawFace(GuiGraphicsExtractor g) {
        var mc=Minecraft.getInstance();
        float x=getX()+getWidth()/2f,y=getY()+getHeight()/2f;
        boolean hot=active && state.choice==index;
        int color=hot?0xfff0fcff:active?0xff599df9:0xff60708a;
        if(mc.options.languageCode.equals("en_us") || mc.options.languageCode.equals("en_gb")){
            Identifier label=block;
            float width=510*scale;
            Orbit.sprite(g,label,x,y+2*scale,width,68*scale,0xc5000c22);
            Orbit.sprite(g,label,x,y,width,68*scale,color);
        } else {
            float factor=Math.min(32*scale/9,(getWidth()-6f)/Math.max(1,mc.font.width(getMessage())));
            var p=g.pose();
            p.pushMatrix();
            p.translate(x,y);
            p.scale(factor,factor);
            g.centeredText(mc.font,getMessage(),0,-4,color);
            p.popMatrix();
        }
    }
}
