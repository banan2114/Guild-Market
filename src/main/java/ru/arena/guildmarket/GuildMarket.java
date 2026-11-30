package ru.arena.guildmarket;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.arena.guildmarket.economy.*;
import ru.arena.guildmarket.network.MarketPackets;
import ru.arena.guildmarket.network.MarketPackets.*;
import java.util.*;
import static net.minecraft.server.command.CommandManager.literal;

public final class GuildMarket implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("guildmarket");
    private static final com.google.gson.Gson NETWORK_JSON = new com.google.gson.Gson();
    private MarketEngine engine;
    private MarketStore store;
    private String error;
    private final Map<UUID, Integer> lastRequest = new HashMap<>();
    private static final InventoryOps.Stacks<ItemStack> STACKS = new InventoryOps.Stacks<>() {
        public boolean empty(ItemStack s) { return s.isEmpty(); }
        public boolean same(ItemStack a, ItemStack b) { return ItemStack.areItemsAndComponentsEqual(a, b); }
        public int count(ItemStack s) { return s.getCount(); }
        public int max(ItemStack s) { return s.getMaxCount(); }
        public void add(ItemStack s, int n) { s.increment(n); }
        public void subtract(ItemStack s, int n) { s.decrement(n); }
        public ItemStack copy(ItemStack s, int n) { return s.copyWithCount(n); }
    };
    @Override public void onInitialize() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Reply.ID, Reply.CODEC);
        ServerLifecycleEvents.SERVER_STARTED.register(this::load);
        ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> save());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> save());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { engine = null; store = null; lastRequest.clear(); });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> lastRequest.remove(handler.player.getUuid()));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (engine == null || error != null) return;
            try {
                if (engine.tick()) {
                    save();
                    var sales=engine.drainSales();
                    var returns=engine.drainReturns();
                    if(error==null && engine.config.saleNotifications) for(var summary:SaleNotifications.summarize(sales)) {
                        ServerPlayerEntity player;
                        try { player=server.getPlayerManager().getPlayer(UUID.fromString(summary.owner())); }
                        catch(IllegalArgumentException invalidOwner) { continue; }
                        if(player!=null) {
                            player.sendMessage(Text.literal(summary.chat()).formatted(net.minecraft.util.Formatting.GREEN),false);
                            player.sendMessage(Text.literal(summary.overlay()),true);
                            if(ServerPlayNetworking.canSend(player,Reply.ID)) send(player,"Продажа: +"+MarketEngine.money(summary.net())+". Подробности в истории.",false,MarketPackets.UNSOLICITED);
                        }
                    }
                    // Market news goes only to players who ever touched the market; others are not spammed.
                    if(error==null) for(var line:engine.drainNews()) for(var online:server.getPlayerManager().getPlayerList())
                        if(engine.state.accounts.containsKey(owner(online)))
                            online.sendMessage(Text.literal(line).formatted(net.minecraft.util.Formatting.GOLD),false);
                    if(error==null) for(var note:engine.drainPersonal()) {
                        ServerPlayerEntity target;
                        try { target=server.getPlayerManager().getPlayer(UUID.fromString(note.owner())); }
                        catch(IllegalArgumentException invalidOwner) { continue; }
                        if(target!=null) target.sendMessage(Text.literal(note.text()).formatted(net.minecraft.util.Formatting.GOLD),false);
                    }
                    if(error==null && engine.config.returnNotifications) for(var summary:ReturnNotifications.summarize(returns)) {
                        ServerPlayerEntity player;
                        try { player=server.getPlayerManager().getPlayer(UUID.fromString(summary.owner())); }
                        catch(IllegalArgumentException invalidOwner) { continue; }
                        if(player!=null) {
                            player.sendMessage(Text.literal(summary.chat()).formatted(net.minecraft.util.Formatting.YELLOW),false);
                            player.sendMessage(Text.literal(summary.overlay()),true);
                            if(ServerPlayNetworking.canSend(player,Reply.ID))send(player,"Срок лота истёк: возврат в почту, "+summary.count()+" шт.",false,MarketPackets.UNSOLICITED);
                        }
                    }
                }
            } catch (Exception ex) { disable(ex); }
        });
        ServerPlayNetworking.registerGlobalReceiver(Request.ID, (request, context) -> context.server().execute(() -> {
            if (!context.player().isRemoved()) handle(context.player(), request);
        }));
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(literal("market")
            .executes(ctx -> { open(ctx.getSource().getPlayerOrThrow(), MarketPackets.UNSOLICITED); return 1; })
            .then(literal("help").executes(ctx -> {
                ctx.getSource().sendFeedback(() -> Text.literal("Guild Market: B или /market. Купить / Продать / Мои лоты / Почта. Все операции — в «Истории». В окне биржи мир НЕ на паузе. Настройки: config/guildmarket.json."), false); return 1;
            }))));
    }
    private void load(MinecraftServer server) {
        error = null; engine = null; lastRequest.clear();
        try {
            MarketConfig config = MarketStore.loadConfig();
            for (var g : config.goods) {
                Identifier id = Identifier.of(g.id());
                if (!Registries.ITEM.containsId(id) || Registries.ITEM.get(id) == net.minecraft.item.Items.AIR)
                    throw new IllegalArgumentException("Незарегистрированный предмет: " + g.id());
            }
            store = new MarketStore(server.getSavePath(WorldSavePath.ROOT).resolve("data/guildmarket.json"));
            engine = new MarketEngine(config, store.load()); save();
            LOG.info("Guild Market loaded: hour {}, revision {}, {} goods", engine.state.hour, engine.state.revision, config.goods.size());
        } catch (Exception ex) { disable(ex); }
    }
    private void disable(Exception ex) {
        error = "Торговля заблокирована: проверьте config/guildmarket.json, файл мира data/guildmarket.json и latest.log. " + ex.getMessage();
        LOG.error("Guild Market disabled; refusing to reset or trade", ex);
    }
    private void save() {
        if (engine == null || error != null || store == null) return;
        try { store.save(engine.state); } catch (Exception ex) { disable(ex); }
    }
    private boolean ready(ServerPlayerEntity p, UUID token) {
        if (!ServerPlayNetworking.canSend(p, Reply.ID)) {
            p.sendMessage(Text.literal("Нужны одинаковые Guild Market 0.8.0 и Fabric API на клиенте/сервере."), false); return false;
        }
        if (engine == null) { p.sendMessage(Text.literal(error == null ? "Рынок ещё не готов" : error), false); return false; }
        if (error != null) { send(p, error, false, token); p.sendMessage(Text.literal(error), false); return false; }
        return true;
    }
    private boolean ensureAccount(ServerPlayerEntity p) {
        if (!engine.state.accounts.containsKey(owner(p))) { engine.account(owner(p)); engine.state.revision++; save(); }
        return error == null;
    }
    private void open(ServerPlayerEntity p, UUID token) {
        if (!ready(p, token) || !ensureAccount(p)) return;
        send(p, "", true, token);
    }
    private static String owner(ServerPlayerEntity p) { return p.getUuidAsString(); }
    private static ItemStack template(String id) { return new ItemStack(Registries.ITEM.get(Identifier.of(id))); }
    private static List<ItemStack> copyInventory(List<ItemStack> main) { return new ArrayList<>(main.stream().map(ItemStack::copy).toList()); }
    private static void applyInventory(ServerPlayerEntity p, List<ItemStack> inventory) {
        if (inventory.size() != p.getInventory().main.size()) throw new IllegalStateException("Изменился размер инвентаря");
        for (int i = 0; i < inventory.size(); i++) p.getInventory().main.set(i, inventory.get(i).copy());
        p.getInventory().markDirty(); p.currentScreenHandler.sendContentUpdates();
    }
    private static String claim(MarketEngine market,String owner,List<ItemStack> inventory,String item,int limit) {
        var receipt=MailboxTransfers.claim(market,owner,inventory,item,limit,GuildMarket::template,STACKS);
        return receipt.delivered()==0 ? "Нет места в инвентаре или почта пуста. Остаток сохранён." : "Получено: "+receipt.delivered()+" шт. Осталось в почте: "+receipt.remaining();
    }
    private void handle(ServerPlayerEntity p, Request r) {
        if (!ready(p, r.token()) || !ensureAccount(p)) return;
        // Одно окно анти-спама (2 тика) на ВСЕ действия, включая open и refresh: иначе скрипт
        // может заставить сервер пересобирать полную проекцию рынка каждый пакет. Легитимный клиент опрашивает раз в 60 тиков.
        int now = p.getServer().getTicks(); Integer last = lastRequest.get(p.getUuid());
        if (last != null && now - last >= 0 && now - last < 2) {
            if (r.action().equals("refresh") || r.action().equals("open")) return; // фоновый опрос: молча отбрасываем
            send(p, "Слишком быстро. Проверьте данные и повторите действие.", false, r.token());
            return;
        }
        lastRequest.put(p.getUuid(), now);
        if (r.action().equals("open")) { open(p, r.token()); return; }
        if (r.action().equals("refresh")) { send(p, "", false, r.token()); return; }
        String message;
        try {
            var result = MarketTransactions.execute(engine, r.revision(), () -> copyInventory(p.getInventory().main), GuildMarket::copyInventory,
                (staged, inventory) -> {
                    String who = owner(p);
                    return switch (r.action()) {
                        case "sell" -> {
                            staged.good(r.item());
                            if (r.value() != staged.vendorPrice(r.item())) throw new IllegalArgumentException("Цена скупки изменилась. Подтвердите обновлённую сумму.");
                            staged.checkVendor(who, r.item(), r.count());
                            InventoryOps.take(inventory, template(r.item()), r.count(), STACKS);
                            yield "Гильдия выплатила " + MarketEngine.money(staged.sellVendor(who, r.item(), r.count()));
                        }
                        case "list" -> {
                            staged.checkListing(who, r.item(), r.count(), r.value());
                            InventoryOps.take(inventory, template(r.item()), r.count(), STACKS);
                            var o = staged.list(who, r.item(), r.count(), r.value());
                            yield "Лот #" + o.id + " размещён. Списан сбор " + MarketEngine.money(staged.fee(o.unitPrice * r.count()));
                        }
                        case "buy" -> {
                            var o = staged.state.offers.stream().filter(v -> v.id == r.id()).findFirst().orElseThrow(() -> new IllegalArgumentException("Предложение уже закрыто"));
                            if (!o.item.equals(r.item()) || o.unitPrice != r.value()) throw new IllegalArgumentException("Предложение изменилось; обновите данные");
                            staged.buy(who, r.id(), r.count());
                            yield "Оплачено " + MarketEngine.money(r.value() * r.count()) + ". Покупка в почте.";
                        }
                        case "cancel" -> { staged.cancel(who, r.id()); yield "Остаток лота возвращён в почту. Сбор не возвращается."; }
                        case "relist" -> {
                            var order=staged.listFromMail(who,r.item(),r.count(),r.value());
                            yield "Из почты размещён лот #"+order.id+". Комиссия "+MarketEngine.money(staged.fee(r.value()*r.count()));
                        }
                        case "favorite" -> {
                            if(r.count()!=0&&r.count()!=1)throw new IllegalArgumentException("Избранное: неверное значение");
                            staged.favorite(who,r.item(),r.count()==1);
                            yield r.count()==1?"Товар добавлен в избранное":"Товар удалён из избранного";
                        }
                        case "contract_accept" -> {
                            var contract=staged.contracts().find(r.id());
                            if(!contract.item.equals(r.item())||contract.unitPrice!=r.value())throw new IllegalArgumentException("Условия заказа изменились");
                            staged.contracts().accept(who,r.id());yield "Контракт принят. Оплата зарезервирована, срок начался.";
                        }
                        case "contract_deliver" -> {
                            staged.contracts().checkDelivery(who,r.id(),r.item(),r.count(),r.value());
                            InventoryOps.take(inventory,template(r.item()),r.count(),STACKS);
                            long pay=staged.contracts().deliver(who,r.id(),r.item(),r.count(),r.value());
                            yield "Партия сдана. Выплачено "+MarketEngine.money(pay);
                        }
                        case "contract_cancel" -> {
                            staged.contracts().abandon(who,r.id());yield "Контракт прекращён без штрафа. Выплаченное осталось у вас.";
                        }
                        case "loan_take" -> {
                            long loanId = staged.bank().take(who, r.value(), r.id());
                            yield "Кредит #" + loanId + " выдан. Возвращайте вовремя: иначе гильдия изымет товар из почты.";
                        }
                        case "loan_repay" -> {
                            staged.bank().repay(who);
                            yield "Кредит возвращён досрочно. Проценты выплачены.";
                        }
                        case "reset_analytics" -> {
                            staged.resetAnalytics(who);
                            yield "Статистика обнулена (личная и гильдийная). Кошелёк и предметы не изменены.";
                        }
                        case "claim" -> claim(staged, who, inventory, null, Integer.MAX_VALUE);
                        case "claim_item" -> claim(staged, who, inventory, r.item(), r.count());
                        default -> throw new IllegalArgumentException("Неизвестное действие");
                    };
                }, inventory -> applyInventory(p, inventory), store::save);
            engine = result.engine(); message = result.result();
        } catch (IllegalArgumentException ex) { message = ex.getMessage(); }
        catch (Exception ex) { disable(ex); message = error; }
        send(p, message, false, r.token());
    }
    private static Map<String,Integer> reputationMap(MarketState.Account a) {
        Map<String,Integer> rep = new LinkedHashMap<>();
        for (String sector : List.of("farm", "mine", "build", "wild")) rep.put(sector, a.reputation.getOrDefault(sector, 0));
        return rep;
    }
    private void send(ServerPlayerEntity p, String message, boolean open, UUID token) {
        if (engine == null) return;
        var a = engine.state.accounts.get(owner(p));
        if (a == null) { p.sendMessage(Text.literal(error == null ? "Счёт не готов" : error), false); return; }
        List<MarketView.Row> rows = new ArrayList<>();
        var warehouses = engine.warehouses();
        String who = owner(p);
        // One-pass census of inventory and escrow instead of a full scan per good (refresh is polled).
        Map<String,Integer> escrowByItem = new HashMap<>();
        for (var o : engine.state.orders) if (o.owner.equals(who)) escrowByItem.merge(o.item, o.count, Integer::sum);
        Map<String,Integer> held = InventoryOps.census(p.getInventory().main, s -> Registries.ITEM.getId(s.getItem()).toString(), GuildMarket::template, STACKS);
        for (var g : engine.config.goods) {
            var q = engine.quote(g.id());
            int escrow = escrowByItem.getOrDefault(g.id(), 0);
            var stockStatus = warehouses.status(g.id());
            rows.add(new MarketView.Row(g.id(), g.name(), g.sector(), q.price, engine.maxUnitPrice(g.id()), engine.vendorPrice(g.id()), engine.vendorCapacity(g.id()),
                engine.state.guildFunds.get(g.sector()), held.getOrDefault(g.id(), 0), a.mailbox.getOrDefault(g.id(), 0), escrow, List.copyOf(q.history), a.favorites.contains(g.id()),
                (int) Math.round(warehouses.stock(g.id())), warehouses.target(g.id()), warehouses.capacity(g.id()), warehouses.reserved(g.id()), stockStatus.label(), stockStatus.note()));
        }
        var offers = engine.config.npcListings ? engine.state.offers.stream().map(o -> {
            boolean opt = MarketEngine.isOptOffer(o);
            String seller = (opt ? o.seller.substring(0, o.seller.length() - MarketEngine.OPT_SUFFIX.length()) : o.seller) + " [NPC]";
            return new MarketView.Listing(o.id, o.item, seller, o.count, o.unitPrice, o.expires, opt ? "opt" : "");
        }).toList() : List.<MarketView.Listing>of();
        var orders = engine.state.orders.stream().filter(o -> o.owner.equals(who)).map(o -> new MarketView.Listing(o.id, o.item, "Ваш лот", o.count, o.unitPrice, o.expires, OrderDiagnostics.text(engine,o))).toList();
        MarketView view = new MarketView(engine.state.revision, engine.state.hour, a.cash, engine.state.headline, message,
            error != null, engine.config.npcListings, engine.config.npcBuyers, engine.config.listingFee, engine.config.salesTax,
            engine.config.ticksPerHour, engine.config.ticksPerHour - engine.state.tickRemainder, engine.state.buyerFunds, engine.config.maxOrders, engine.config.orderLifetimeHours,
            rows, offers, orders, List.copyOf(a.journal),
            engine.state.contracts.stream().filter(c->who.equals(c.owner)||(engine.config.contractsEnabled&&c.owner.isEmpty()&&c.expires>engine.state.hour)).map(c->new MarketView.ContractRow(c.id,c.item,c.sector,c.count,c.delivered,c.unitPrice,c.expires,!c.owner.isEmpty(),c.bulk)).toList(),
            engine.config.contractsEnabled,(engine.state.hour/24+1)*24,engine.config.contractLifetimeHours,engine.config.warehousesEnabled,engine.config.longEventsEnabled,engine.longEvents().news(),
            engine.config.bankEnabled,engine.config.bankMinLoan,engine.config.bankMaxLoan,
            engine.state.loans.stream().filter(l->l.owner.equals(who)&&(l.status.equals("open")||l.status.equals("overdue"))).map(l->new MarketView.LoanRow(l.id,l.principal,l.interest,l.fee,l.takenAt,l.due,l.sector,l.status)).toList(),
            reputationMap(a),(int)engine.bank().previewRebatePp(who),engine.bank().previewFeeWaived(who),
            Analytics.project(engine.state,who),a.deedsMask);
        ServerPlayNetworking.send(p, new Reply(NETWORK_JSON.toJson(view), open, token));
    }
}
