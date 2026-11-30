package ru.arena.guildmarket.economy;

import java.util.*;
import static ru.arena.guildmarket.economy.MarketState.*;

/** Pure Java, server-thread only. Inventory transfer belongs to the Minecraft adapter. */
public final class MarketEngine {
    public static final int HISTORY_LIMIT = 200;
    /** NPC willingness to pay for player lots, as a fraction of the current quote. Shared with OrderDiagnostics. */
    public static final double NPC_WILLINGNESS_MIN = .96;
    public static final double NPC_WILLINGNESS_MAX = 1.16;
    private final List<SaleNotifications.Sale> sales = new ArrayList<>();
    public List<SaleNotifications.Sale> drainSales() { var result=List.copyOf(sales);sales.clear();return result; }
    private final List<ReturnNotifications.Return> returns = new ArrayList<>();
    public List<ReturnNotifications.Return> drainReturns(){var result=List.copyOf(returns);returns.clear();return result;}
    /** Market news pushed by engines subsystems (long events, tier-ups, boom/glut); drained by the adapter to chat. */
    private final List<String> news = new ArrayList<>();
    public List<String> drainNews() { var result=List.copyOf(news); news.clear(); return result; }
    public void pushNews(String text) { if (text != null && !text.isBlank()) news.add(text); }
    /** Per-owner notices (chapter completions); routed to that player only, never broadcast. */
    public record PersonalNote(String owner, String text) {}
    private final List<PersonalNote> personal = new ArrayList<>();
    public List<PersonalNote> drainPersonal() { var result=List.copyOf(personal); personal.clear(); return result; }
    public void pushPersonal(String owner, String text) { if (owner != null && !owner.isEmpty() && text != null && !text.isBlank()) personal.add(new PersonalNote(owner, text)); }
    public static final long MAX_CASH = 1_000_000_000_000L;
    public final MarketConfig config;
    public final MarketState state;
    private final Map<String, MarketConfig.Good> catalog = new LinkedHashMap<>();
    private static final String[] SECTORS = {"farm", "mine", "build", "wild"};

    public MarketEngine(MarketConfig config, MarketState state) {
        if (config == null || state == null) throw new IllegalArgumentException("Отсутствует конфиг/состояние");
        config.validate();
        if (state.quotes == null || state.accounts == null || state.orders == null || state.offers == null || state.guildFunds == null
            || state.quotes.values().stream().anyMatch(Objects::isNull)) throw new IllegalArgumentException("Повреждённые разделы экономики");
        this.config = config;
        this.state = state;
        if(state.schema==1)state.schema=2;
        if (state.schema < 2 || state.schema > 8) throw new IllegalArgumentException("Неизвестная версия сохранения");
        if (state.loans == null) state.loans = new ArrayList<>();
        for (var a : state.accounts.values()) if (a.reputation == null) a.reputation = new LinkedHashMap<>();
        for (var g : config.goods) {
            catalog.put(g.id(), g);
            state.quotes.computeIfAbsent(g.id(), id -> {
                Quote q = new Quote(); q.price = g.basePrice(); q.history.add(q.price); return q;
            });
        }
        for (String s : SECTORS) state.guildFunds.putIfAbsent(s, config.guildBudget);
        if (state.hour == 0 && state.offers.isEmpty() && state.accounts.isEmpty()) {
            state.buyerFunds = config.buyerBudget;
            replenishOffers();
        }
        state.offers.removeIf(o -> !catalog.containsKey(o.item));
        contracts().initialize();
        // Schema 3 adds guild warehouses. Migration is additive: cash, mail, lots and contracts survive.
        if (state.schema == 2) { warehouses().migrate(); state.schema = 3; }
        else warehouses().fillMissing();
        if (state.schema == 3) { longEvents().migrate(); state.schema = 4; }
        else longEvents().fillMissing();
        if (state.schema == 4) state.schema = 5;
        if (state.schema == 5) state.schema = 6;
        if (state.schema == 6) { Analytics.fillMissing(state); state.schema = 7; }
        else Analytics.fillMissing(state);
        if (state.schema == 7) state.schema = 8; // deedsMask additive: defaults to 0, nothing else to carry over
        validateState();
    }

    /** Stage 6: guild bank — loans funded from (and repaid into) guild sector funds. */
    public Bank bank(){return new Bank(this);}
    static String[] sectorIds() { return SECTORS.clone(); }
    static IllegalArgumentException failFor(String msg) { return new IllegalArgumentException(msg); }
    public Contracts contracts(){return new Contracts(this);}
    public Deeds deeds(){return new Deeds(this);}
    public Warehouses warehouses(){return new Warehouses(this);}
    public LongEvents longEvents(){return new LongEvents(this);}
    /** Stage 4: price elasticity and substitution links (no RNG; inert when disabled). */
    public Elasticity elasticity(){return new Elasticity(this);}
    public void validateState() {
        if (state.revision < 0 || state.revision > Long.MAX_VALUE - 10000 || state.hour > Long.MAX_VALUE - 10000
            || state.eventSector == null || (!state.eventSector.isEmpty() && !List.of(SECTORS).contains(state.eventSector))
            || state.headline == null || state.headline.length() > 512 || state.eventUntil < 0
            || !Double.isFinite(state.eventFactor) || state.eventFactor < .1 || state.eventFactor > 10)
            throw new IllegalArgumentException("Повреждённое состояние рынка/события");
        if (state.hour < 0 || state.tickRemainder < 0 || state.tickRemainder > 72000 || state.nextId < 1 || state.nextId > Long.MAX_VALUE - 10000 || state.buyerFunds < 0 || state.buyerFunds > 100_000_000)
            throw new IllegalArgumentException("Повреждённые часы/бюджет");
        Set<Long> ids = new HashSet<>();
        for (String sector : SECTORS) {
            long funds = state.guildFunds.get(sector);
            if (funds < 0 || funds > 100_000_000) throw new IllegalArgumentException("Повреждённый бюджет гильдии");
        }
        for (var o : state.orders) {
            good(o.item);
            if (o.expires < 1 || o.id < 1 || o.id >= state.nextId || !ids.add(o.id) || o.owner == null || !state.accounts.containsKey(o.owner)
                    || o.count < 1 || o.count > 64 || o.unitPrice < 1 || o.unitPrice > maxUnitPrice(o.item))
                throw new IllegalArgumentException("Повреждённый лот");
        }
        for (var o : state.offers) {
            good(o.item);
            if (o.expires < 1 || o.seller == null || o.seller.length() > 96 || o.id < 1 || o.id >= state.nextId || !ids.add(o.id) || o.count < 1 || o.count > 64 || o.unitPrice < 1 || o.unitPrice > 200_000_000)
                throw new IllegalArgumentException("Повреждённая NPC-заявка");
        }
        if (state.orders.size() > 4096 || state.offers.size() > 512 || state.accounts.size() > 16384)
            throw new IllegalArgumentException("Превышен безопасный размер экономики");
        for (var entry : state.accounts.entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank() || entry.getKey().length() > 64)
                throw new IllegalArgumentException("Некорректный владелец счёта");
            var a = entry.getValue();
            if (a == null || a.mailbox == null || a.favorites == null || a.journal == null || a.journal.size() > HISTORY_LIMIT
                || a.journal.stream().anyMatch(j -> j == null || j.length() > 512))
                throw new IllegalArgumentException("Повреждённый счёт/журнал");
            if(a.favorites.size()>128||new HashSet<>(a.favorites).size()!=a.favorites.size())throw new IllegalArgumentException("Повреждённое избранное");
            for(String favorite:a.favorites)good(favorite);
            if (a.cash < 0 || a.cash > MAX_CASH) throw new IllegalArgumentException("Повреждённый кошелёк");
            for (var e : a.mailbox.entrySet()) {
                good(e.getKey());
                if (e.getValue() < 1 || e.getValue() > 1_000_000) throw new IllegalArgumentException("Повреждённая почта");
            }
        }
        for (var entry : state.accounts.entrySet()) {
            var acct = entry.getValue();
            if (acct == null || acct.deedsMask < 0 || acct.deedsMask > 255) throw new IllegalArgumentException("Повреждённая маска «Дела жизни» у «" + entry.getKey() + "»");
            var st = entry.getValue().stats;
            if (st == null) throw new IllegalArgumentException("Повреждённая статистика");
            checkStats(st, "статистика " + entry.getKey());
        }
        if (state.guildStats == null || state.guildStats.sectors == null) throw new IllegalArgumentException("Повреждённая гильдийная статистика");
        if (state.guildStats.paidLots < 0 || state.guildStats.paidLots > Analytics.MAX_MONEY_COUNTER) throw new IllegalArgumentException("Повреждённая гильдийная статистика");
        if (state.guildStats.sectors.size() != 4) throw new IllegalArgumentException("Повреждённая гильдийная статистика");
        for (var se : state.guildStats.sectors.entrySet()) {
            if (!Analytics.SECTORS.contains(se.getKey())) throw new IllegalArgumentException("Повреждённая гильдийная статистика");
            var f = se.getValue();
            if (f == null || f.paidVendor < 0 || f.paidContracts < 0 || f.bankFeesReceived < 0 || f.bankInterestReceived < 0 || f.writtenOff < 0)
                throw new IllegalArgumentException("Повреждённая гильдийная статистика");
            if (f.paidVendor > Analytics.MAX_MONEY_COUNTER || f.paidContracts > Analytics.MAX_MONEY_COUNTER
                || f.bankFeesReceived > Analytics.MAX_MONEY_COUNTER || f.bankInterestReceived > Analytics.MAX_MONEY_COUNTER
                || f.writtenOff > Analytics.MAX_MONEY_COUNTER) throw new IllegalArgumentException("Повреждённая гильдийная статистика");
        }
        for (var l : state.loans) if (l.penalty < 0 || l.penalty > Analytics.MAX_MONEY_COUNTER) throw new IllegalArgumentException("Повреждённая пеня по кредиту");
        contracts().validate(ids);
        warehouses().validate();
        longEvents().validate();
        bank().validate(ids);
        for (var g : config.goods) {
            Quote q = quote(g.id());
            if (q.price < 1 || q.price > 40_000_000 || Math.abs(q.pressure) > 1.000001 || !Double.isFinite(q.momentum) || !Double.isFinite(q.pressure) || q.history == null || q.history.isEmpty() || q.history.size() > 48 || q.history.stream().anyMatch(p -> p == null || p < 1) || q.soldThisHour < 0 || q.soldThisHour > 384)
                throw new IllegalArgumentException("Повреждённая котировка");
        }
    }

    /** Suffix marking wholesale («опт») offers; they are player-exclusive and NPC demand never snipes them. */
    public static final String OPT_SUFFIX = " · опт";
    public static boolean isOptOffer(MarketState.Offer o) { return o.seller != null && o.seller.endsWith(OPT_SUFFIX); }
    /** Market depth by world age: 0 early (<168 h), 1 mature (168–671 h), 2 veteran (672+ h). */
    public int worldTier() { return state.hour >= 672 ? 2 : state.hour >= 168 ? 1 : 0; }
    /** Wholesale lots are visible to and buyable by players whose reputation in that good's sector is at least «Знакомый». */
    public boolean optUnlocked(String owner, String item) {
        return Reputation.tier(account(owner), good(item).sector()) >= 1;
    }
    private String pickSeller(String sector) {
        String[] pool = switch (sector) {
            case "farm" -> new String[]{"Зелёная долина", "Северный караван", "Дальний тракт", "Вольные старатели", "Дом медной кирки"};
            case "mine" -> new String[]{"Дом медной кирки", "Вольные старатели", "Северный караван", "Дальний тракт", "Зелёная долина"};
            case "build" -> new String[]{"Дальний тракт", "Северный караван", "Зелёная долина", "Дом медной кирки", "Вольные старатели"};
            default -> new String[]{"Северный караван", "Вольные старатели", "Дальний тракт", "Зелёная долина", "Дом медной кирки"};
        };
        double[] w = {.34, .27, .19, .12, .08};
        double roll = random(), acc = 0;
        for (int i = 0; i < pool.length; i++) { acc += w[i]; if (roll < acc) return pool[i]; }
        return pool[pool.length - 1];
    }
    private static double sellerPriceBias(String seller) {
        return switch (seller) { case "Зелёная долина" -> .955; case "Северный караван" -> .965; case "Вольные старатели" -> 1.10; default -> 1.0; };
    }
    private static double sellerCountBias(String seller) {
        return switch (seller) { case "Зелёная долина" -> 1.2; case "Северный караван" -> 1.3; case "Вольные старатели" -> .75; default -> 1.0; };
    }
    private void checkStats(MarketState.AccountStats st, String what) {
        long[] money = {st.spentOffers, st.earnedVendor, st.earnedLots, st.taxesPaid, st.listingFeesPaid,
            st.earnedContracts, st.bankInterestPaid, st.bankFeesPaid, st.bankPenaltiesPaid, st.seizedLosses};
        for (long v : money) if (v < 0 || v > Analytics.MAX_MONEY_COUNTER) throw new IllegalArgumentException("Повреждённая " + what);
        long[] units = {st.spentOffersUnits, st.earnedVendorUnits, st.earnedLotsUnits};
        for (long v : units) if (v < 0 || v > Analytics.MAX_UNIT_COUNTER) throw new IllegalArgumentException("Повреждённая " + what);
        long[] counts = {st.spentOffersCount, st.earnedVendorCount, st.earnedLotsCount, st.lotsListed,
            st.contractsCompleted, st.loansTaken, st.loansRepaid, st.loansDefaulted};
        for (long v : counts) if (v < 0 || v > 4_000_000_000L) throw new IllegalArgumentException("Повреждённая " + what);
        if (st.goods == null || st.goods.size() > Analytics.MAX_GOOD_ENTRIES) throw new IllegalArgumentException("Повреждённая " + what);
        for (var g : st.goods.entrySet()) {
            var v = g.getValue();
            if (v == null || g.getKey() == null || g.getKey().length() > 128) throw new IllegalArgumentException("Повреждённая " + what);
            good(g.getKey()); // счётчик вне каталога не должен пройти загрузку
            if (v.unitsBought < 0 || v.unitsSold < 0 || v.unitsBought > Analytics.MAX_UNIT_COUNTER || v.unitsSold > Analytics.MAX_UNIT_COUNTER)
                throw new IllegalArgumentException("Повреждённая " + what);
            if (v.spent < 0 || v.earned < 0 || v.spent > Analytics.MAX_MONEY_COUNTER || v.earned > Analytics.MAX_MONEY_COUNTER)
                throw new IllegalArgumentException("Повреждённая " + what);
        }
    }
    public MarketConfig.Good good(String id) {
        var g = catalog.get(id);
        if (g == null) throw fail("Этот товар не входит в каталог");
        return g;
    }
    public Quote quote(String id) { good(id); return state.quotes.get(id); }
    public Account account(String owner) {
        return state.accounts.computeIfAbsent(owner, id -> {
            Account a = new Account(); a.cash = config.startingBalance;
            log(a, "Открыт счёт: " + money(a.cash)); return a;
        });
    }
    public static String money(long cents) { return String.format(Locale.ROOT, "%,.2f", cents / 100.0).replace(',', ' ') + " кр."; }
    public long maxUnitPrice(String id) { return good(id).basePrice() * 20; }
    public long fee(long gross) { return TradeMath.listingFee(gross, config.listingFee); }
    private long tax(long gross) { return TradeMath.roundedCharge(gross, config.salesTax); }
    private static IllegalArgumentException fail(String msg) { return new IllegalArgumentException(msg); }
    private static void quantity(int n) { if (n < 1 || n > 64) throw fail("Количество: от 1 до 64"); }
    private void credit(Account a, long n) { if (n < 0 || a.cash > MAX_CASH - n) throw fail("Лимит кошелька"); a.cash += n; }
    private void mail(Account a, String id, int n) {
        int old = a.mailbox.getOrDefault(id, 0);
        if (n < 1 || old > 1_000_000 - n) throw fail("Почта переполнена: заберите покупки");
        a.mailbox.put(id, old + n);
    }
    public void log(Account a, String message) {
        a.journal.addFirst("Ч" + state.hour + " · " + message);
        while (a.journal.size() > HISTORY_LIMIT) a.journal.removeLast();
    }

    public long vendorPrice(String item) {
        var g = good(item); var q = quote(item);
        double saturation = Math.min(.20, q.soldThisHour / (double) (g.liquidity() * 3) * .20);
        return Math.max(1L, Math.round(q.price * (.70 - saturation) * warehouses().utility(item)));
    }
    public int vendorCapacity(String item) {
        var g = good(item);
        return (int) Math.max(0, Math.min(Math.min(g.liquidity() * 3 - quote(item).soldThisHour,
                state.guildFunds.get(g.sector()) / vendorPrice(item)), warehouses().intakeLimit(item)));
    }
    /** Check before removing inventory items. Repeated at commit on the same server thread. */
    public long checkVendor(String owner, String item, int count) {
        quantity(count); var a = account(owner);
        if (count > vendorCapacity(item)) throw fail("Гильдия исчерпала бюджет/часовой лимит; уменьшите количество");
        long gross = vendorPrice(item) * count;
        if (a.cash > MAX_CASH - gross) throw fail("Лимит кошелька");
        return gross;
    }
    public long sellVendor(String owner, String item, int count) {
        long gross = checkVendor(owner, item, count);
        var g = good(item); var q = quote(item); var a = account(owner);
        credit(a, gross);
        state.guildFunds.put(g.sector(), state.guildFunds.get(g.sector()) - gross);
        Analytics.earnVendor(a, item, count, gross);
        Analytics.guildVendor(state, g.sector(), gross);
        q.soldThisHour += count;
        q.pressure = Math.max(-1, q.pressure - count / (double) (g.liquidity() * 8));
        warehouses().intake(item, count);
        log(a, "Гильдия: −" + count + " " + g.name() + ", +" + money(gross));
        return gross;
    }

    public long checkListing(String owner, String item, int count, long price) {
        quantity(count); good(item);
        if (price < 1 || price > maxUnitPrice(item)) throw fail("Цена должна быть от 0.01 до " + money(maxUnitPrice(item)));
        if (state.orders.stream().filter(o -> o.owner.equals(owner)).count() >= config.maxOrders)
            throw fail("Достигнут лимит активных лотов");
        long fee = fee(price * count);
        if (account(owner).cash < fee) throw fail("Недостаточно денег на комиссию " + money(fee));
        if (account(owner).mailbox.getOrDefault(item, 0) > 999_000) throw fail("Сначала заберите почту");
        return fee;
    }
    public Order list(String owner, String item, int count, long price) {
        long fee = checkListing(owner, item, count, price);
        var a = account(owner); a.cash -= fee;
        Analytics.listLot(a, fee);
        Order o = new Order(); o.id = state.nextId++; o.owner = owner; o.item = item;
        o.count = count; o.unitPrice = price; o.expires = state.hour + config.orderLifetimeHours;
        state.orders.add(o);
        log(a, "Лот #" + o.id + ": " + count + " " + good(item).name() + "; комиссия " + money(fee));
        return o;
    }
    /** List already-owned mail directly; no inventory round-trip and no free fee bypass. */
    public Order listFromMail(String owner,String item,int count,long price) {
        quantity(count);good(item);var a=account(owner);
        if(a.mailbox.getOrDefault(item,0)<count)throw fail("В почте недостаточно товара");
        checkListing(owner,item,count,price);
        Order order=list(owner,item,count,price);
        acknowledgeMail(owner,item,count);
        a.journal.set(0,a.journal.getFirst()+"; из почты");
        return order;
    }
    /** Wipes the personal and guild lifetime ledgers; the only destructive op, always confirmed client-side. */
    public void resetAnalytics(String owner) {
        account(owner);
        Analytics.resetAll(state, owner);
        log(account(owner), "Статистика очищена (личная и гильдийная). Кошелёк и предметы не изменены.");
    }
    /** Hard cap on per-account favorites (mirrors StateJson/validateState). */
    public static final int FAVORITES_LIMIT = 128;
    /** Explicit target state makes a retry harmless; the adapter still checks revisions. */
    public void favorite(String owner,String item,boolean enabled) {
        good(item);var favorites=account(owner).favorites;
        if(enabled&&!favorites.contains(item)){
            if(favorites.size()>=FAVORITES_LIMIT)throw fail("Слишком много избранных товаров (максимум "+FAVORITES_LIMIT+"). Уберите лишнее.");
            favorites.add(item);
        }
        else if(!enabled)favorites.remove(item);
    }
    public void cancel(String owner, long id) {
        Order o = state.orders.stream().filter(x -> x.id == id && x.owner.equals(owner)).findFirst().orElseThrow(() -> fail("Лот уже закрыт"));
        var a = account(owner); mail(a, o.item, o.count); state.orders.remove(o);
        log(a, "Лот #" + id + " снят. Предметы в почте; комиссия не возвращается.");
    }
    public void buy(String owner, long id, int count) {
        quantity(count);
        if (!config.npcListings) throw fail("NPC-предложения отключены");
        Offer o = state.offers.stream().filter(x -> x.id == id).findFirst().orElseThrow(() -> fail("Предложение уже ушло. Обновите рынок."));
        Account a = account(owner);
        if (isOptOffer(o) && Reputation.tier(a, good(o.item).sector()) < 1)
            throw fail("Оптовый лот — для «Знакомых» и выше в этой гильдии. Заработайте репутацию контрактами и кредитами.");
        if (o.expires <= state.hour || count > o.count) throw fail("В предложении недостаточно товара");
        long cost = o.unitPrice * count;
        if (a.cash < cost) throw fail("Недостаточно денег: нужно " + money(cost));
        mail(a, o.item, count); a.cash -= cost; o.count -= count;
        Analytics.spendOffer(a, o.item, count, cost);
        if (o.count == 0) state.offers.remove(o);
        warehouses().outtake(o.item, count);
        var q = quote(o.item);
        q.pressure = Math.min(1, q.pressure + count / (double) (good(o.item).liquidity() * 12));
        log(a, "Куплено " + count + " " + good(o.item).name() + " за " + money(cost) + ". Заберите почту.");
    }
    /** Adapter inserts items first, then acknowledges only the actually inserted amount. */
    public void acknowledgeMail(String owner, String item, int count) {
        Account a = account(owner); int old = a.mailbox.getOrDefault(item, 0);
        if (count < 1 || count > old) throw fail("Некорректное получение почты");
        if (old == count) a.mailbox.remove(item); else a.mailbox.put(item, old - count);
    }

    public boolean tick() {
        if (++state.tickRemainder < config.ticksPerHour) return false;
        state.tickRemainder = 0; advanceHour(); return true;
    }
    public void advanceHour() {
        state.hour++;
        state.revision++;
        if (state.hour % 24 == 0) {
            for (String s : SECTORS) state.guildFunds.put(s, config.guildBudget);
            state.buyerFunds = config.buyerBudget;
        }
        if (state.hour >= state.eventUntil) {
            state.eventSector = ""; state.eventFactor = 1;
            state.headline = "Обычная торговая сессия. Гильдии пополняют запасы каждые 24 часа.";
        }
        var le = longEvents();
        le.advance();
        if (state.hour % 12 == 0) {
            String sector = SECTORS[(int) (random() * 4)];
            boolean boom = random() > .45;
            // Reconcile with long-term events: a sector already driven by a long event keeps the
            // news cause there; both RNG draws are still consumed so the stream stays deterministic.
            if (!le.affectsSector(sector)) {
                state.eventSector = sector;
                state.eventFactor = boom ? 1.28 : .76;
                state.eventUntil = state.hour + 8;
                // Аудит: бум/избыток раз в 12 ч остаётся в headline (главный экран + «Цена и спрос»),
                // но НЕ вещается в чат — иначе каждые 12 реальных минут всем счётам приходит золотая строка.
                state.headline = (boom ? "Рост спроса: " : "Избыток поставок: ") + sectorName(state.eventSector) + " · до Ч" + state.eventUntil;
            }
        }
        var wh = warehouses();
        wh.advance();
        for (var g : config.goods) {
            Quote q = quote(g.id());
            double fundamental = g.basePrice() * (g.sector().equals(state.eventSector) ? state.eventFactor : 1)
                    * wh.fundamentalFactor(g.id());
            double reversion = Math.log(fundamental / q.price) * .075;
            q.momentum = q.momentum * .55 + (random() * 2 - 1) * config.volatility;
            double move = Math.clamp(reversion + q.momentum + q.pressure * .012, -.10, .10);
            q.price = Math.clamp(Math.round(q.price * Math.exp(move)), Math.max(1, g.basePrice() / 4), g.basePrice() * 4);
            q.pressure *= .72; q.soldThisHour = 0;
            q.history.add(q.price); if (q.history.size() > 48) q.history.removeFirst();
        }
        expireOrders();
        if (config.npcBuyers) fillOrders();
        state.offers.removeIf(o -> o.expires <= state.hour || !config.npcListings);
        replenishOffers();
        contracts().advance();
        bank().advance();
        for (var entry : state.accounts.entrySet()) deeds().refresh(entry.getKey(), entry.getValue());
    }
    private void expireOrders() {
        var it = state.orders.iterator();
        while (it.hasNext()) {
            Order o = it.next();
            if (o.expires > state.hour) continue;
            var a = account(o.owner);
            // If the mailbox is full, retain escrow and retry on the next hour.
            if (a.mailbox.getOrDefault(o.item, 0) > 1_000_000 - o.count) continue;
            mail(a, o.item, o.count);
            log(a, "Лот #" + o.id + " истёк: " + o.count + " " + good(o.item).name() + " возвращены в почту.");
            returns.add(new ReturnNotifications.Return(o.owner,o.item,good(o.item).name(),o.count));
            it.remove();
        }
    }
    private void fillOrders() {
        var wh = warehouses();
        // Index the book by item once per hour instead of scanning every lot/offer per good.
        Map<String,List<Order>> ordersByItem = new HashMap<>();
        for (Order o : state.orders) if (o.expires > state.hour) ordersByItem.computeIfAbsent(o.item, k -> new ArrayList<>()).add(o);
        Map<String,List<Offer>> offersByItem = new HashMap<>();
        if (config.npcListings) for (Offer o : state.offers) if (o.expires > state.hour && !isOptOffer(o)) offersByItem.computeIfAbsent(o.item, k -> new ArrayList<>()).add(o);
        for (var g : config.goods) {
            int demand = Math.max(1, (int) (g.liquidity() * (.35 + random() * .8) * wh.demandFactor(g.id()) * elasticity().demandMultiplier(g.id())));
            long willingness = Math.round(quote(g.id()).price * (NPC_WILLINGNESS_MIN + random() * (NPC_WILLINGNESS_MAX - NPC_WILLINGNESS_MIN)));
            // Cheapest NPC supply consumes the same demand pool as player lots.
            record Candidate(long price, long id, Order order, Offer offer) {}
            List<Candidate> book = new ArrayList<>();
            for (Order o : ordersByItem.getOrDefault(g.id(), List.of())) book.add(new Candidate(o.unitPrice, o.id, o, null));
            for (Offer o : offersByItem.getOrDefault(g.id(), List.of())) book.add(new Candidate(o.unitPrice, o.id, null, o));
            book.sort(Comparator.comparingLong(Candidate::price).thenComparingLong(Candidate::id));
            for (var c : book) {
                if (demand <= 0 || c.price > willingness) break;
                int available = c.order != null ? c.order.count : c.offer.count;
                int n = (int) Math.min(Math.min(demand, available), state.buyerFunds / c.price);
                // Player lots enter guild stock and are bounded by free warehouse capacity.
                if (c.order != null) n = Math.min(n, wh.intakeLimit(g.id()));
                if (n <= 0) continue;
                long gross = c.price * n;
                if (c.order != null) {
                    Account a = account(c.order.owner);
                    long net = gross - tax(gross);
                    if (a.cash > MAX_CASH - net) continue;
                    credit(a, net); c.order.count -= n;
                    Analytics.earnLot(a, g.id(), n, net, tax(gross));
                    Analytics.guildLot(state, gross);
                    warehouses().intake(g.id(), n);
                    sales.add(new SaleNotifications.Sale(c.order.owner,g.id(),g.name(),n,net));
                    log(a, "NPC купил " + n + " " + g.name() + " из #" + c.id + ": +" + money(net) + " после налога " + money(tax(gross)) + " (сумма " + money(gross) + ")");
                } else c.offer.count -= n; // NPC buying NPC supply: internal churn, no stock change.
                demand -= n; state.buyerFunds -= gross;
            }
        }
        state.orders.removeIf(o -> o.count == 0);
        state.offers.removeIf(o -> o.count == 0);
    }
    /** Living shelves: per-good depth that varies with world age (see worldTier) instead of a flat "2 per item".
     * Empty shelves occur and clear on their own schedule; wholesale («опт») lots appear in mature/veteran worlds
     * and are for «Знакомый+» reputation holders. Seller names carry a permanent specialisation bias. */
    private void replenishOffers() {
        if (!config.npcListings) { state.offers.clear(); return; }
        Map<String,Integer> existing = new HashMap<>();
        for (Offer o : state.offers) existing.merge(o.item, 1, Integer::sum);
        int tier = worldTier();
        double emptyChance = switch (tier) { case 0 -> .12; case 1 -> .08; default -> .04; };
        double retailLow = switch (tier) { case 0 -> 1.05; case 1 -> 1.02; default -> 1.0; };
        double retailHigh = switch (tier) { case 0 -> 1.24; case 1 -> 1.22; default -> 1.18; };
        double countScale = switch (tier) { case 0 -> .7; case 1 -> 1.0; default -> 1.25; };
        double optChance = switch (tier) { case 0 -> 0; case 1 -> .22; default -> .35; };
        for (var g : config.goods) {
            if (state.offers.size() >= 512) break; // hard ceiling between validateState checks
            int desired;
            if (random() < emptyChance) desired = 0;
            else {
                desired = 1;
                if (random() < (tier == 0 ? .35 : .7)) desired++;
                if (tier >= 2 && random() < .45) desired++;
            }
            while (existing.getOrDefault(g.id(), 0) < desired && state.offers.size() < 512) {
                boolean opt = optChance > 0 && random() < optChance;
                Offer o = new Offer(); o.id = state.nextId++; o.item = g.id();
                String baseSeller = pickSeller(g.sector());
                if (opt) {
                    o.seller = baseSeller + OPT_SUFFIX;
                    o.unitPrice = Math.max(1, Math.round(quote(g.id()).price * (0.90 + random() * .08)));
                    o.count = Math.max(32, Math.min(64, (int) (g.liquidity() * (1.3 + random() * .9))));
                    o.expires = state.hour + 6 + (int) (random() * 7);
                } else {
                    o.seller = baseSeller;
                    o.unitPrice = Math.max(1, Math.round(quote(g.id()).price * (retailLow + random() * (retailHigh - retailLow)) * sellerPriceBias(baseSeller)));
                    o.count = Math.max(1, Math.min(64, (int) (g.liquidity() * (.35 + random() * 1.3) * countScale * sellerCountBias(baseSeller))));
                    o.expires = state.hour + 4 + (int) (random() * 5);
                }
                state.offers.add(o);
                existing.merge(g.id(), 1, Integer::sum);
            }
        }
    }
    double random() {
        long x = state.randomState; if (x == 0) x = 853719L;
        x ^= x << 13; x ^= x >>> 7; x ^= x << 17; state.randomState = x;
        return (x >>> 11) * 0x1.0p-53;
    }
    public static String sectorName(String s) {
        return switch (s) { case "farm" -> "Земледелие"; case "mine" -> "Шахты"; case "build" -> "Строительство"; case "wild" -> "Экспедиции"; default -> "Рынок"; };
    }
}
