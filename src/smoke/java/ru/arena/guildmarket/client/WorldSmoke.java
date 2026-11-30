package ru.arena.guildmarket.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.item.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.*;
import net.minecraft.world.gen.*;
import net.minecraft.world.level.LevelInfo;
import ru.arena.guildmarket.*;
import ru.arena.guildmarket.economy.*;
import ru.arena.guildmarket.network.MarketPackets.Request;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Disposable integrated-world regression. Uses REAL networking, ItemStacks and world save/reload.
 * Fixture seeding/time jumps use server-thread reflection; never loaded in the release mod. */
public final class WorldSmoke implements ClientModInitializer {
    static final String WORLD="GuildMarket-smoke-021", W="minecraft:wheat", C="minecraft:carrot";
    private int ticks,wait,phase=-1;
    private boolean finished;
    private MarketScreen market;
    private long beforeCash,oldRevision,orderId;
    private String expectedAccount,expectedContracts;
    private long contractId,contractPrice;
    private List<String> log=new ArrayList<>();
    private Path evidence(MinecraftClient c)throws Exception{Path p=c.runDirectory.toPath().resolve("world-smoke");Files.createDirectories(p);return p;}
    private GuildMarket mod(){return FabricLoader.getInstance().getEntrypoints("main",net.fabricmc.api.ModInitializer.class).stream().filter(e->e instanceof GuildMarket).map(e->(GuildMarket)e).findFirst().orElseThrow();}
    private MarketEngine engine(){try{var f=GuildMarket.class.getDeclaredField("engine");f.setAccessible(true);return (MarketEngine)f.get(mod());}catch(Exception e){throw new RuntimeException(e);}}
    private <T>T server(MinecraftClient c,BiFunction<MarketEngine,ServerPlayerEntity,T> work)throws Exception{
        var s=c.getServer();var id=c.player.getUuid();var result=new CompletableFuture<T>();s.execute(()->{try{result.complete(work.apply(engine(),s.getPlayerManager().getPlayer(id)));}catch(Throwable t){result.completeExceptionally(t);}});return result.get(15,TimeUnit.SECONDS);
    }
    private void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    private void passed(String message){log.add("PASS: "+message);System.out.println("[WORLD SMOKE] "+message);}
    private void send(String action,String item,int n,long value,long id,long revision){check(GuildMarketClient.send(new Request(action,item,n,value,id,revision,UUID.randomUUID())),"channel unavailable");}
    private void submit(String action,String item,int n,long value,long id){market.submit(new MarketScreen.Trade(action,item,n,value,id,market.data().revision(),"",List.of()));}
    private void refresh(){send("refresh","",0,0,0,market.data().revision());}
    private String chat(MinecraftClient c)throws Exception{var state=c.inGameHud.getChatHud().toChatState();var f=state.getClass().getDeclaredField("messages");f.setAccessible(true);@SuppressWarnings("unchecked")var messages=(List<ChatHudLine>)f.get(state);return String.join("\n",messages.stream().map(m->m.content().getString()).toList());}
    private void shot(MinecraftClient c,String name)throws Exception{try(var image=ScreenshotRecorder.takeScreenshot(c.getFramebuffer())){image.writeTo(evidence(c).resolve(name+".png"));}}
    @Override public void onInitializeClient(){
        ClientTickEvents.END_CLIENT_TICK.register(c->{
            if(finished)return;
            try{
                ticks++;if(ticks>14000)throw new AssertionError("world smoke timeout, phase "+phase);
                if(phase==-1){
                    if(ticks<100||c.getOverlay()!=null)return;
                    check(!Files.exists(c.runDirectory.toPath().resolve("saves").resolve(WORLD)),"disposable world already exists; choose a clean run directory");
                    c.options.getViewDistance().setValue(2);c.options.getSimulationDistance().setValue(5);c.options.getMaxFps().setValue(30);c.options.pauseOnLostFocus=false;c.options.getGuiScale().setValue(2);c.onResolutionChanged();
                    var rules=new GameRules();rules.get(GameRules.SPAWN_CHUNK_RADIUS).set(0,null);
                    var info=new LevelInfo(WORLD,GameMode.SURVIVAL,false,Difficulty.PEACEFUL,false,rules,DataConfiguration.SAFE_MODE);
                    phase=0;wait=0;
                    c.createIntegratedServerLoader().createAndStart(WORLD,info,new GeneratorOptions(12345L,false,false),r->r.get(RegistryKeys.WORLD_PRESET).get(WorldPresets.FLAT).createDimensionsRegistryHolder(),new TitleScreen());return;
                }
                if(phase==0||phase==18||phase==30){if(c.player==null||c.world==null||c.player.age<40)return;}
                if(++wait<35)return;wait=0;
                switch(phase++){
                    case 0->{
                        server(c,(e,p)->{for(var ct:e.state.contracts){check(ct.unitPrice>=Math.round(e.quote(ct.item).price*2),"new contract reward below 200 percent");check(ct.unitPrice<=Math.round(e.quote(ct.item).price*2.5),"new contract reward above 250 percent");}e.config.ticksPerHour=72000;e.config.npcBuyers=false;e.config.orderLifetimeHours=72;p.getInventory().clear();p.getInventory().markDirty();return null;});
                        passed("new-world contract board pays 200-250 percent of reference, within reserved budgets");send("open","",0,0,0,0);
                    }
                    case 1->{check(c.currentScreen instanceof MarketScreen,"market did not open without cheats");market=(MarketScreen)c.currentScreen;var o=market.data().offers().stream().filter(v->v.item().equals(W)).findFirst().orElseThrow();beforeCash=market.data().cash();submit("buy",W,1,o.unitPrice(),o.id());}
                    case 2->{check(!market.busy(),"buy pending");check(market.data().cash()<beforeCash,"buy did not debit");check(market.data().goods().stream().filter(g->g.id().equals(W)).findFirst().orElseThrow().mail()==1,"buy mail missing");passed("B-equivalent network open without cheats, real NPC purchase and debit/mail");
                        server(c,(e,p)->{for(int i=0;i<p.getInventory().main.size();i++)p.getInventory().main.set(i,new ItemStack(Items.COBBLESTONE,64));p.getInventory().markDirty();e.account(p.getUuidAsString()).mailbox.put(W,10);e.account(p.getUuidAsString()).mailbox.put(C,7);e.state.revision++;return null;});refresh();}
                    case 3->{submit("claim_item",W,6,0,0);}
                    case 4->{server(c,(e,p)->{check(e.account(p.getUuidAsString()).mailbox.get(W)==10,"full inventory consumed mail");check(p.getInventory().main.stream().allMatch(s->s.isOf(Items.COBBLESTONE)&&s.getCount()==64),"full inventory changed");p.getInventory().main.set(0,new ItemStack(Items.WHEAT,62));p.getInventory().markDirty();return null;});passed("full REAL survival inventory does not consume mail");refresh();}
                    case 5->{submit("claim_item",W,6,0,0);}
                    case 6->{server(c,(e,p)->{check(e.account(p.getUuidAsString()).mailbox.get(W)==8,"partial claim remainder wrong");check(e.account(p.getUuidAsString()).mailbox.get(C)==7,"claimed other item");check(p.getInventory().main.getFirst().isOf(Items.WHEAT)&&p.getInventory().main.getFirst().getCount()==64,"partial stack wrong");return null;});passed("individual claim inserts only 2 fitting real items, leaves 8 wheat and 7 carrots");beforeCash=market.data().cash();oldRevision=market.data().revision();submit("relist",W,4,120,0);}
                    case 7->{server(c,(e,p)->{check(e.account(p.getUuidAsString()).mailbox.get(W)==4,"relist did not debit mail");check(e.account(p.getUuidAsString()).cash==beforeCash-e.fee(480),"relist fee wrong");check(p.getInventory().main.getFirst().getCount()==64,"relist consumed inventory");check(e.state.orders.size()==1&&e.state.orders.getFirst().count==4,"relist escrow wrong");orderId=e.state.orders.getFirst().id;return null;});passed("direct mail relist creates escrow, normal fee, unchanged real inventory");send("relist",W,4,120,0,oldRevision);}
                    case 8->{server(c,(e,p)->{check(e.state.orders.size()==1&&e.account(p.getUuidAsString()).mailbox.get(W)==4,"stale replay duplicated relist");return null;});passed("real network replay of stale relist rejected");submit("favorite",W,1,0,0);}
                    case 9->{check(market.data().goods().stream().anyMatch(g->g.id().equals(W)&&g.favorite()),"favorite projection missing");passed("favorite saved and projected through real network");
                        c.setScreen(null);server(c,(e,p)->{e.state.orders.getFirst().expires=e.state.hour+1;e.state.tickRemainder=e.config.ticksPerHour-1;return null;});}
                    case 10->{String chat=chat(c);check(chat.contains("срок лотов истёк")&&chat.contains("Пшеница × 4"),"expiry chat missing: "+chat);server(c,(e,p)->{check(e.state.orders.isEmpty()&&e.account(p.getUuidAsString()).mailbox.get(W)==8,"expiry not returned");return null;});passed("expiry returns exact real escrow; chat notification while exchange CLOSED");shot(c,"01-return-closed");
                        server(c,(e,p)->{e.config.npcBuyers=true;e.config.npcListings=false;e.account(p.getUuidAsString()).mailbox.put(W,20);e.state.revision++;return null;});c.setScreen(market);refresh();}
                    case 11->{submit("relist",W,4,1,0);}
                    case 12->{beforeCash=market.data().cash();c.setScreen(null);server(c,(e,p)->{e.state.tickRemainder=e.config.ticksPerHour-1;return null;});}
                    case 13->{String chat=chat(c);check(chat.contains("Биржа: продано Пшеница × 4")&&chat.contains("после налога"),"sale chat missing: "+chat);server(c,(e,p)->{check(e.state.orders.isEmpty(),"cheap lot not sold");check(e.account(p.getUuidAsString()).cash==beforeCash+3,"sale net expected gross4 tax1");return null;});passed("real sale with closed market: chat contains item/count/net after tax");shot(c,"02-sale-closed");
                        server(c,(e,p)->{p.changeGameMode(GameMode.CREATIVE);e.config.npcBuyers=false;return null;});c.setScreen(market);refresh();}
                    case 14->{submit("claim", "",0,0,0);}
                    case 15->{server(c,(e,p)->{check(e.account(p.getUuidAsString()).mailbox.get(W)==16,"creative full inventory destroyed mail");check(e.account(p.getUuidAsString()).mailbox.get(C)==7,"creative full inventory destroyed carrots");p.getInventory().main.set(1,ItemStack.EMPTY);p.getInventory().main.set(2,ItemStack.EMPTY);p.getInventory().markDirty();return null;});passed("full REAL creative inventory preserves claim-all mail");refresh();}
                    case 16->{submit("claim","",0,0,0);}
                    case 17->{server(c,(e,p)->{check(e.account(p.getUuidAsString()).mailbox.isEmpty(),"claim-all did not clear fitting mail");check(p.getInventory().main.stream().filter(s->s.isOf(Items.WHEAT)).mapToInt(ItemStack::getCount).sum()==80,"wheat conservation failed");check(p.getInventory().main.stream().filter(s->s.isOf(Items.CARROT)).mapToInt(ItemStack::getCount).sum()==7,"carrot conservation failed");expectedAccount=MarketStore.GSON.toJson(e.account(p.getUuidAsString()));return null;});passed("creative claim-all inserts real items, exact 80 wheat and 7 carrots total");Files.writeString(evidence(c).resolve("chat-before-reload.txt"),chat(c));Files.writeString(evidence(c).resolve("account-before-reload.json"),expectedAccount);c.world.disconnect();c.disconnect(new TitleScreen());c.createIntegratedServerLoader().start(WORLD,()->{throw new AssertionError("reload cancelled");});}
                    case 18->{server(c,(e,p)->{check(MarketStore.GSON.toJson(e.account(p.getUuidAsString())).equals(expectedAccount),"account changed across save/reload");check(p.getInventory().main.stream().filter(s->s.isOf(Items.WHEAT)).mapToInt(ItemStack::getCount).sum()==80,"inventory not persisted");return null;});check(!chat(c).contains("Биржа: продано")&&!chat(c).contains("срок лотов истёк"),"old notifications replayed");passed("normal disconnect/reopen preserves cash, favorites, history, mail and REAL inventory; notifications not replayed");send("open","",0,0,0,0);}
                    case 19->{check(c.currentScreen instanceof MarketScreen,"market unavailable after reload");shot(c,"03-reloaded-market");Files.writeString(evidence(c).resolve("account-after-reload.json"),server(c,(e,p)->MarketStore.GSON.toJson(e.account(p.getUuidAsString()))));market=(MarketScreen)c.currentScreen;
                        server(c,(e,p)->{check(e.config.goods.size()==120,"expanded catalogue not loaded");for(var g:e.config.goods)check(net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(g.id()))!=Items.AIR,"unknown item "+g.id());p.changeGameMode(GameMode.SURVIVAL);p.getInventory().clear();p.getInventory().main.set(0,new ItemStack(Items.WHEAT,4));var named=new ItemStack(Items.WHEAT,6);named.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Особая пшеница"));p.getInventory().main.set(1,named);p.getInventory().markDirty();e.state.contracts.clear();var ct=new MarketState.Contract();ct.id=e.state.nextId++;ct.item=W;ct.sector="farm";ct.count=10;ct.unitPrice=138;ct.expires=e.state.hour+24;contractId=ct.id;contractPrice=ct.unitPrice;e.state.contracts.add(ct);e.state.contractFunds.put("farm",e.config.contractBudget);e.state.revision++;return null;});passed("120 catalogue IDs resolve to real Minecraft items");refresh();}
                    case 20->{beforeCash=market.data().cash();submit("contract_accept",W,0,contractPrice,contractId);}
                    case 21->{server(c,(e,p)->{var ct=e.contracts().find(contractId);check(ct.owner.equals(p.getUuidAsString()),"owner missing");check(e.account(p.getUuidAsString()).cash==beforeCash,"accept changed cash");check(e.state.contractFunds.get("farm")==e.config.contractBudget-1380,"reservation wrong");return null;});passed("real network contract acceptance reserves full payment without debiting player");oldRevision=market.data().revision();submit("contract_deliver",W,4,contractPrice,contractId);}
                    case 22->{server(c,(e,p)->{check(e.contracts().find(contractId).delivered==4,"partial not saved");check(e.account(p.getUuidAsString()).cash==beforeCash+552,"partial pay wrong");check(p.getInventory().main.get(0).isEmpty(),"ordinary wheat not removed");check(p.getInventory().main.get(1).getCount()==6,"named wheat consumed");return null;});passed("partial contract delivery removes exactly four ordinary REAL items, pays fixed rate immediately; named stack untouched");send("contract_deliver",W,4,contractPrice,contractId,oldRevision);}
                    case 23->{server(c,(e,p)->{check(e.contracts().find(contractId).delivered==4&&e.account(p.getUuidAsString()).cash==beforeCash+552,"stale contract replay paid twice");return null;});passed("stale real-network contract replay cannot duplicate reward");submit("contract_deliver",W,1,contractPrice,contractId);}
                    case 24->{server(c,(e,p)->{check(e.contracts().find(contractId).delivered==4&&e.account(p.getUuidAsString()).cash==beforeCash+552,"named item accepted as ordinary");check(p.getInventory().main.get(1).getCount()==6,"failed delivery consumed items");p.getInventory().main.set(0,new ItemStack(Items.WHEAT,6));p.getInventory().markDirty();return null;});passed("insufficient ordinary inventory rejects delivery without payment or named-item loss");refresh();}
                    case 25->{submit("contract_deliver",W,6,contractPrice,contractId);}
                    case 26->{server(c,(e,p)->{check(e.state.contracts.isEmpty(),"completed contract retained");check(e.account(p.getUuidAsString()).cash==beforeCash+1380,"final reward wrong");check(p.getInventory().main.get(0).isEmpty()&&p.getInventory().main.get(1).getCount()==6,"completion item mismatch");var ct=new MarketState.Contract();ct.id=e.state.nextId++;ct.item=C;ct.sector="farm";ct.count=10;ct.unitPrice=115;ct.expires=e.state.hour+24;contractId=ct.id;contractPrice=115;e.state.contracts.add(ct);p.getInventory().main.set(2,new ItemStack(Items.CARROT,2));p.getInventory().markDirty();e.state.revision++;return null;});passed("contract completion pays exact remaining amount once, closes order");refresh();}
                    case 27->{submit("contract_accept",C,0,contractPrice,contractId);}
                    case 28->{submit("contract_deliver",C,2,contractPrice,contractId);}
                    case 29->{server(c,(e,p)->{check(e.contracts().find(contractId).delivered==2,"carrot partial missing");expectedAccount=MarketStore.GSON.toJson(e.account(p.getUuidAsString()));expectedContracts=MarketStore.GSON.toJson(e.state.contracts);return null;});Files.writeString(evidence(c).resolve("contracts-before-reload.json"),expectedContracts);c.world.disconnect();c.disconnect(new TitleScreen());c.createIntegratedServerLoader().start(WORLD,()->{throw new AssertionError("second reload cancelled");});}
                    case 30->{server(c,(e,p)->{check(expectedAccount.equals(MarketStore.GSON.toJson(e.account(p.getUuidAsString()))),"contract cash/history changed on reload");check(expectedContracts.equals(MarketStore.GSON.toJson(e.state.contracts)),"contract deadline/count changed on reload");check(p.getInventory().main.get(1).getCount()==6,"named wheat not persisted");return null;});Files.writeString(evidence(c).resolve("contracts-after-reload.json"),server(c,(e,p)->MarketStore.GSON.toJson(e.state.contracts)));passed("active partial contract, fixed price/deadline, paid cash/history and real inventory survive second disconnect/reopen without offline ticking");send("open","",0,0,0,0);}
                    case 31->{market=(MarketScreen)c.currentScreen;submit("contract_cancel",C,0,0,contractId);}
                    case 32->{server(c,(e,p)->{check(e.state.contracts.isEmpty(),"abandon failed");check(e.account(p.getUuidAsString()).cash==MarketStore.GSON.fromJson(expectedAccount,MarketState.Account.class).cash,"abandon took back payment");check(p.getInventory().main.get(2).isEmpty(),"abandon returned delivered items");return null;});passed("real network abandonment keeps paid money, returns no delivered items, no debt");shot(c,"04-contract-complete");finish(c,"PASS");}
                }
            }catch(Throwable t){t.printStackTrace();finish(c,"FAIL: phase "+phase+" "+t);}
        });
    }
    private void finish(MinecraftClient c,String status){finished=true;try{Files.writeString(evidence(c).resolve("result.txt"),status+"\n"+String.join("\n",log)+"\nFixture seeding/time jumps on server thread; development integrated world, not launcher-installed remapped JAR.\n");}catch(Exception e){e.printStackTrace();}c.scheduleStop();}
}
