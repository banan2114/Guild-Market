package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import static ru.arena.guildmarket.client.MarketWidgets.*;

abstract class MarketChildScreen extends Screen {
    final MarketScreen parent;
    int x,y,w,h;
    MarketChildScreen(MarketScreen parent,String title){super(Text.literal(title));this.parent=parent;}
    void bounds(int maxWidth,int maxHeight){w=Math.min(width-16,maxWidth);h=Math.min(height-16,maxHeight);x=(width-w)/2;y=(height-h)/2;}
    ButtonWidget button(int bx,int by,int bw,String label,boolean accent,Runnable action){return addDrawableChild(new FlatButton(bx,by,bw,20,label,accent,action));}
    void panel(DrawContext c){c.fill(0,0,width,height,0xbb080e10);c.fill(x,y,x+w,y+h,PANEL);c.fill(x,y,x+w,y+1,LINE);c.fill(x,y+h-1,x+w,y+h,LINE);c.fill(x,y,x+1,y+h,LINE);c.fill(x+w-1,y,x+w,y+h,LINE);c.fill(x,y,x+w,y+2,GREEN);text(c,getTitle().getString(),x+11,y+12,GREEN,w-22);}
    void text(DrawContext c,String value,int tx,int ty,int color,int max){c.drawText(textRenderer,textRenderer.trimToWidth(value,Math.max(0,max)),tx,ty,color,false);}
    int wrapped(DrawContext c,String value,int tx,int ty,int max,int color){for(var line:textRenderer.wrapLines(Text.literal(value),max)){c.drawText(textRenderer,line,tx,ty,color,false);ty+=12;}return ty;}
    @Override public void tick(){parent.tick();}
    @Override public void close(){client.setScreen(parent);}
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext c,int mx,int my,float delta){}
}
