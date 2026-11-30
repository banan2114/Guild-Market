package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import ru.arena.guildmarket.economy.*;
import java.util.*;
import static ru.arena.guildmarket.client.MarketWidgets.*;

final class MarketInfoScreen extends MarketChildScreen {
    private final boolean help;
    MarketInfoScreen(MarketScreen parent,boolean help){super(parent,help?"Как торговать":"Цена и спрос");this.help=help;}
    @Override protected void init(){bounds(440,285);button(x+w/2-45,y+h-30,90,"Назад",false,this::close);}
    @Override public void render(DrawContext c,int mx,int my,float delta){
        panel(c);var v=parent.data();int yy=y+36;
        if(help){
            for(String line:List.of("Купить → количество → подтвердить → «Почта».","Продать сразу — дешевле, зато без ожидания.","Лот — своя цена, но нет гарантии продажи.","Возвраты и покупки ждут в «Почте».","История хранит последние 200 операций.","О продаже лота придёт сообщение в чат.","Мир не ставится на паузу.")){yy=wrapped(c,line,x+12,yy,w-24,WHITE)+5;}
        }else{
            var g=parent.selectedRow();text(c,g.name()+": "+MarketScreen.money(g.price())+" / шт.",x+12,yy,WHITE,w-24);yy+=14;
            int dir=PriceTrend.direction(g.price(),g.history());text(c,PriceTrend.label(g.price(),g.history())+" за предыдущий час биржи",x+12,yy,dir>0?GREEN:dir<0?RED:MUTED,w-24);yy+=14;
            var data=g.history();int ch=h>=260?44:30,cw=w-24,cx=x+12,cy=yy;c.fill(cx,cy,cx+cw,cy+ch,BG);
            if(data.size()>1){long lo=Collections.min(data),hi=Collections.max(data),span=Math.max(1,hi-lo);for(int px=0;px<cw;px++){double t=px*(data.size()-1.0)/Math.max(1,cw-1);int i=Math.min(data.size()-2,(int)t);double value=data.get(i)+(data.get(i+1)-data.get(i))*(t-i);int py=cy+ch-3-(int)((value-lo)*(ch-6)/span);c.fill(cx+px,py,cx+px+1,py+1,GREEN);}}
            else text(c,"История цены ещё накапливается",cx+4,cy+ch/2-4,MUTED,cw-8);
            yy+=ch+6;
            boolean eventNews=!v.eventNews().isEmpty();
            if(h>=260)yy=wrapped(c,eventNews?v.eventNews():v.headline(),x+12,yy,w-24,eventNews?GOLD:MUTED)+6;
            yy=wrapped(c,"Скупка: "+MarketScreen.money(g.vendorPrice())+" / шт. Сейчас примут до "+g.vendorCapacity()+" шт.",x+12,yy,w-24,WHITE)+4;
            // Guild warehouse stock: deficit / normal / surplus with a gauge and a plain reason.
            String status=g.stockStatus().isEmpty()?"Нормальные запасы":g.stockStatus();
            int scol=status.equals("Дефицит")?GREEN:status.equals("Избыток")?RED:MUTED;
            text(c,"Запасы гильдий: "+status,x+12,yy,scol,w-24);yy+=12;
            int gw=w-24;c.fill(x+12,yy,x+12+gw,yy+5,BG);
            if(g.stockCapacity()>0){
                int fw=(int)Math.clamp(Math.round(gw*(double)g.stock()/g.stockCapacity()),0,gw);
                c.fill(x+12,yy,x+12+fw,yy+5,scol==MUTED?0xff6f8f8a:scol);
                int tx=x+12+(int)((long)gw*g.stockTarget()/g.stockCapacity());c.fill(tx,yy-1,tx+1,yy+6,WHITE);
                if(g.stockReserved()>0){int rx=x+12+(int)Math.clamp((long)gw*(g.stock()+g.stockReserved())/g.stockCapacity(),0,gw);c.fill(rx,yy-1,rx+1,yy+6,GOLD);}
            }
            yy+=9;
            String numbers="≈ "+g.stock()+" шт. · норма "+g.stockTarget()+" · вместимость "+g.stockCapacity()+(g.stockReserved()>0?" · резерв "+g.stockReserved():"");
            text(c,numbers,x+12,yy,MUTED,w-24);yy+=12;
            yy=wrapped(c,g.stockNote(),x+12,yy,w-24,MUTED)+4;
            if(yy<y+h-52)text(c,"Бюджет торговца: "+MarketScreen.money(g.guildFunds()),x+12,yy,MUTED,w-24);
        }
        super.render(c,mx,my,delta);
    }
}
