package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import ru.arena.guildmarket.economy.*;
import java.util.*;
import static ru.arena.guildmarket.client.MarketWidgets.*;

/** Вторичное окно «Дело жизни»: одна большая цепочка целей до звания «Фактор гильдий».
 * Только чтение: ни кнопок действий, ни новых вкладок — всё закрывается в мире. */
final class DeedsScreen extends MarketChildScreen {
    DeedsScreen(MarketScreen parent){super(parent,"Дело жизни · Фактор гильдий");}
    @Override protected void init(){bounds(470,320);button(x+w/2-45,y+h-28,90,"Назад",false,this::close);}
    @Override public void render(DrawContext c,int mx,int my,float delta){
        panel(c);var v=parent.data();int yy=y+34;
        long mask=v.deeds();int done=Deeds.claimedCount(mask);boolean complete=done==Deeds.chapters().size();
        text(c,complete?"«Фактор гильдий» — дело закрыто.":"Закрыто глав: "+done+" из "+Deeds.chapters().size(),x+12,yy,complete?GOLD:WHITE,w-24);yy+=14;
        yy=wrapped(c,complete?"Банк считает вас на ранг выше во всех гильдиях. Имя останется в истории рынка.":"Восемь глав «дела» для тех, кто решил, что рынок — надолго. Цифры — ваш реальный прогресс, обмануть их нельзя: они берутся из той же статистики, что и «Σ Сводка».",x+12,yy,w-24,MUTED)+4;
        for(var ch:Deeds.chapters()){
            boolean claimed=(mask&(1L<<ch.bit()))!=0;
            var p=Deeds.progress(ch.bit(),v.analytics().totals(),v.reputation());
            int nameColor=claimed?GREEN:ch.finalChapter()?GOLD:WHITE;
            String mark=claimed?"✓":Integer.toString(ch.bit()+1)+".";
            text(c,mark+" «"+ch.title()+"»",x+12,yy,nameColor,w-170);
            String right;
            if(claimed)right="закрыта";
            else if(ch.bit()==Deeds.TURNOVER||ch.bit()==Deeds.CHARTER)right=MarketScreen.money(p.current())+" / "+MarketScreen.money(p.target());
            else if(ch.bit()==Deeds.ACQUAINTANCE||ch.bit()==Deeds.FACTOR)right=p.current()+" из 4";
            else right=p.current()+" / "+p.target();
            text(c,right,x+w-10-textRenderer.getWidth(right),yy,claimed?GREEN:MUTED,w-10);
            yy+=10;
            text(c,textRenderer.trimToWidth(ch.requirement()+" · "+ch.reward(),w-40),x+30,yy,MUTED,w-40);
            yy+=15;
        }
        super.render(c,mx,my,delta);
    }
}
