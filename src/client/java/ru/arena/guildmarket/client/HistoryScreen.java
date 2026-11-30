package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.*;
import net.minecraft.text.Text;
import ru.arena.guildmarket.economy.*;
import java.util.*;
import static ru.arena.guildmarket.client.MarketWidgets.*;

final class HistoryScreen extends MarketChildScreen {
    private TextFieldWidget search;
    private HistoryUi.Kind kind=HistoryUi.Kind.ALL;
    private int page;
    private String query="";
    HistoryScreen(MarketScreen parent){super(parent,"История операций");}
    private List<String> entries(){return HistoryUi.filter(parent.data().journal(),query,kind);}
    private int rows(){return Math.max(1,(h-92)/33);}
    @Override protected void init(){
        bounds(600,340);clearChildren();
        if(search==null){search=new TextFieldWidget(textRenderer,x+11,y+32,w-110,18,Text.literal("Поиск в истории"));search.setMaxLength(64);search.setPlaceholder(Text.literal("Поиск по товару или операции…"));search.setChangedListener(s->{query=s;page=0;});}
        search.setPosition(x+11,y+32);search.setWidth(w-110);addDrawableChild(search);
        button(x+w-91,y+31,80,new String[]{"Все","Продажи","Покупки","Лоты","Почта","Контракты"}[kind.ordinal()],kind!=HistoryUi.Kind.ALL,()->{kind=HistoryUi.Kind.values()[(kind.ordinal()+1)%HistoryUi.Kind.values().length];page=0;init();});
        button(x+11,y+h-30,38,"‹",false,()->page=Math.floorMod(page-1,MarketUiModel.pages(entries().size(),rows())));
        button(x+w-49,y+h-30,38,"›",false,()->page=(page+1)%MarketUiModel.pages(entries().size(),rows()));
        button(x+w/2-45,y+h-30,90,"Назад",false,this::close);
    }
    @Override public void render(DrawContext c,int mx,int my,float delta){
        panel(c);var entries=entries();page=Math.clamp(page,0,MarketUiModel.pages(entries.size(),rows())-1);String hover=null;
        if(entries.isEmpty())text(c,"Операций по этому запросу нет.",x+12,y+66,MUTED,w-24);
        for(int i=page*rows();i<Math.min(entries.size(),(page+1)*rows());i++){
            String entry=HistoryUi.display(entries.get(i),parent.data().ticksPerHour());int by=y+60+(i-page*rows())*33;
            int color=entries.get(i).contains("NPC купил")||entries.get(i).contains("Гильдия:")?GREEN:WHITE;
            var lines=textRenderer.wrapLines(Text.literal(entry),w-26);for(int k=0;k<Math.min(2,lines.size());k++)c.drawText(textRenderer,lines.get(k),x+12,by+k*12,color,false);
            c.fill(x+10,by+29,x+w-10,by+30,LINE);if(mx>=x+10&&mx<=x+w-10&&my>=by&&my<by+29)hover=entry;
        }
        String count=(page+1)+" / "+MarketUiModel.pages(entries.size(),rows())+" · "+entries.size()+" записей";text(c,count,x+w-170,y+13,MUTED,158);
        super.render(c,mx,my,delta);if(hover!=null)c.drawOrderedTooltip(textRenderer,textRenderer.wrapLines(Text.literal(hover),Math.min(360,width-24)),mx,my);
    }
}
