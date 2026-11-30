package ru.arena.guildmarket.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

final class MarketWidgets {
    static final int BG=0xff101719, PANEL=0xff182326, LINE=0xff2a3c40, WHITE=0xffe6eddf, MUTED=0xff91a6a5, GREEN=0xff8ed6b0, GOLD=0xffdfbd77, RED=0xffe5a093;
    static class FlatButton extends ButtonWidget {
        final boolean accent;
        FlatButton(int x, int y, int w, int h, String text, boolean accent, Runnable action) {
            super(x, y, w, h, Text.literal(text), b -> action.run(), DEFAULT_NARRATION_SUPPLIER); this.accent=accent;
        }
        @Override protected void renderWidget(DrawContext c,int mouseX,int mouseY,float delta) {
            int bg=!active?0xff202b2d:isHovered()||isFocused()?0xff3b5758:accent?0xff284c42:0xff273639;
            c.fill(getX(),getY(),getX()+width,getY()+height,bg);
            if(accent&&active)c.fill(getX(),getY()+height-1,getX()+width,getY()+height,GREEN);
            if(isFocused()&&active){c.fill(getX(),getY(),getX()+width,getY()+1,GOLD);c.fill(getX(),getY()+height-1,getX()+width,getY()+height,GOLD);c.fill(getX(),getY(),getX()+1,getY()+height,GOLD);c.fill(getX()+width-1,getY(),getX()+width,getY()+height,GOLD);}
            var tr=MinecraftClient.getInstance().textRenderer;
            String label=tr.trimToWidth(getMessage().getString(),Math.max(0,width-6));
            c.drawText(tr,label,getX()+(width-tr.getWidth(label))/2,getY()+(height-8)/2,active?WHITE:0xff687775,false);
        }
    }
}
