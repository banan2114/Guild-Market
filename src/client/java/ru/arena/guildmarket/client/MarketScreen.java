package ru.arena.guildmarket.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.*;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import ru.arena.guildmarket.economy.*;
import ru.arena.guildmarket.network.MarketPackets.Request;
import java.util.*;
import java.util.List;
import static ru.arena.guildmarket.client.MarketWidgets.*;
import static ru.arena.guildmarket.economy.MarketUiModel.*;

/** Small task-based UI. Price-only snapshots update data, never recreate live widgets. */
public final class MarketScreen extends Screen {
    record Trade(String action,String item,int count,long unitPrice,long id,long revision,String title,List<String> lines,List<String> details) {
        Trade(String a,String item,int n,long price,long id,long rev,String title,List<String> lines){this(a,item,n,price,id,rev,title,lines,List.of());}
    }
    private MarketView view;
    private String selected,query="",tableQuery="",amountText="1";
    private int tab,page,tablePage,ticks,noticeUntil;
    private int x,y,w,h,left,bodyY,bodyH,rx,rw;
    private Layout layout;
    private Filter filter=Filter.ALL;
    private Sort sort=Sort.CATALOG;
    private TextFieldWidget search,tableSearch,amount;
    private String notice="";
    private boolean rebuild;
    private final UiRequests requests=new UiRequests();
    private final Map<ButtonWidget,String> tips=new IdentityHashMap<>();
    private final List<ButtonWidget> nav=new ArrayList<>(),buyButtons=new ArrayList<>(),rowActions=new ArrayList<>(),relistButtons=new ArrayList<>();
    private List<String> keys=List.of(),offerIds=List.of(),tableIds=List.of();
    private List<MarketView.Row> filtered=List.of();
    private ButtonWidget sellButton,listButton,maxButton,claimAll,favoriteButton;

    public MarketScreen(MarketView view){super(Text.literal("Биржа"));this.view=view;selected=view.goods().getFirst().id();}
    MarketView data(){return view;}
    String statusMessage(){return ticks<noticeUntil?notice:"";}
    MarketView.Row selectedRow(){return row(selected);}
    boolean busy(){return requests.busy()||view.locked();}
    private MarketView.Row row(String id){return view.goods().stream().filter(g->g.id().equals(id)).findFirst().orElse(view.goods().getFirst());}
    private int count(){return TradeMath.parseCount(amountText);}
    private int mailCount(){return view.goods().stream().mapToInt(MarketView.Row::mail).sum();}
    private List<MarketView.Row> catalogue(){return MarketUiModel.filter(view.goods(),query,filter,sort).stream().filter(g->tab!=1||g.held()>0).toList();}
    private List<MarketView.Listing> offers(){return view.offers().stream().filter(o->o.item().equals(selected)).sorted(Comparator.comparingLong(MarketView.Listing::unitPrice).thenComparingLong(MarketView.Listing::id)).toList();}
    private MarketView.Listing offer(String id){return view.offers().stream().filter(o->Long.toString(o.id()).equals(id)).findFirst().orElse(null);}
    private List<MarketView.Listing> lots(){String q=normalize(tableQuery);return view.orders().stream().filter(o->normalize(row(o.item()).name()).contains(q)||normalize(o.item()).contains(q)||Long.toString(o.id()).contains(q)).sorted(Comparator.comparingLong(MarketView.Listing::expires).thenComparingLong(MarketView.Listing::id)).toList();}
    private List<MarketView.Row> mail(){String q=normalize(tableQuery);return view.goods().stream().filter(g->g.mail()>0&&(normalize(g.name()).contains(q)||normalize(g.id()).contains(q))).toList();}
    private int tableRows(){return Math.max(1,(bodyH-51)/34);}
    private int offerSlots(){return 2;}
    private int offerStep(){return bodyH<155?32:44;}
    private List<String> structure(){
        List<String> result=new ArrayList<>();result.add(tab+"/"+page+"/"+tablePage);
        if(tab<2){
            var goods=catalogue();int start=Math.min(page*layout.rows(),goods.size());
            result.addAll(goods.subList(start,Math.min(goods.size(),start+layout.rows())).stream().map(MarketView.Row::id).toList());
            result.add("selected:"+selected);
            if(tab==0)result.addAll(offers().stream().limit(offerSlots()).map(o->"offer:"+o.id()).toList());
        }else{
            List<String> ids=tab==2?lots().stream().map(o->Long.toString(o.id())).toList():mail().stream().map(MarketView.Row::id).toList();
            int start=Math.min(tablePage*tableRows(),ids.size());result.addAll(ids.subList(start,Math.min(ids.size(),start+tableRows())));
        }
        return List.copyOf(result);
    }
    public void accept(MarketView incoming,UUID token){
        requests.accept(token);
        if(incoming.revision()<view.revision()){updateActions();return;}
        view=incoming;
        if(incoming.message()!=null&&!incoming.message().isBlank())message(incoming.message());
        if(client!=null){
            if(!keys.equals(structure()))init();else updateActions();
        }
    }
    private void message(String text){notice=text;noticeUntil=ticks+200;}
    private void poll(boolean reconcile){
        UUID token=UUID.randomUUID();
        if(GuildMarketClient.send(new Request("refresh","",0,0,0,view.revision(),token)))requests.beginRead(token,ticks,reconcile);
    }
    void submit(Trade trade){
        if(busy())return;UUID token=UUID.randomUUID();
        if(!GuildMarketClient.send(new Request(trade.action(),trade.item(),trade.count(),trade.unitPrice(),trade.id(),trade.revision(),token))){message("Нет связи с биржей. Сделка не отправлена.");return;}
        requests.beginWrite(token,ticks);message("Выполняется сделка…");updateActions();
    }
    private void confirm(Trade trade){if(!busy())client.setScreen(new ConfirmTradeScreen(this,trade));}
    private void buy(String id){var o=offer(id);if(o!=null&&!busy())client.setScreen(new PurchaseScreen(this,o.id()));}
    private void sell(){var g=selectedRow();int n=count();if(n==0)return;
        confirm(new Trade("sell",g.id(),n,g.vendorPrice(),0,view.revision(),"Продать сейчас?",List.of(g.name()+" × "+n,"Вы получите: "+money(g.vendorPrice()*n),"Предметы уйдут из основного инвентаря."),List.of("Цена скупки: "+money(g.vendorPrice())+" / шт.","Мгновенный сбыт дешевле продажи через лот.")));
    }
    private void cancel(String id){var o=lots().stream().filter(v->Long.toString(v.id()).equals(id)).findFirst().orElse(null);if(o==null)return;
        confirm(new Trade("cancel",o.item(),0,0,o.id(),view.revision(),"Снять с продажи?",List.of(row(o.item()).name()+" × "+o.count(),"Остаток вернётся во вкладку «Почта».","Комиссия размещения не возвращается.")));
    }
    private void collect(String id){int n=Math.min(64,row(id).mail());if(n>0)submit(new Trade("claim_item",id,n,0,0,view.revision(),"",List.of()));}
    private void changeTab(int next){tab=next;page=tablePage=0;query=tableQuery="";filter=Filter.ALL;sort=Sort.CATALOG;if(search!=null)search.setText("");if(tableSearch!=null)tableSearch.setText("");tableSearch=null;init();}
    void applyCatalogue(Filter f,Sort s){filter=f;sort=s;page=0;init();}
    Filter catalogueFilter(){return filter;}Sort catalogueSort(){return sort;}
    void openMailListing(String id){if(!busy()&&row(id).mail()>0)client.setScreen(new ListingScreen(this,row(id),Math.min(64,row(id).mail()),true));}
    void openListing(){if(!busy()&&!catalogue().isEmpty())client.setScreen(new ListingScreen(this,selectedRow(),count()>0?count():1));}
    private ButtonWidget button(int bx,int by,int bw,int bh,String label,boolean accent,Runnable action){return addDrawableChild(new FlatButton(bx,by,bw,bh,label,accent,action));}
    private TextFieldWidget field(TextFieldWidget old,int fx,int fy,int fw,String label,String value,int kind){
        TextFieldWidget f=old;if(f==null){f=new TextFieldWidget(textRenderer,fx,fy,fw,18,Text.literal(label));f.setMaxLength(kind==2?2:64);if(kind==2)f.setTextPredicate(s->s.matches("[0-9]*"));f.setPlaceholder(Text.literal(label));f.setText(value);
            f.setChangedListener(s->{if(kind==0){query=s;page=0;rebuild=true;}else if(kind==1){tableQuery=s;tablePage=0;rebuild=true;}else amountText=s;updateActions();});}
        f.setPosition(fx,fy);f.setWidth(fw);addDrawableChild(f);return f;
    }
    @Override protected void init(){
        var focus=getFocused();clearChildren();setFocused(null);tips.clear();nav.clear();buyButtons.clear();rowActions.clear();relistButtons.clear();sellButton=listButton=maxButton=claimAll=favoriteButton=null;
        layout=Layout.of(width,height);x=layout.x();y=layout.y();w=layout.w();h=layout.h();left=layout.left();bodyY=layout.bodyY();bodyH=layout.bodyH();rx=layout.rightX();rw=layout.rightW();
        int nw=(w-25)/4;String[] labels={"Купить","Продать","Мои лоты","Почта"};
        for(int i=0;i<4;i++){int index=i;nav.add(button(x+7+i*(nw+4),y+28,nw,20,labels[i],tab==i,()->changeTab(index)));}
        if(tab<2){initCatalogue();if(!catalogue().isEmpty())initTrade();}else initTable();
        button(x+8,y+h-23,63,18,"История",false,()->client.setScreen(new HistoryScreen(this)));
        button(x+75,y+h-23,73,18,"Контракты",false,()->client.setScreen(new ContractsScreen(this)));
        var bank=button(x+213,y+h-23,50,18,"Кредит",false,()->client.setScreen(new BankScreen(this)));tip(bank,"Занять у гильдии: срок 24–336 ч, шаг 24 ч, ставка 2% за каждые 24 ч. Кредит нужен не каждый день — вкладка не появляется постоянно.");
        var deeds=button(x+267,y+h-23,44,18,"Дело",false,()->client.setScreen(new DeedsScreen(this)));tip(deeds,"«Дело жизни»: восемь глав пути к званию «Фактор гильдий». Прогресс виден, ничего не прячется.");
        var update=button(x+152,y+h-23,30,18,"Обн",false,()->poll(requests.busy()));tip(update,"Обновить данные. Это не повторяет сделку.");
        var help=button(x+186,y+h-23,23,18,"?",false,()->client.setScreen(new MarketInfoScreen(this,true)));tip(help,"Как устроена торговля");
        var close=button(x+w-76,y+h-23,68,18,"Закрыть",false,this::close);tip(close,"Мир не на паузе. Закрытие окна не отменяет уже отправленную сделку.");
        if(focus!=null&&children().contains(focus))setFocused(focus);
        keys=structure();rebuild=false;updateActions();
    }
    private void initCatalogue(){
        search=field(search,x+7,bodyY+3,left-30,"Поиск…",query,0);
        var settings=button(x+left-20,bodyY+3,25,18,"≡",filter!=Filter.ALL||sort!=Sort.CATALOG,()->client.setScreen(new CatalogueSettingsScreen(this)));tip(settings,"Категории и сортировка");
        filtered=catalogue();page=Math.clamp(page,0,pages(filtered.size(),layout.rows())-1);
        if(!filtered.isEmpty()&&filtered.stream().noneMatch(g->g.id().equals(selected)))selected=filtered.getFirst().id();
        for(int i=page*layout.rows();i<Math.min(filtered.size(),(page+1)*layout.rows());i++){
            String id=filtered.get(i).id();int by=bodyY+27+(i-page*layout.rows())*26;
            var b=addDrawableChild(new FlatButton(x+7,by,left-2,25,row(id).name(),id.equals(selected),()->{selected=id;init();}){
                @Override protected void renderWidget(DrawContext c,int mx,int my,float delta){var g=row(id);c.fill(getX(),getY(),getX()+getWidth(),getY()+25,id.equals(selected)?0xff29443e:isHovered()?0xff253638:PANEL);if(id.equals(selected))c.fill(getX(),getY(),getX()+2,getY()+25,GREEN);icon(c,id,getX()+4,getY()+4);text(c,g.name(),getX()+24,getY()+3,id.equals(selected)?GREEN:WHITE,getWidth()-27);if(tab==1)text(c,"С собой: "+g.held(),getX()+24,getY()+15,MUTED,getWidth()-27);else {
                    String trend=PriceTrend.label(g.price(),g.history());int tw=Math.min(textRenderer.getWidth(trend),getWidth()-30);int tx=getX()+getWidth()-tw-3;
                    text(c,String.format(Locale.ROOT,"%.2f",g.price()/100.0).replace('.',','),getX()+24,getY()+15,MUTED,Math.max(0,tx-getX()-28));text(c,trend,tx,getY()+15,trendColor(g),tw);
                }}
            });if(tab==1)tip(b,"Обычные предметы из основного инвентаря"); // Buy rows use ONE manually wrapped tooltip, never a second widget tooltip.
        }
        button(x+7,bodyY+bodyH-19,23,17,"‹",false,()->{page=Math.floorMod(page-1,pages(catalogue().size(),layout.rows()));init();});
        button(x+left-18,bodyY+bodyH-19,23,17,"›",false,()->{page=(page+1)%pages(catalogue().size(),layout.rows());init();});
    }
    private void initTrade(){
        favoriteButton=button(rx+rw-70,bodyY+3,24,17,selectedRow().favorite()?"★":"☆",false,()->submit(new Trade("favorite",selected,selectedRow().favorite()?0:1,0,0,view.revision(),"",List.of())));

        var info=button(rx+rw-42,bodyY+3,40,17,"Цена",false,()->client.setScreen(new MarketInfoScreen(this,false)));tip(info,"График, новости и ограничения рынка");
        if(tab==1){amount=field(amount,rx+67,bodyY+27,36,"1–64",amountText,2);
        maxButton=button(rx+rw-45,bodyY+27,43,18,"Макс",false,()->{int max=maximum();if(max>0)amount.setText(Integer.toString(max));});}
        if(tab==0){offerIds=offers().stream().limit(offerSlots()).map(o->Long.toString(o.id())).toList();for(int i=0;i<offerIds.size();i++){String id=offerIds.get(i);buyButtons.add(button(rx+rw-61,bodyY+52+i*offerStep()+(offerStep()==32?11:14),59,20,"Купить…",true,()->buy(id)));}}
        else {int start=bodyH<155?bodyY+bodyH-48:bodyY+86;sellButton=button(rx,start,rw-2,20,"Продать сейчас…",true,this::sell);listButton=button(rx,start+25,rw-2,20,"Выставить на продажу…",false,this::openListing);}
    }
    private void initTable(){
        tableSearch=field(tableSearch,x+9,bodyY+3,w-116,tab==2?"Поиск своих лотов…":"Поиск в почте…",tableQuery,1);
        int count=tab==2?lots().size():mail().size();tablePage=Math.clamp(tablePage,0,pages(count,tableRows())-1);
        List<String> all=tab==2?lots().stream().map(o->Long.toString(o.id())).toList():mail().stream().map(MarketView.Row::id).toList();
        int start=tablePage*tableRows();tableIds=List.copyOf(all.subList(start,Math.min(all.size(),start+tableRows())));
        for(int i=0;i<tableIds.size();i++){String id=tableIds.get(i);rowActions.add(button(x+w-90,bodyY+29+i*34,79,21,tab==2?"Снять…":"Забрать",tab==3,()->{if(tab==2)cancel(id);else collect(id);}));
            if(tab==3)relistButtons.add(button(x+w-157,bodyY+29+i*34,62,21,"В лот…",false,()->openMailListing(id)));
        }
        if(tab==3)claimAll=button(x+9,bodyY+bodyH-21,113,18,"Забрать всё",true,()->submit(new Trade("claim","",0,0,0,view.revision(),"",List.of())));
        else button(x+9,bodyY+bodyH-21,113,18,"Продать предмет…",false,()->changeTab(1));
        button(x+w-92,bodyY+bodyH-21,24,18,"‹",false,()->{tablePage=Math.floorMod(tablePage-1,pages(tab==2?lots().size():mail().size(),tableRows()));init();});
        button(x+w-35,bodyY+bodyH-21,24,18,"›",false,()->{tablePage=(tablePage+1)%pages(tab==2?lots().size():mail().size(),tableRows());init();});
    }
    private String optLock(MarketView.Listing o){if(o==null||!o.status().equals("opt"))return "";var g=row(o.item());int pts=view.reputation().getOrDefault(g.sector(),0);return Reputation.tierOf(pts)>=1?"":"Оптовый лот: нужна репутация «Знакомый» (20 очков) в гильдии «"+MarketEngine.sectorName(g.sector())+"»";}
    private int maximum(){if(tab==1)return Math.min(64,Math.min(selectedRow().held(),selectedRow().vendorCapacity()));var best=offers().stream().filter(o->optLock(o).isEmpty()).findFirst().orElse(null);return best==null?0:(int)Math.min(64,Math.min(best.count(),view.cash()/best.unitPrice()));}
    private void tip(ButtonWidget b,String value){if(!Objects.equals(tips.get(b),value)){tips.put(b,value);b.setTooltip(Tooltip.of(Text.literal(value)));}}
    private void enabled(ButtonWidget b,String reason,String normal){if(b==null)return;b.active=reason.isEmpty();tip(b,reason.isEmpty()?normal:reason);}
    private String reason(){return view.locked()?"Торговля заблокирована; см. сообщение и latest.log":requests.busy()?"Ожидается подтверждение сделки":count()==0?"Введите количество от 1 до 64":"";}
    private void updateActions(){
        if(nav.isEmpty())return;String mailLabel=mailCount()>0?"Почта •":"Почта";if(!nav.get(3).getMessage().getString().equals(mailLabel))nav.get(3).setMessage(Text.literal(mailLabel));
        boolean none=tab<2&&catalogue().isEmpty();String reason=reason();if(none&&reason.isEmpty())reason="Нет подходящих товаров";
        var g=selectedRow();int n=count();
        for(int i=0;i<buyButtons.size();i++){var o=offer(offerIds.get(i));String lock=o==null?"":optLock(o);String why=busy()?"Ожидается ответ или торговля заблокирована":o==null?"Предложение закончилось":!lock.isEmpty()?lock:view.cash()<o.unitPrice()?"Не хватает денег даже на 1 шт.":"";enabled(buyButtons.get(i),why,o==null?"":(o.status().equals("opt")?"Оптовый лот со скидкой. ":"")+"Выбрать количество. Продавец: "+o.seller());}
        enabled(sellButton,!reason.isEmpty()?reason:g.held()<n?"Не хватает обычных предметов":g.vendorCapacity()<n?"Торговец исчерпал бюджет, часовой лимит или место на складе":"","Быстро, но дешевле рыночной цены. Расчёт — перед подтверждением.");
        enabled(listButton,!reason.isEmpty()?reason:g.held()<1?"Нет обычных предметов":view.orders().size()>=view.maxOrders()?"Достигнут лимит лотов":"","Вы назначите цену, но придётся дождаться покупателя.");
        if(favoriteButton!=null){favoriteButton.active=!busy()&&!none;String symbol=g.favorite()?"★":"☆";if(!favoriteButton.getMessage().getString().equals(symbol))favoriteButton.setMessage(Text.literal(symbol));tip(favoriteButton,g.favorite()?"Убрать из избранного. Фильтр — в ≡.":"Добавить в избранное. Фильтр — в ≡.");}
        for(var b:relistButtons)enabled(b,busy()?reason():view.orders().size()>=view.maxOrders()?"Достигнут лимит лотов":"","Выставить до 64 предметов прямо из почты. Новая комиссия оплачивается как обычно.");
        if(maxButton!=null)maxButton.active=!busy()&&!none&&maximum()>0;
        for(int i=0;i<rowActions.size();i++){var b=rowActions.get(i);enabled(b,busy()?reason():"",tab==2?"Остаток вернётся в почту. Комиссия не возвращается.":"Получить до 64 предметов этого вида; непоместившийся остаток останется в почте.");if(tab==3){String label="Забрать "+Math.min(64,row(tableIds.get(i)).mail());if(!b.getMessage().getString().equals(label))b.setMessage(Text.literal(label));}}
        if(claimAll!=null)enabled(claimAll,busy()?reason():mailCount()==0?"Почта пуста":"","Получить всё, что помещается в основной инвентарь.");
    }
    @Override public void tick(){super.tick();ticks++;if(rebuild)init();updateActions();if(requests.writeTimedOut(ticks)){message("Проверяю результат без повтора сделки…");poll(true);}else if(!busy()&&ticks%60==0&&requests.readDue(ticks))poll(false);}
    @Override public void renderBackground(DrawContext c,int mx,int my,float delta){}
    @Override public boolean shouldPause(){return false;}
    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical){if(vertical==0)return false;if(tab<2&&mx>=x&&mx<=x+left+8&&my>=bodyY+24&&my<=bodyY+bodyH){page=Math.floorMod(page+(vertical<0?1:-1),pages(catalogue().size(),layout.rows()));init();return true;}if(tab>=2&&my>=bodyY&&my<=bodyY+bodyH){tablePage=Math.floorMod(tablePage+(vertical<0?1:-1),pages(tab==2?lots().size():mail().size(),tableRows()));init();return true;}return super.mouseScrolled(mx,my,horizontal,vertical);}
    @Override public void render(DrawContext c,int mx,int my,float delta){
        c.fill(0,0,width,height,0xaa080e10);c.fill(x,y,x+w,y+h,BG);c.fill(x,y,x+w,y+1,LINE);c.fill(x,y+h-1,x+w,y+h,LINE);c.fill(x,y,x+1,y+h,LINE);c.fill(x+w-1,y,x+w,y+h,LINE);c.fill(x,y,x+w,y+2,GREEN);
        text(c,"Биржа",x+9,y+11,GREEN);String cash=money(view.cash());text(c,cash,x+w-10-textRenderer.getWidth(cash),y+11,GOLD);
        if(tab<2){
            c.fill(x+5,bodyY,x+left+7,bodyY+bodyH,PANEL);c.fill(rx-5,bodyY,x+w-5,bodyY+bodyH,PANEL);
            var current=catalogue();String p=(page+1)+" / "+pages(current.size(),layout.rows());text(c,p,x+left/2-textRenderer.getWidth(p)/2,bodyY+bodyH-14,MUTED);
            if(current.isEmpty()){text(c,tab==1?"Нет предметов":"Ничего не найдено",x+10,bodyY+34,MUTED,left-8);wrapped(c,tab==1?"Для продажи нужны обычные товары из каталога в основном инвентаре.":"Измените поиск или фильтр.",rx,bodyY+12,rw,MUTED);}
            else renderTrade(c);
        }else {c.fill(x+5,bodyY,x+w-5,bodyY+bodyH,PANEL);renderTable(c);}
        String ticker=!view.eventNews().isEmpty()?view.eventNews():view.headline();
        boolean idle=!view.locked()&&!requests.busy()&&ticks>=noticeUntil;
        String status=!idle?(view.locked()?"Торговля заблокирована. "+notice:requests.busy()?"Выполняется сделка…":notice):!ticker.isEmpty()?ticker:tab==3?"Покупки и возвраты. Остаток не пропадёт.":tab==2?"Наведите на лот: условия продажи и срок.":"Мир не на паузе. Все операции — в истории.";
        text(c,status,x+8,y+h-37,view.locked()?RED:idle&&!view.eventNews().isEmpty()?GOLD:MUTED,w-16);super.render(c,mx,my,delta);
        if(tab<2&&!catalogue().isEmpty()&&mx>=rx&&mx<rx+rw&&my>=bodyY+25&&my<bodyY+48)tooltip(c,PriceTrend.tooltip(selectedRow().price(),selectedRow().history())+stockLine(selectedRow()),mx,my);
        if(tab==0&&mx>=x+7&&mx<x+left+5){for(int i=page*layout.rows();i<Math.min(filtered.size(),(page+1)*layout.rows());i++){int by=bodyY+27+(i-page*layout.rows())*26;if(my>=by&&my<by+25){var g=row(filtered.get(i).id());tooltip(c,g.name()+"\n"+PriceTrend.tooltip(g.price(),g.history())+stockLine(g),mx,my);}}}
        if(tab==2&&mx>=x+9&&mx<x+w-92){for(int i=0;i<tableIds.size();i++){int by=bodyY+27+i*34;if(my>=by&&my<by+31){String id=tableIds.get(i);var o=lots().stream().filter(v->Long.toString(v.id()).equals(id)).findFirst().orElse(null);if(o!=null)tooltip(c,row(o.item()).name()+" · "+o.count()+" шт. × "+money(o.unitPrice())+"\nДо возврата: ~"+HistoryUi.duration(Math.max(0,o.expires()-view.hour()),view.ticksPerHour())+"\n"+o.status(),mx,my);}}}
        if(mx>=x&&mx<=x+w&&my>=y+h-40&&my<=y+h-25)tooltip(c,status,mx,my);
    }
    private void renderTrade(DrawContext c){
        var g=selectedRow();text(c,g.name(),rx,bodyY+7,WHITE,rw-75);if(tab==1)text(c,"Количество",rx,bodyY+32,MUTED,65);else text(c,PriceTrend.label(g.price(),g.history())+" за час",rx,bodyY+32,trendColor(g),rw);
        if(tab==0){if(offerIds.isEmpty())wrapped(c,view.npcListings()?"Пока нет предложений. Загляните позже.":"NPC-продавцы отключены в настройках.",rx,bodyY+61,rw,MUTED);
            for(int i=0;i<offerIds.size();i++){var o=offer(offerIds.get(i));if(o==null)continue;boolean opt=o.status().equals("opt");String lock=optLock(o);int sy=bodyY+52+i*offerStep();c.fill(rx,sy,rx+rw-2,sy+offerStep()-2,opt?0xff2b3320:0xff1e2d2f);text(c,money(o.unitPrice())+" / шт. · есть "+o.count()+(opt?"  ОПТ":""),rx+4,sy+3,opt?GOLD:WHITE,rw-10);text(c,!lock.isEmpty()?"Нужна репутация «Знакомый»":"Выбрать кол-во →",rx+4,sy+21,!lock.isEmpty()?RED:MUTED,rw-71);}
            if(bodyH>190)text(c,"Покупки попадут в «Почту».",rx,bodyY+bodyH-19,MUTED,rw);
        }else {text(c,"С собой: "+g.held()+" · лимит: "+g.vendorCapacity(),rx,bodyY+54,MUTED,rw);int start=bodyH<155?bodyY+bodyH-48:bodyY+86;if(bodyH>=155)text(c,count()>0?"Сейчас получите: "+money(g.vendorPrice()*count()):"Введите количество",rx,bodyY+70,GREEN,rw);if(bodyH>190){text(c,"Сразу — дешевле. Лотом — по своей цене,",rx,start+56,MUTED,rw);text(c,"но без гарантии продажи.",rx,start+69,MUTED,rw);}}
    }
    private void renderTable(DrawContext c){
        text(c,tab==2?view.orders().size()+" / "+view.maxOrders():mailCount()+" шт.",x+w-100,bodyY+8,GOLD,90);
        if(tableIds.isEmpty())wrapped(c,tab==2?"Здесь будут товары, которые вы выставили на продажу.":"Почта пуста. Здесь появятся покупки и возвраты непроданных товаров.",x+12,bodyY+36,w-24,MUTED);
        for(int i=0;i<tableIds.size();i++){String id=tableIds.get(i);int by=bodyY+27+i*34;String item,description;
            if(tab==2){var o=lots().stream().filter(v->Long.toString(v.id()).equals(id)).findFirst().orElse(null);if(o==null)continue;item=o.item();description=o.count()+" × "+money(o.unitPrice())+" · "+(o.status().isEmpty()?"Ожидает спроса":o.status().split("\n",2)[0]);}
            else {item=id;description="В почте: "+row(id).mail()+" шт.";}
            icon(c,item,x+11,by+6);text(c,row(item).name(),x+33,by+2,WHITE,w-(tab==3?195:129));text(c,description,x+33,by+16,MUTED,w-(tab==3?195:129));c.fill(x+9,by+31,x+w-9,by+32,LINE);
        }
        int total=tab==2?lots().size():mail().size();String p=(tablePage+1)+"/"+pages(total,tableRows());text(c,p,x+w-63,bodyY+bodyH-15,MUTED,27);
    }
    private void tooltip(DrawContext c,String value,int mx,int my){c.drawOrderedTooltip(textRenderer,textRenderer.wrapLines(Text.literal(value),Math.min(300,width-24)),mx,my);}
    private static String stockLine(MarketView.Row g){return g.stockStatus().isEmpty()?"":"\nЗапасы гильдий: "+g.stockStatus()+" (≈ "+g.stock()+" шт., норма "+g.stockTarget()+").";}    
    private int trendColor(MarketView.Row g){int dir=PriceTrend.direction(g.price(),g.history());return dir>0?GREEN:dir<0?RED:MUTED;}
    static String money(long n){return MarketEngine.money(n);}
    private void icon(DrawContext c,String item,int ix,int iy){c.drawItem(new ItemStack(Registries.ITEM.get(Identifier.of(item))),ix,iy);}
    private void text(DrawContext c,String s,int tx,int ty,int color){c.drawText(textRenderer,s,tx,ty,color,false);}
    private void text(DrawContext c,String s,int tx,int ty,int color,int max){text(c,textRenderer.trimToWidth(s,Math.max(0,max)),tx,ty,color);}
    private void wrapped(DrawContext c,String s,int tx,int ty,int max,int color){for(var line:textRenderer.wrapLines(Text.literal(s),max)){c.drawText(textRenderer,line,tx,ty,color,false);ty+=12;}}
}
