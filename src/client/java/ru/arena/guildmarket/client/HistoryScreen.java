package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.*;
import net.minecraft.text.Text;
import ru.arena.guildmarket.economy.*;
import java.util.*;
import static ru.arena.guildmarket.client.MarketWidgets.*;

/** «История» (журнал последних 200 операций) и «Сводка» (пожизненная денежная статистика, schema 7)
 * живут в одном вторичном окне: основные вкладки не меняются. */
final class HistoryScreen extends MarketChildScreen {
    private TextFieldWidget search;
    private HistoryUi.Kind kind=HistoryUi.Kind.ALL;
    private int page;
    private String query="";
    private boolean summary;
    HistoryScreen(MarketScreen parent){super(parent,"История и сводка");}
    private List<String> entries(){return HistoryUi.filter(parent.data().journal(),query,kind);}
    private int rows(){return Math.max(1,(h-92)/33);}
    @Override protected void init(){
        bounds(summary?620:600,summary?380:340);clearChildren();
        if(!summary){
            if(search==null){search=new TextFieldWidget(textRenderer,x+11,y+32,w-110,18,Text.literal("Поиск в истории"));search.setMaxLength(64);search.setPlaceholder(Text.literal("Поиск по товару или операции…"));search.setChangedListener(s->{query=s;page=0;});}
            search.setPosition(x+11,y+32);search.setWidth(w-110);addDrawableChild(search);
            button(x+w-91,y+31,80,new String[]{"Все","Продажи","Покупки","Лоты","Почта","Контракты"}[kind.ordinal()],kind!=HistoryUi.Kind.ALL,()->{kind=HistoryUi.Kind.values()[(kind.ordinal()+1)%HistoryUi.Kind.values().length];page=0;init();});
            button(x+11,y+h-30,38,"‹",false,()->page=Math.floorMod(page-1,MarketUiModel.pages(entries().size(),rows())));
            button(x+w-49,y+h-30,38,"›",false,()->page=(page+1)%MarketUiModel.pages(entries().size(),rows()));
            button(x+w-117,y+31,26,"Σ",true,()->{summary=true;init();}); // перейти в «Сводку»
        }else{
            button(x+w-91,y+31,80,"Журнал",true,()->{summary=false;init();});
            button(x+11,y+h-30,150,"Сбросить статистику",false,this::confirmReset);
        }
        button(x+w/2-45,y+h-30,90,"Назад",false,this::close);
    }
    private void confirmReset(){
        var trade=new MarketScreen.Trade("reset_analytics","",0,0,0,parent.data().revision(),"Сбросить статистику?",
            List.of("Обнулятся личные и гильдийные счётчики «Аналитики».","Кошелёк, почта, лоты и история не изменятся.","Отменить это нельзя."),
            List.of("Суммы копятся с обновления до 0.8.0: прошлые сделки в счётчиках отсутствуют."));
        client.setScreen(new ConfirmTradeScreen(parent,trade,this));
    }
    @Override public void render(DrawContext c,int mx,int my,float delta){
        panel(c);
        if(summary){renderSummary(c);super.render(c,mx,my,delta);return;}
        var entries=entries();page=Math.clamp(page,0,MarketUiModel.pages(entries.size(),rows())-1);String hover=null;
        if(entries.isEmpty())text(c,"Операций по этому запросу нет.",x+12,y+66,MUTED,w-24);
        for(int i=page*rows();i<Math.min(entries.size(),(page+1)*rows());i++){
            String entry=HistoryUi.display(entries.get(i),parent.data().ticksPerHour());int by=y+60+(i-page*rows())*33;
            int color=entries.get(i).contains("NPC купил")||entries.get(i).contains("Гильдия:")?GREEN:WHITE;
            var lines=textRenderer.wrapLines(Text.literal(entry),w-26);for(int k=0;k<Math.min(2,lines.size());k++)c.drawText(textRenderer,lines.get(k),x+12,by+k*12,color,false);
            c.fill(x+10,by+29,x+w-10,by+30,LINE);if(mx>=x+10&&mx<=x+w-10&&my>=by&&my<by+29)hover=entry;
        }
        String count=(page+1)+" / "+MarketUiModel.pages(entries.size(),rows())+" · "+entries.size()+" записей";text(c,count,x+w-250,y+13,MUTED,170);
        super.render(c,mx,my,delta);if(hover!=null)c.drawOrderedTooltip(textRenderer,textRenderer.wrapLines(Text.literal(hover),Math.min(360,width-24)),mx,my);
    }
    private void renderSummary(DrawContext c){
        var a=parent.data().analytics();var t=a.totals();
        boolean compact=h<300;
        int yy=y+62;
        text(c,"Денежные потоки за всё время",x+12,yy,WHITE,w-24);yy+=15;
        yy=stat(c,"Куплено у NPC: −"+MarketScreen.money(t.spentOffers())+" ("+t.spentOffersCount()+" оп.)",yy,MUTED);
        yy=stat(c,"Скупка гильдией: +"+MarketScreen.money(t.earnedVendor())+" ("+t.earnedVendorCount()+" оп.)",yy,MUTED);
        yy=stat(c,"Продажи лотов: +"+MarketScreen.money(t.earnedLots())+" (налог −"+MarketScreen.money(t.taxesPaid())+")",yy,MUTED);
        yy=stat(c,"Контракты: +"+MarketScreen.money(t.earnedContracts())+" (выполнено "+t.contractsCompleted()+")",yy,MUTED);
        yy=stat(c,"Комиссии и налоги: −"+MarketScreen.money(t.listingFeesPaid()+t.taxesPaid())+" (лоты: "+t.lotsListed()+")",yy,MUTED);
        yy=stat(c,"Банк: проценты −"+MarketScreen.money(t.bankInterestPaid())+" · комиссии −"+MarketScreen.money(t.bankFeesPaid())+" · пени −"+MarketScreen.money(t.bankPenaltiesPaid()),yy,MUTED);
        if(!compact){
            yy=stat(c,"Списано за невозврат: −"+MarketScreen.money(t.seizedLosses())+" (кредитов: "+t.loansDefaulted()+")",yy,MUTED);
        }
        yy+=2;
        String sign=t.netCashFlow()>=0?"+":"−";
        text(c,"ИТОГО: "+sign+MarketScreen.money(Math.abs(t.netCashFlow())),x+12,yy,t.netCashFlow()>=0?GOLD:RED,w-24);yy+=16;
        if(!a.topGoods().isEmpty()){
            yy=stat(c,"Топ товаров по обороту:",yy,WHITE);
            int shown=0;
            for(var g:a.topGoods()){
                if(shown>=(compact?2:3))break;
                long net=g.earned()-g.spent();
                String name=g.id();
                for(var row:parent.data().goods())if(row.id().equals(g.id())){name=row.name();break;}
                yy=stat(c,name+": "+(net>=0?"+":"−")+MarketScreen.money(Math.abs(net))+" (к. +"+g.unitsBought()+" / пр. "+g.unitsSold()+")",yy,net>=0?WHITE:MUTED);
                shown++;
            }
            yy+=2;
        }
        long paidVendor=0,paidContracts=0,fees=0,interest=0,writtenOff=0;
        for(var gs:a.guild()){paidVendor+=gs.paidVendor();paidContracts+=gs.paidContracts();fees+=gs.bankFeesReceived();interest+=gs.bankInterestReceived();writtenOff+=gs.writtenOff();}
        yy=stat(c,"Гильдии за всё время:",yy,WHITE);
        yy=stat(c,"выплачено скупкой "+MarketScreen.money(paidVendor)+" · лотами NPC "+MarketScreen.money(a.paidLots()),yy,MUTED);
        if(!compact){
            yy=stat(c,"контракты "+MarketScreen.money(paidContracts)+" · банк получил: комиссии "+MarketScreen.money(fees)+", проценты "+MarketScreen.money(interest),yy,MUTED);
            yy=stat(c,"списано как убыток: "+MarketScreen.money(writtenOff),yy,writtenOff>0?RED:MUTED);
        }
        if(yy<y+h-34)wrapped(c,"Себестоимость добытого вами неизвестна — показаны только денежные потоки.",x+12,y+h-52,w-24,MUTED);
    }
    private int stat(DrawContext c,String line,int yy,int color){text(c,line,x+12,yy,color,w-24);return yy+12;}
}
