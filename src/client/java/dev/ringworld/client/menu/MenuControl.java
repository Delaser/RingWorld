package dev.ringworld.client.menu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** Title screen utilities with keyboard and narrator support. */
public final class MenuControl extends MenuButton {
    public enum Kind { MUSIC, ORIGINAL, RETURN }
    public final Kind kind;
    private int lastMode=-1;
    public MenuControl(int x,int y,int width,Kind kind){
        super(x,y,width,20,Component.empty());
        this.kind=kind;
        label();
    }
    private void label(){
        int mode=OrbitalMenu.muted()?1:0;
        if(lastMode==mode)return;
        lastMode=mode;
        setMessage(Component.translatable("ringworld.menu." + switch(kind){
            case MUSIC -> OrbitalMenu.muted() ? "unmute" : "mute";
            case ORIGINAL -> "original";
            case RETURN -> "return";
        }));
    }
    @Override public void onPress(InputWithModifiers input){
        switch(kind){
            case MUSIC -> OrbitalMenu.toggleMute();
            default -> OrbitalMenu.toggle();
        }
        label();
    }
    @Override protected void drawFace(GuiGraphicsExtractor g){
        label();
        var mc=Minecraft.getInstance();
        int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        boolean hot=isHovered()||(isFocused()&&mc.getLastInputType().isKeyboard());
        g.fill(x,y,x+w,y+h,hot?0xe7224972:0xc4051226);
        g.outline(x,y,w,h,hot?0xffc7eaff:0xb86191c1);
        var p=g.pose();
        p.pushMatrix();
        p.translate(x+w*.5f,y+h*.5f);
        float s=Math.min(.91f,(w-10f)/Math.max(1,mc.font.width(getMessage())));
        p.scale(s);
        g.centeredText(mc.font,getMessage(),0,-4,hot?0xffffffff:0xffc6e4ff);
        p.popMatrix();
    }
}
