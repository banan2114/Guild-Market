package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import ru.arena.guildmarket.economy.*;
import java.util.*;
import static ru.arena.guildmarket.client.MarketWidgets.*;

/** Secondary task window, not a fifth primary tab. Stable widgets across partial-delivery replies. */
final class ContractsScreen extends MarketChildScreen {
    private boolean active;
    private int page;
    private List<Long> ids=List.of();
    private final List<ButtonWidget> actions=new ArrayList<>(),cancels=new ArrayList<>();
    private final Map<ButtonWidget,String> tips=new IdentityHashMap<>();
    ContractsScreen(MarketScreen parent){super(parent,"Контракты гильдий");}
    private int rows(){return Math.max(1,(h-100)/65);}
    private List<MarketView.ContractRow> entries(){return parent.data().contracts().stream().filter(c->c.accepted()==active).sorted(Comparator.comparingLong(MarketView.ContractRow::expires).thenComparingLong(MarketView.ContractRow::id)).toList();}
    private MarketView.ContractRow entry(long id){return parent.data().contracts().stream().filter(c->c.id()==id).findFirst().orElse(null);}
    private MarketView.Row good(String id){return parent.data().goods().stream().filter(g->g.id().equals(id)).findFirst().orElseThrow();}
    private List<Long> visible(){var list=entries();int start=Math.min(page*rows(),list.size());return list.subList(start,Math.min(list.size(),start+rows())).stream().map(MarketView.ContractRow::id).toList();}
    @Override protected void init(){
        bounds(600,340);clearChildren();actions.clear();cancels.clear();tips.clear();page=Math.clamp(page,0,MarketUiModel.pages(entries().size(),rows())-1);
        button(x+10,y+30,(w-25)/2,"Доступные",!active,()->{active=false;page=0;init();});
        button(x+15+(w-25)/2,y+30,(w-25)/2,"Мои",active,()->{active=true;page=0;init();});
        ids=visible();for(int i=0;i<ids.size();i++){long id=ids.get(i);int by=y+58+i*65;
            actions.add(button(x+w-94,by+(active?1:17),82,active?"Сдать до 64…":"Принять…",true,()->confirm(id,false)));
            if(active)cancels.add(button(x+w-94,by+27,82,"Прекратить…",false,()->confirm(id,true)));
        }
        button(x+10,y+h-29,27,"‹",false,()->{page=Math.floorMod(page-1,MarketUiModel.pages(entries().size(),rows()));init();});
        button(x+43,y+h-29,27,"›",false,()->{page=(page+1)%MarketUiModel.pages(entries().size(),rows());init();});
        button(x+w-90,y+h-29,80,"Назад",false,this::close);update();
    }
    private String reason(MarketView.ContractRow c){
        if(parent.busy())return "Ожидается ответ или торговля заблокирована";
        if(c==null||c.expires()<=parent.data().hour())return "Контракт истёк; обновите данные";
        if(!c.accepted()){
            if(!parent.data().contractsEnabled())return "Новые заказы отключены";
            if(c.bulk()&&Reputation.tierOf(parent.data().reputation().getOrDefault(c.sector(),0))<Reputation.BULK_TIER)return "Крупный заказ: нужна репутация «Свой» в гильдии «"+MarketEngine.sectorName(c.sector())+"»";
            if(parent.data().contracts().stream().filter(MarketView.ContractRow::accepted).count()>=Contracts.ACTIVE_LIMIT)return "У вас уже два активных контракта";
            return "";
        }
        return good(c.item()).held()<1?"Нет обычных предметов этого вида в основном инвентаре":"";
    }
    private void tip(ButtonWidget b,String value){if(!Objects.equals(tips.get(b),value)){tips.put(b,value);b.setTooltip(Tooltip.of(Text.literal(value)));}}
    private void update(){for(int i=0;i<actions.size();i++){var c=entry(ids.get(i));var b=actions.get(i);String reason=reason(c);b.active=reason.isEmpty();tip(b,reason.isEmpty()?active?"Сдать до 64 из основного инвентаря. Оплата фиксирована, налога нет.":"До двух активных заказов. Оплата фиксируется, срок начинается сейчас.":reason);if(active){var cancel=cancels.get(i);cancel.active=!parent.busy()&&c!=null;tip(cancel,"Без штрафа. Сданные предметы не возвращаются; уже выплаченное остаётся у вас.");}}}
    private void confirm(long id,boolean cancel){
        var c=entry(id);if(c==null||parent.busy())return;var g=good(c.item());String action,title;int count=0;List<String> lines;
        if(cancel){action="contract_cancel";title="Прекратить контракт?";lines=List.of(g.name()+": сдано "+c.delivered()+" / "+c.count(),"Уже выплаченное останется у вас.","Сданные предметы не возвращаются. Штрафа нет.");}
        else if(c.accepted()){
            count=Math.min(64,Math.min(g.held(),c.count()-c.delivered()));if(count<1)return;action="contract_deliver";title="Сдать партию?";
            lines=List.of(g.name()+" × "+count,"Получите: "+MarketScreen.money(c.unitPrice()*count),"Предметы уйдут из основного инвентаря.","Цена зафиксирована. Налога и комиссии нет.");
        }else{action="contract_accept";title="Принять контракт?";var linesList=new ArrayList<>(List.of(g.name()+" × "+c.count()+" по "+MarketScreen.money(c.unitPrice()),"Всего за выполнение: "+MarketScreen.money(c.unitPrice()*c.count()),"Можно сдавать частями. Оплата за каждую партию.","Срок: "+HistoryUi.duration(parent.data().contractLifetime(),parent.data().ticksPerHour())+". За отказ/провал штрафа нет."));if(c.bulk())linesList.add("КРУПНЫЙ ЗАКАЗ ×1.6. Награда по той же цене — доступен с репутации «Свой».");lines=List.copyOf(linesList);}
        client.setScreen(new ConfirmTradeScreen(parent,new MarketScreen.Trade(action,c.item(),count,c.unitPrice(),c.id(),parent.data().revision(),title,lines),this));
    }
    @Override public void tick(){super.tick();if(!ids.equals(visible()))init();else update();}
    @Override public void render(DrawContext c,int mx,int my,float delta){
        panel(c);long accepted=parent.data().contracts().stream().filter(MarketView.ContractRow::accepted).count();text(c,"Активно: "+accepted+" / 2",x+w-112,y+12,GOLD,100);
        if(ids.isEmpty())wrapped(c,active?"Активных контрактов нет. Выберите заказ в «Доступных».":parent.data().contractsEnabled()?"Все заказы разобраны. Новые появятся после обновления доски.":"Новые контракты отключены. Принятые можно выполнить или прекратить.",x+12,y+65,w-24,MUTED);
        String hover=null;
        for(int i=0;i<ids.size();i++){var order=entry(ids.get(i));if(order==null)continue;int by=y+58+i*65;var g=good(order.item());
            text(c,g.name()+" · "+MarketEngine.sectorName(order.sector())+(order.bulk()?" · крупный":""),x+12,by+2,order.bulk()?GOLD:WHITE,w-115);
            text(c,order.accepted()?"Сдано "+order.delivered()+" / "+order.count():order.count()+" шт. × "+MarketScreen.money(order.unitPrice()),x+12,by+17,GOLD,w-115);
            text(c,order.accepted()?"Осталось: "+MarketScreen.money((order.count()-order.delivered())*order.unitPrice()):"Всего: "+MarketScreen.money(order.count()*order.unitPrice()),x+12,by+31,MUTED,w-115);
            text(c,"До "+(order.accepted()?"срока":"смены доски")+": ~"+HistoryUi.duration(Math.max(0,order.expires()-parent.data().hour()),parent.data().ticksPerHour()),x+12,by+45,MUTED,w-24);
            c.fill(x+10,by+61,x+w-10,by+62,LINE);
            if(mx>=x+10&&mx<x+w-100&&my>=by&&my<by+62)hover=g.name()+"\n"+MarketEngine.sectorName(order.sector())+" · "+order.count()+" шт. по "+MarketScreen.money(order.unitPrice())+"\nЦена фиксируется при принятии. Платёж за каждую партию, без налога. Срок идёт только при работающем мире. Сданное не возвращается, за отказ штрафа нет.";
        }
        String status=parent.statusMessage();if(status.isEmpty())status="Доска обновится через ~"+HistoryUi.duration(Math.max(0,parent.data().contractsRefresh()-parent.data().hour()),parent.data().ticksPerHour());
        StringBuilder rep=new StringBuilder("Репутация: ");boolean anyRep=false;for(String sector:Reputation.SECTORS){int pts=parent.data().reputation().getOrDefault(sector,0);if(pts<=0)continue;if(anyRep)rep.append(" · ");rep.append(MarketEngine.sectorName(sector)).append(' ').append(Reputation.nameOf(Reputation.tierOf(pts)));anyRep=true;}if(!anyRep)rep.append("нейтральная во всех гильдиях");
        text(c,rep.toString(),x+12,y+h-56,GOLD,w-24);
        text(c,status,x+10,y+h-43,MUTED,w-20);text(c,(page+1)+" / "+MarketUiModel.pages(entries().size(),rows()),x+79,y+h-23,MUTED,70);
        super.render(c,mx,my,delta);if(hover!=null)c.drawOrderedTooltip(textRenderer,textRenderer.wrapLines(Text.literal(hover),Math.min(300,width-24)),mx,my);
    }
}
