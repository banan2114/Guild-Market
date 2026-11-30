package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.text.Text;
import java.util.*;
import net.minecraft.text.OrderedText;
import static ru.arena.guildmarket.client.MarketWidgets.*;

final class ConfirmTradeScreen extends MarketChildScreen {
    private final MarketScreen.Trade trade;
    private final Screen back;
    private List<OrderedText> lines=List.of();
    private boolean submitted;
    ConfirmTradeScreen(MarketScreen parent,MarketScreen.Trade trade){this(parent,trade,parent);}
    ConfirmTradeScreen(MarketScreen parent,MarketScreen.Trade trade,Screen back){super(parent,trade.title());this.trade=trade;this.back=back;}
    @Override protected void init(){
        bounds(380,230);var wrapped=new ArrayList<OrderedText>();for(String s:trade.lines())wrapped.addAll(textRenderer.wrapLines(Text.literal(s),w-24));lines=List.copyOf(wrapped);
        h=Math.min(height-16,Math.max(145,lines.size()*13+79));y=(height-h)/2;
        button(x+10,y+h-30,(w-26)/2,"Назад",false,this::close);
        button(x+16+(w-26)/2,y+h-30,(w-26)/2,"Подтвердить",true,()->{if(submitted||parent.busy())return;submitted=true;client.setScreen(back instanceof ContractsScreen?back:parent);parent.submit(trade);});
        if(!trade.details().isEmpty())button(x+w-37,y+7,26,"?",false,()->{}).setTooltip(Tooltip.of(Text.literal(String.join("\n",trade.details()))));
    }
    @Override public void close(){client.setScreen(back);}
    @Override public void render(DrawContext c,int mx,int my,float delta){panel(c);int yy=y+36;for(var line:lines){c.drawText(textRenderer,line,x+12,yy,WHITE,false);yy+=13;}super.render(c,mx,my,delta);}
}
