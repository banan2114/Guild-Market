package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.*;
import net.minecraft.text.Text;
import ru.arena.guildmarket.economy.*;
import java.util.*;
import static ru.arena.guildmarket.client.MarketWidgets.*;

final class ListingScreen extends MarketChildScreen {
    private final String item;
    private final boolean fromMail;
    private TextFieldWidget amount,price;
    private final int initialCount;
    private ButtonWidget submit;
    private String oldTip="";
    ListingScreen(MarketScreen parent,MarketView.Row row,int count){this(parent,row,count,false);}
    ListingScreen(MarketScreen parent,MarketView.Row row,int count,boolean fromMail){super(parent,fromMail?"Выставить из почты":"Выставить на продажу");item=row.id();this.fromMail=fromMail;initialCount=Math.min(count,Math.max(1,available(row)));}
    private int available(MarketView.Row row){return fromMail?row.mail():row.held();}
    private MarketView.Row row(){return parent.data().goods().stream().filter(g->g.id().equals(item)).findFirst().orElseThrow();}
    private int count(){return TradeMath.parseCount(amount==null?"":amount.getText());}
    private long unit(){return TradeMath.parsePrice(price==null?"":price.getText());}
    private long total(){return count()>0&&unit()>0?TradeMath.total(unit(),count()):0;}
    private long fee(){return TradeMath.listingFee(total(),parent.data().listingFee());}
    @Override protected void init(){
        bounds(380,244);var focus=getFocused();clearChildren();setFocused(null);
        if(amount==null){amount=new TextFieldWidget(textRenderer,x+12,y+61,61,18,Text.literal("Количество"));amount.setMaxLength(2);amount.setTextPredicate(s->s.matches("[0-9]*"));amount.setText(Integer.toString(initialCount));}
        if(price==null){price=new TextFieldWidget(textRenderer,x+85,y+61,w-98,18,Text.literal("Цена за одну штуку"));price.setMaxLength(12);price.setTextPredicate(s->s.matches("[0-9]*([.,][0-9]{0,2})?"));price.setText(String.format(Locale.ROOT,"%.2f",row().price()/100.0));}
        amount.setPosition(x+12,y+61);price.setPosition(x+85,y+61);price.setWidth(w-98);addDrawableChild(amount);addDrawableChild(price);
        button(x+12,y+83,54,"Макс.",false,()->amount.setText(Integer.toString(Math.min(64,available(row())))));
        button(x+w-134,y+103,122,"Как на рынке",false,()->price.setText(String.format(Locale.ROOT,"%.2f",row().price()/100.0)));
        button(x+12,y+h-30,(w-30)/2,"Назад",false,this::close);
        submit=button(x+18+(w-30)/2,y+h-30,(w-30)/2,"Далее…",true,()->{
            if(!reason().isEmpty())return;var v=parent.data();long gross=total(),tax=TradeMath.roundedCharge(gross,v.salesTax());
            var trade=new MarketScreen.Trade(fromMail?"relist":"list",item,count(),unit(),0,v.revision(),"Выставить товар?",List.of(
                row().name()+" × "+count()+" по "+MarketScreen.money(unit()),(fromMail?"Из почты. Новая комиссия: ":"Комиссия сейчас: ")+MarketScreen.money(fee()),
                "При продаже: ≈ "+MarketScreen.money(gross-tax)+" на счёт.","Покупатель может не найтись. Комиссия не возвращается."),
                List.of("Стоимость всего лота: "+MarketScreen.money(gross),"Налог при одной продаже: "+MarketScreen.money(tax),"Результат с учётом комиссии: "+MarketScreen.money(gross-tax-fee()),"При частичных продажах округление может увеличить налог.","Срок: "+HistoryUi.duration(v.lifetime(),v.ticksPerHour())));
            client.setScreen(new ConfirmTradeScreen(parent,trade,this));
        });
        if(focus==amount||focus==price)setFocused(focus);update();
    }
    private String reason(){var v=parent.data();return parent.busy()?"Ожидается ответ на сделку":count()==0?"Количество: 1–64":count()>available(row())?(fromMail?"В почте уже недостаточно товара":"Не хватает обычных предметов в инвентаре"):unit()<1||unit()>row().maxUnitPrice()?"Цена: от 0.01 до "+MarketScreen.money(row().maxUnitPrice()):v.orders().size()>=v.maxOrders()?"Достигнут лимит лотов":v.cash()<fee()?"Не хватает денег на комиссию":"";}
    private void update(){String reason=reason();submit.active=reason.isEmpty();String tip=reason.isEmpty()?"Показать итог перед отправкой":reason;if(!tip.equals(oldTip)){oldTip=tip;submit.setTooltip(Tooltip.of(Text.literal(tip)));}}
    @Override public void tick(){super.tick();update();}
    @Override public void render(DrawContext c,int mx,int my,float delta){
        update();panel(c);text(c,row().name()+(fromMail?" · в почте ":" · с собой ")+available(row()),x+12,y+31,WHITE,w-24);text(c,"Количество",x+12,y+48,MUTED,65);text(c,"Цена за штуку, кр.",x+85,y+48,MUTED,w-100);
        text(c,"Ориентир: "+MarketScreen.money(row().price()),x+12,y+109,MUTED,w-153);
        text(c,"Комиссия: "+MarketScreen.money(fee()),x+12,y+130,GOLD,w-24);
        String why=reason();text(c,why.isEmpty()?"Нужно дождаться покупателя.":why,x+12,y+148,why.isEmpty()?MUTED:RED,w-24);
        text(c,"Срок: "+HistoryUi.duration(parent.data().lifetime(),parent.data().ticksPerHour()),x+12,y+166,MUTED,w-24);
        super.render(c,mx,my,delta);
    }
}
