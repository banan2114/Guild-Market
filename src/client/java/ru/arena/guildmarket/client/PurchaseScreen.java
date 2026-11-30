package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.*;
import net.minecraft.text.Text;
import ru.arena.guildmarket.economy.*;
import java.util.*;
import static ru.arena.guildmarket.client.MarketWidgets.*;

/** One explicit offer, one quantity, one exact total. Live reads never rebuild the input. */
final class PurchaseScreen extends MarketChildScreen {
    private final long offerId;
    private TextFieldWidget amount;
    private String value="1";
    private ButtonWidget next,minus,plus,max;
    private final Map<ButtonWidget,Integer> presets=new LinkedHashMap<>();
    PurchaseScreen(MarketScreen parent,long offerId){super(parent,"Покупка · количество");this.offerId=offerId;}
    private MarketView.Listing offer(){return parent.data().offers().stream().filter(o->o.id()==offerId).findFirst().orElse(null);}
    private int maximum(){var o=offer();return o==null?0:TradeMath.purchaseMaximum(parent.data().cash(),o.unitPrice(),o.count());}
    private int count(){return TradeMath.parseCount(value);}
    private void choose(int n){amount.setText(Integer.toString(Math.clamp(n,1,Math.max(1,maximum()))));}
    private String optLock(){var o=offer();if(o==null||!o.status().equals("opt"))return "";var g=parent.data().goods().stream().filter(v->v.id().equals(o.item())).findFirst().orElse(null);int pts=parent.data().reputation().getOrDefault(g==null?"":g.sector(),0);return Reputation.tierOf(pts)>=1?"":"Оптовый лот: нужна репутация «Знакомый» (20 очков) в этой гильдии.";}
    private String reason(){var o=offer();return parent.busy()?"Ожидается ответ или торговля заблокирована":!optLock().isEmpty()?optLock():o==null?"Предложение закончилось. Вернитесь к списку.":count()==0?"Введите от 1 до 64 шт.":count()>o.count()?"В предложении осталось "+o.count()+" шт.":count()>maximum()?"Не хватает денег на это количество":"";}
    @Override protected void init(){
        bounds(380,240);clearChildren();presets.clear();
        minus=button(x+12,y+77,28,"−",false,()->choose(Math.max(1,count())-1));
        amount=new TextFieldWidget(textRenderer,x+46,y+77,64,20,Text.literal("Количество от 1 до 64"));amount.setMaxLength(2);amount.setTextPredicate(s->s.matches("[0-9]*"));amount.setText(value);amount.setChangedListener(s->{value=s;update();});addDrawableChild(amount);
        plus=button(x+116,y+77,28,"+",false,()->choose(Math.max(1,count())+1));
        max=button(x+150,y+77,w-162,"Макс.",false,()->choose(maximum()));
        for(int i=0;i<3;i++){int n=new int[]{1,16,64}[i];presets.put(button(x+12+i*((w-32)/3+4),y+102,(w-32)/3,Integer.toString(n)+" шт.",false,()->amount.setText(Integer.toString(n))),n);}
        button(x+12,y+h-30,(w-30)/2,"Назад",false,this::close);
        next=button(x+18+(w-30)/2,y+h-30,(w-30)/2,"Далее…",true,this::confirm);update();
    }
    private void update(){if(next==null)return;next.active=reason().isEmpty();int m=maximum();minus.active=!parent.busy()&&count()>1;plus.active=!parent.busy()&&count()<m;max.active=!parent.busy()&&m>0;for(var p:presets.entrySet())p.getKey().active=!parent.busy()&&p.getValue()<=m;}
    private void confirm(){
        if(!reason().isEmpty())return;var o=offer();int n=count();long total=TradeMath.total(o.unitPrice(),n);String name=parent.data().goods().stream().filter(g->g.id().equals(o.item())).findFirst().orElseThrow().name();
        client.setScreen(new ConfirmTradeScreen(parent,new MarketScreen.Trade("buy",o.item(),n,o.unitPrice(),o.id(),parent.data().revision(),"Подтвердить покупку?",List.of(name+" × "+n,"За штуку: "+MarketScreen.money(o.unitPrice()),"К оплате: "+MarketScreen.money(total),"Останется: "+MarketScreen.money(parent.data().cash()-total),"Покупка придёт во вкладку «Почта».")),this));
    }
    @Override public void tick(){super.tick();update();}
    @Override public void render(DrawContext c,int mx,int my,float delta){
        panel(c);var o=offer();
        if(o!=null){String name=parent.data().goods().stream().filter(g->g.id().equals(o.item())).findFirst().orElseThrow().name();boolean opt=o.status().equals("opt");text(c,name+(opt?"  · ОПТ":""),x+12,y+31,opt?GOLD:WHITE,w-24);text(c,MarketScreen.money(o.unitPrice())+" / шт. · в наличии "+o.count()+(opt?" · скидка гильдии":""),x+12,y+45,MUTED,w-24);text(c,"Доступно к покупке: "+maximum()+" шт. (до 64 за раз)",x+12,y+59,MUTED,w-24);
            long total=count()==0?0:o.unitPrice()*count();text(c,"К оплате: "+MarketScreen.money(total),x+12,y+132,GOLD,w-24);text(c,"Останется: "+MarketScreen.money(parent.data().cash()-total),x+12,y+146,total>parent.data().cash()?RED:WHITE,w-24);
        }
        String why=reason();wrapped(c,why.isEmpty()?"Покупка придёт в «Почту», а не сразу в инвентарь.":why,x+12,y+163,w-24,why.isEmpty()?MUTED:RED);super.render(c,mx,my,delta);
    }
}
