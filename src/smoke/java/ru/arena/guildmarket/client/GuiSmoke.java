package ru.arena.guildmarket.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.*;
import net.minecraft.client.util.ScreenshotRecorder;
import org.lwjgl.glfw.GLFW;
import ru.arena.guildmarket.economy.*;
import ru.arena.guildmarket.network.MarketPackets;
import java.nio.file.*;
import java.util.*;

/** Development-only fixture. Uses actual Minecraft widgets/rendering, NOT an integrated game world. */
public final class GuiSmoke implements ClientModInitializer {
    private int ticks,wait,phase=-1;
    private MarketScreen market;
    private MarketView view;
    private boolean finished;
    @Override public void onInitializeClient(){
        if(Boolean.getBoolean("guildmarket.worldSmoke")){new WorldSmoke().onInitializeClient();return;}
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            if(finished)return;
            try{
                ticks++;
                if(phase==-1){
                    if(ticks<100||client.getOverlay()!=null)return;
                    GLFW.glfwSetCursorPos(client.getWindow().getHandle(),0,0);view=fixture();client.options.getGuiScale().setValue(2);client.onResolutionChanged();
                    market=new MarketScreen(view);client.setScreen(market);phase=0;wait=0;return;
                }
                if(phase==29||phase==30){
                    var l=MarketUiModel.Layout.of(client.getWindow().getScaledWidth(),client.getWindow().getScaledHeight());
                    var xf=net.minecraft.client.Mouse.class.getDeclaredField("x");var yf=net.minecraft.client.Mouse.class.getDeclaredField("y");xf.setAccessible(true);yf.setAccessible(true);
                    xf.setDouble(client.mouse,(l.x()+40)*(double)client.getWindow().getWidth()/client.getWindow().getScaledWidth());
                    yf.setDouble(client.mouse,(l.bodyY()+36)*(double)client.getWindow().getHeight()/client.getWindow().getScaledHeight());
                }
                if(++wait<18)return;wait=0;
                switch(phase++){
                    case 0->{shot(client,"01-buy-640");press(client,"Купить…");}
                    case 1->{shot(client,"02-buy-quantity-640");
                        var quantity=field(client,"Количество");quantity.setText("16");quantity.setCursor(1,false);client.currentScreen.setFocused(quantity);market.accept(view,MarketPackets.UNSOLICITED);if(field(client,"Количество")!=quantity||quantity.getCursor()!=1)throw new AssertionError("quantity input lost on read");
                        press(client,"Далее…");}
                    case 2->{shot(client,"02b-buy-confirm-640");client.currentScreen.close();client.currentScreen.close();press(client,"Продать");}
                    case 3->{shot(client,"03-sell-640");press(client,"Выставить на продажу…");}
                    case 4->{
                        field(client,"Количество").setText("16");var price=field(client,"Цена за одну");price.setText("12.50");client.currentScreen.setFocused(price);price.setCursor(2,false);
                        market.accept(view,MarketPackets.UNSOLICITED);
                        if(field(client,"Цена за одну")!=price||price.getCursor()!=2||!price.isFocused())throw new AssertionError("refresh lost form input");
                    }
                    case 5->{shot(client,"04-listing-640");press(client,"Далее…");}
                    case 6->{shot(client,"05-listing-confirm-640");client.currentScreen.close();client.currentScreen.close();press(client,"Мои лоты");}
                    case 7->{shot(client,"06-lots-640");press(client,"Почта •");}
                    case 8->{
                        shot(client,"07-mail-640");
                        var before=findButton(client,"Забрать 16");
                        var requestsField=MarketScreen.class.getDeclaredField("requests");requestsField.setAccessible(true);var requests=(UiRequests)requestsField.get(market);
                        for(int i=0;i<100;i++){var token=UUID.randomUUID();requests.beginRead(token,i,false);market.accept(view,token);if(findButton(client,"Забрать 16")!=before||!before.active)throw new AssertionError("poll blink/rebuilt a button");}
                        press(client,"История");
                    }
                    case 9->{shot(client,"08-history-640");press(client,"Все");}
                    case 10->{shot(client,"09-history-sales-640");client.currentScreen.close();client.options.getGuiScale().setValue(3);GLFW.glfwSetWindowSize(client.getWindow().getHandle(),960,720);client.onResolutionChanged();}
                    case 11->{if(client.getWindow().getScaledWidth()!=320||client.getWindow().getScaledHeight()!=240)throw new AssertionError("expected 320x240");shot(client,"10-mail-320");press(client,"Купить");}
                    case 12->{long buttons=client.currentScreen.children().stream().filter(e->e instanceof ButtonWidget b&&b.getMessage().getString().equals("Купить…")).count();if(buttons!=2)throw new AssertionError("both offers must fit at 320x240");shot(client,"11-buy-320");press(client,"Купить…");}
                    case 13->{shot(client,"12-buy-quantity-320");press(client,"Макс.");if(!field(client,"Количество").getText().equals("32"))throw new AssertionError("max must use this offer");press(client,"Далее…");}
                    case 14->{shot(client,"12b-buy-confirm-320");client.currentScreen.close();client.currentScreen.close();press(client,"Продать");press(client,"Выставить на продажу…");}
                    case 15->{shot(client,"13-listing-320");press(client,"Далее…");}
                    case 16->{shot(client,"14-listing-confirm-320");client.currentScreen.close();client.currentScreen.close();press(client,"История");}
                    case 17->{shot(client,"15-history-320");client.currentScreen.close();press(client,"Купить");field(client,"Поиск…").setText("нет такого товара");}
                    case 18->{
                        shot(client,"16-empty-320");
                        boolean enabled=client.currentScreen.children().stream().anyMatch(e->e instanceof ButtonWidget b&&b.getMessage().getString().equals("Купить…")&&b.active);
                        if(enabled)throw new AssertionError("empty search allowed buy");
                        field(client,"Поиск…").setText("");market.applyCatalogue(MarketUiModel.Filter.FAVORITES,MarketUiModel.Sort.CATALOG);
                    }
                    case 19->{shot(client,"17-favorites-320");if(MarketUiModel.filter(market.data().goods(),"",MarketUiModel.Filter.FAVORITES,MarketUiModel.Sort.CATALOG).size()!=2)throw new AssertionError("favorite fixture mismatch");press(client,"Почта •");press(client,"В лот…");}
                    case 20->{if(!field(client,"Количество").getText().equals("14"))throw new AssertionError("mail listing used inventory quantity instead of mail");shot(client,"18-mail-relist-320");press(client,"Далее…");}
                    case 21->{shot(client,"19-mail-relist-confirm-320");var f=ConfirmTradeScreen.class.getDeclaredField("trade");f.setAccessible(true);if(!((MarketScreen.Trade)f.get(client.currentScreen)).action().equals("relist"))throw new AssertionError("wrong mail action");client.currentScreen.close();client.currentScreen.close();press(client,"Мои лоты");var l=MarketUiModel.Layout.of(320,240);GLFW.glfwSetCursorPos(client.getWindow().getHandle(),(l.x()+40)*3,(l.bodyY()+32)*3);}
                    case 22->{shot(client,"20-order-diagnostics-320");GLFW.glfwSetCursorPos(client.getWindow().getHandle(),0,0);press(client,"Контракты");}
                    case 23->{shot(client,"21-contracts-320");press(client,"Принять…");}
                    case 24->{shot(client,"22-contract-accept-320");client.currentScreen.close();press(client,"Мои");}
                    case 25->{shot(client,"23-contract-active-320");press(client,"Сдать до 64…");}
                    case 26->{shot(client,"24-contract-delivery-320");client.currentScreen.close();press(client,"Прекратить…");}
                    case 27->{shot(client,"25-contract-abandon-320");client.currentScreen.close();client.currentScreen.close();press(client,"Купить");press(client,"Цена");}
                    case 28->{shot(client,"26-price-trend-320");client.currentScreen.close();var l=MarketUiModel.Layout.of(320,240);GLFW.glfwSetCursorPos(client.getWindow().getHandle(),(l.x()+40)*3,(l.bodyY()+36)*3);}
                    case 29->{shot(client,"27-price-tooltip-320");if(findButton(client,"Пшеница").getTooltip()!=null)throw new AssertionError("catalogue has duplicate widget tooltip");client.options.getGuiScale().setValue(2);GLFW.glfwSetWindowSize(client.getWindow().getHandle(),1280,720);client.onResolutionChanged();var l=MarketUiModel.Layout.of(640,360);GLFW.glfwSetCursorPos(client.getWindow().getHandle(),(l.x()+40)*2,(l.bodyY()+36)*2);}
                    case 30->{shot(client,"28-price-tooltip-640");GLFW.glfwSetCursorPos(client.getWindow().getHandle(),0,0);press(client,"Цена");}
                    case 31->{shot(client,"29-price-stock-640");finish(client,"PASS: 31 actual-render snapshots; long-term event news replaces the session headline in the price window; guild warehouse stock block (deficit/normal/surplus gauge, reservation note) at 640x360 and 320x240; hover tooltip regression at both sizes, no duplicate widget tooltip; contracts board/active/accept/deliver/abandon, purchase per-offer max32 and input stability, hourly price trend; regression at 640x360/320x240; mail relist uses mailbox quantity and relist action; favorites filter; order diagnostics; four task tabs/history/confirmations; stable button identity across 100 read replies; form cursor retained. Fixture only; integrated-world test is separate.");
                    }
                }
            }catch(Throwable ex){ex.printStackTrace();finish(client,"FAIL: "+ex);}
        });
    }
    private void finish(MinecraftClient c,String result){
        finished=true;try{Path p=c.runDirectory.toPath().resolve("ui-smoke");Files.createDirectories(p);Files.writeString(p.resolve("result.txt"),result);}catch(Exception ex){ex.printStackTrace();}c.scheduleStop();
    }
    private void shot(MinecraftClient c,String name)throws Exception{
        Path p=c.runDirectory.toPath().resolve("ui-smoke");Files.createDirectories(p);
        try(var image=ScreenshotRecorder.takeScreenshot(c.getFramebuffer())){image.writeTo(p.resolve(name+".png"));}
    }
    private TextFieldWidget field(MinecraftClient c,String label){
        return c.currentScreen.children().stream().filter(e->e instanceof TextFieldWidget f&&f.getMessage().getString().contains(label)).map(e->(TextFieldWidget)e).findFirst().orElseThrow(()->new AssertionError("field not found: "+label));
    }
    private ButtonWidget findButton(MinecraftClient c,String label){
        return c.currentScreen.children().stream().filter(e->e instanceof ButtonWidget button&&button.getMessage().getString().equals(label)).map(e->(ButtonWidget)e).findFirst().orElseThrow(()->new AssertionError("button not found: "+label));
    }
    private void press(MinecraftClient c,String label){
        var b=findButton(c,label);if(!b.active)throw new AssertionError("button disabled: "+label);b.onPress();
    }
    private MarketView fixture(){
        var config=new MarketConfig();var rows=new ArrayList<MarketView.Row>();var offers=new ArrayList<MarketView.Listing>();var orders=new ArrayList<MarketView.Listing>();long id=1;
        for(var g:config.goods){
            List<Long> history=new ArrayList<>();for(int i=0;i<48;i++)history.add(Math.max(1,Math.round(g.basePrice()*(1+.12*Math.sin(i*.19)))));
            int target=g.liquidity()*24,cap=g.liquidity()*72;
            int stock=g.id().endsWith("wheat")?target*2:g.id().endsWith("diamond")?20:g.id().endsWith("carrot")?400:target;
            int reserved=g.id().endsWith("carrot")?160:0;
            String status=stock<target*.6?"Дефицит":stock>target*1.6?"Избыток":"Нормальные запасы";
            String note=status.equals("Дефицит")?"Расход обгоняет поставки: гильдии охотнее скупают товар, спрос NPC выше.":status.equals("Избыток")?"Склады заполнены: скупка дешевле, спрос NPC ниже; расход постепенно вернёт спрос.":"Поставки и расход уравновешены около нормы.";
            if(reserved>0)note+=" Под принятые контракты зарезервировано "+reserved+" шт.";
            rows.add(new MarketView.Row(g.id(),g.name(),g.sector(),g.basePrice(),g.basePrice()*20,Math.round(g.basePrice()*.7),g.liquidity()*3,1500000,64,g.id().endsWith("diamond")?16:g.id().endsWith("carrot")?14:0,8,List.copyOf(history),g.id().endsWith("wheat")||g.id().endsWith("carrot"),stock,target,cap,reserved,status,note));
            offers.add(new MarketView.Listing(id++,g.id(),"Северный караван [NPC]",32,Math.round(g.basePrice()*1.05),52));
            offers.add(new MarketView.Listing(id++,g.id(),"Вольные старатели [NPC]",16,Math.round(g.basePrice()*1.12),55));
            if(orders.size()<8)orders.add(new MarketView.Listing(id++,g.id(),"Ваш лот",24,g.basePrice(),90,"Цена зависит от спроса\nТекущая цена входит в случайный диапазон спроса. Покупка не гарантирована. Это не прогноз срока продажи."));
        }
        return new MarketView(42,48,500000,"Рост спроса: Строительство · до Ч56","",false,true,true,.02,.05,1200,600,750000,16,72,rows,offers,orders,
            List.of("Ч48 · NPC купил 16 Пшеница из #24: +18.24 кр. после налога", "Ч48 · Почта: получено 4 шт. · Алмаз × 4", "Ч47 · Куплено 4 Алмаз за 680.00 кр. Заберите почту.", "Ч46 · Лот #24 снят: остаток в почте.", "Ч45 · Гильдия: −12 Морковь, +8.64 кр.", "Ч44 · Лот #24: 16 Пшеница; комиссия 0.38 кр.","Ч0 · Открыт счёт: 500.00 кр."),List.of(new MarketView.ContractRow(900,"minecraft:wheat","farm",192,0,138,72,false,false),new MarketView.ContractRow(901,"minecraft:carrot","farm",192,32,115,88,true,true)),true,72,40,true,true,"Идёт строительство поселения: стройматериалы в дефиците, контракты закрывают потребности.");
    }
}
