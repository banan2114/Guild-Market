package ru.arena.guildmarket;

import com.google.gson.*;
import com.google.gson.stream.*;
import ru.arena.guildmarket.economy.MarketState;
import java.io.*;
import java.math.BigDecimal;
import java.util.*;

/** Strict JSON and required nested fields: Gson defaults must not conceal truncated wallets. */
public final class StateJson {
    private StateJson() {}
    public static JsonElement parse(String text) throws IOException {
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setLenient(false);
            JsonElement tree = read(reader, 0);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Лишние данные после JSON");
            return tree;
        } catch (IllegalStateException | NumberFormatException ex) { throw new IOException("Некорректный JSON", ex); }
    }
    private static JsonElement read(JsonReader r, int depth) throws IOException {
        if (depth > 24) throw new IOException("Слишком глубокий JSON");
        return switch (r.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject o = new JsonObject(); Set<String> names = new HashSet<>(); r.beginObject();
                while (r.hasNext()) {
                    String name = r.nextName();
                    if (!names.add(name)) throw new IOException("Повторяющееся поле: " + name);
                    o.add(name, read(r, depth + 1));
                }
                r.endObject(); yield o;
            }
            case BEGIN_ARRAY -> {
                JsonArray a = new JsonArray(); r.beginArray();
                while (r.hasNext()) { if (a.size() >= 8192) throw new IOException("Слишком длинный массив"); a.add(read(r, depth + 1)); }
                r.endArray(); yield a;
            }
            case STRING -> new JsonPrimitive(r.nextString());
            case NUMBER -> new JsonPrimitive(new BigDecimal(r.nextString()));
            case BOOLEAN -> new JsonPrimitive(r.nextBoolean());
            case NULL -> { r.nextNull(); yield JsonNull.INSTANCE; }
            default -> throw new IOException("Ожидалось значение JSON");
        };
    }
    public static MarketState decode(String text) throws IOException {
        JsonObject o = object(parse(text));
        number(o, "schema", 1, 8); number(o, "hour", 0, Long.MAX_VALUE - 10000);
        number(o, "tickRemainder", 0, 72000); number(o, "randomState", Long.MIN_VALUE, Long.MAX_VALUE);
        number(o, "nextId", 1, Long.MAX_VALUE - 10000); number(o, "buyerFunds", 0, 100_000_000);
        // v0.1.0 has no revision. Migration is additive and does not reset assets.
        if (o.has("revision")) number(o, "revision", 0, Long.MAX_VALUE - 10000);
        string(o, "eventSector", 8); string(o, "headline", 512); finite(o, "eventFactor"); number(o, "eventUntil", 0, Long.MAX_VALUE);
        JsonObject quotes = object(required(o, "quotes"));
        if (quotes.size() == 0 || quotes.size() > 512) throw new IOException("Некорректный каталог котировок");
        for (var entry : quotes.entrySet()) {
            var q = object(entry.getValue()); number(q, "price", 1, 40_000_000);
            finite(q, "momentum"); finite(q, "pressure"); number(q, "soldThisHour", 0, 384);
            JsonArray history = array(required(q, "history"));
            if (history.isEmpty() || history.size() > 48) throw new IOException("Некорректная история цен");
            for (var p : history) integer(p, 1, 40_000_000);
        }
        JsonObject accounts = object(required(o, "accounts"));
        if (accounts.size() > 16384) throw new IOException("Слишком много счетов");
        for (var entry : accounts.entrySet()) {
            var a = object(entry.getValue()); number(a, "cash", 0, 1_000_000_000_000L);
            var mail = object(required(a, "mailbox"));
            for (var m : mail.entrySet()) integer(m.getValue(), 1, 1_000_000);
            var journal = array(required(a, "journal"));
            if (journal.size() > 200) throw new IOException("Слишком длинный журнал");
            for (var j : journal) text(j, 512);
            // Reputation: additive in schema 6. Keys must be known sectors; points are bounded.
            if(a.has("reputation")) {
                if(o.get("schema").getAsInt()<6) throw new IOException("Поле reputation требует schema 6");
                var reputation=object(required(a,"reputation"));
                for(var r:reputation.entrySet()) {
                    if(!List.of("farm","mine","build","wild").contains(r.getKey())) throw new IOException("Неизвестная гильдия в репутации: " + r.getKey());
                    integer(r.getValue(),0,9999);
                }
            }
            // Stats: additive in schema 7. Missing is fine (migration fills); present must be well-formed.
            if(a.has("stats")) {
                if(o.get("schema").getAsInt()<7) throw new IOException("Поле stats требует schema 7");
                var stats=object(required(a,"stats"));
                for(String f:List.of("spentOffers","earnedVendor","earnedLots","taxesPaid","listingFeesPaid","earnedContracts","bankInterestPaid","bankFeesPaid","bankPenaltiesPaid","seizedLosses"))
                    number(stats,f,0,1_000_000_000_000_000_000L);
                for(String f:List.of("spentOffersUnits","earnedVendorUnits","earnedLotsUnits"))
                    integer(required(stats,f),0,4_000_000_000L);
                for(String f:List.of("spentOffersCount","earnedVendorCount","earnedLotsCount","lotsListed","contractsCompleted","loansTaken","loansRepaid","loansDefaulted"))
                    integer(required(stats,f),0,4_000_000_000L);
                var goods=object(required(stats,"goods"));
                if(goods.size()>256)throw new IOException("Слишком много товарных счётчиков");
                for(var g:goods.entrySet()) {
                    if(g.getKey().length()>128)throw new IOException("Некорректный товар в статистике");
                    var gs=object(g.getValue());
                    integer(required(gs,"unitsBought"),0,4_000_000_000L);integer(required(gs,"unitsSold"),0,4_000_000_000L);
                    number(gs,"spent",0,1_000_000_000_000_000_000L);number(gs,"earned",0,1_000_000_000_000_000_000L);
                }
            }
            // «Дело жизни»: additive in schema 8. Bits 0..7 only.
            if(a.has("deedsMask")) {
                if(o.get("schema").getAsInt()<8) throw new IOException("Поле deedsMask требует schema 8");
                number(a,"deedsMask",0,255);
            }
            // Additive migration: old accounts have no favorites; explicit null/corrupt lists are rejected.
            if(a.has("favorites")) {
                var favorites=array(required(a,"favorites"));
                if(favorites.size()>128)throw new IOException("Слишком много избранных товаров");
                Set<String> seen=new HashSet<>();
                for(var favorite:favorites){text(favorite,128);if(!seen.add(favorite.getAsString()))throw new IOException("Повтор избранного товара");}
            }
        }
        var orders = array(required(o, "orders")); var offers = array(required(o, "offers"));
        if (orders.size() > 4096 || offers.size() > 512) throw new IOException("Слишком большая книга заявок");
        for (var entry : orders) listing(object(entry), "owner");
        for (var entry : offers) listing(object(entry), "seller");
        int schema=o.get("schema").getAsInt();
        var funds = object(required(o, "guildFunds"));
        for (String sector : List.of("farm", "mine", "build", "wild")) number(funds, sector, 0, 100_000_000);
        if(o.has("guildStats")) {
            if(schema < 7) throw new IOException("Поле guildStats требует schema 7");
            var guildStats=object(required(o,"guildStats"));
            number(guildStats,"paidLots",0,1_000_000_000_000_000_000L);
            var gsSectors=object(required(guildStats,"sectors"));
            if(gsSectors.size()!=4)throw new IOException("Повреждённая гильдийная статистика");
            for(String sector:List.of("farm","mine","build","wild")) {
                var sf=object(required(gsSectors,sector));
                for(String f:List.of("paidVendor","paidContracts","bankFeesReceived","bankInterestReceived","writtenOff"))
                    number(sf,f,0,1_000_000_000_000_000_000L);
            }
        }
        if(schema>=2) {
            number(o,"contractDay",-1,Long.MAX_VALUE/24);number(o,"contractRandomState",Long.MIN_VALUE,Long.MAX_VALUE);
            var contractFunds=object(required(o,"contractFunds"));
            if(o.get("contractDay").getAsLong()>=0)for(String sector:List.of("farm","mine","build","wild"))number(contractFunds,sector,0,100_000_000);
            var contracts=array(required(o,"contracts"));if(contracts.size()>4096)throw new IOException("Слишком много контрактов");
            for(var entry:contracts){var c=object(entry);number(c,"id",1,Long.MAX_VALUE-10000);string(c,"owner",64);string(c,"item",128);string(c,"sector",8);number(c,"count",1,512);number(c,"delivered",0,511);number(c,"unitPrice",1,200_000_000);number(c,"expires",1,Long.MAX_VALUE-1000);number(c,"acceptedDay",-1,Long.MAX_VALUE/24);
                if(c.has("bulk")){if(schema<6)throw new IOException("Поле bulk требует schema 6");if(!c.get("bulk").isJsonPrimitive()||!c.get("bulk").getAsJsonPrimitive().isBoolean())throw new IOException("Некорректный bulk");}}
        } else {
            // New fields must not be smuggled into an old schema and silently discarded on migration.
            for(String key:List.of("contracts","contractFunds","contractDay","contractRandomState"))if(o.has(key))throw new IOException("Поля контрактов требуют schema 2");
        }
        if(schema>=3) {
            var stock=object(required(o,"warehouseStock"));var reserved=object(required(o,"warehouseReserved"));
            if(stock.size()>512||reserved.size()>512)throw new IOException("Слишком много складских записей");
            for(var entry:stock.entrySet()){if(entry.getKey().length()>128)throw new IOException("Некорректный товар склада");real(entry.getValue(),0,1_000_000);}
            for(var entry:reserved.entrySet()){if(entry.getKey().length()>128)throw new IOException("Некорректный товар склада");integer(entry.getValue(),0,1_000_000);}
        } else {
            for(String key:List.of("warehouseStock","warehouseReserved"))if(o.has(key))throw new IOException("Поля складов требуют schema 3");
        }
        if(schema>=5) {
            var loans=array(required(o,"loans"));
            if(loans.size()>256)throw new IOException("Слишком много кредитов");
            for(var entry:loans){
                var l=object(entry);
                number(l,"id",1,Long.MAX_VALUE-10000);string(l,"owner",64);
                number(l,"principal",1,1_000_000_000_000L);number(l,"interest",0,1_000_000_000_000L);number(l,"fee",0,1_000_000_000_000L);
                number(l,"takenAt",0,Long.MAX_VALUE-10000);number(l,"due",0,Long.MAX_VALUE-10000);
                if(l.has("penalty")){if(schema<7)throw new IOException("Поле penalty требует schema 7");number(l,"penalty",0,1_000_000_000_000_000_000L);}
                string(l,"sector",8);
                if(!List.of("farm","mine","build","wild").contains(l.get("sector").getAsString()))throw new IOException("Некорректный сектор кредита");
                if(!List.of("open","overdue","repaid","defaulted").contains(l.get("status").getAsString()))throw new IOException("Некорректный статус кредита");
                if(l.get("due").getAsLong()<l.get("takenAt").getAsLong())throw new IOException("Кредит: срок позднее выдачи");
            }
        } else {
            if(o.has("loans"))throw new IOException("Поле loans требует schema 5");
        }
        if(schema>=4) {
            var events=array(required(o,"longEvents"));
            if(events.size()>2)throw new IOException("Слишком много долгосрочных событий");
            for(var entry:events){
                var v=object(entry);string(v,"type",32);string(v,"sector",8);number(v,"start",0,Long.MAX_VALUE-10000);
                if(!List.of("mine_collapse","settlement","trade_route").contains(v.get("type").getAsString()))throw new IOException("Неизвестный тип события");
            }
            real(required(o,"foodResidual"),1,1.6);real(required(o,"routeResidual"),1,1.3);
        } else {
            for(String key:List.of("longEvents","foodResidual","routeResidual"))if(o.has(key))throw new IOException("Поля долгосрочных событий требуют schema 4");
        }
        try { var result=MarketStore.GSON.fromJson(o, MarketState.class);result.schema=schema;return result; }
        catch (RuntimeException ex) { throw new IOException("Невозможно прочитать экономику", ex); }
    }
    private static void listing(JsonObject o, String who) throws IOException {
        number(o, "id", 1, Long.MAX_VALUE - 10000); string(o, "item", 128); string(o, who, 96);
        number(o, "count", 1, 64); number(o, "unitPrice", 1, 200_000_000); number(o, "expires", 1, Long.MAX_VALUE);
    }
    private static JsonElement required(JsonObject o, String key) throws IOException {
        if (!o.has(key) || o.get(key).isJsonNull()) throw new IOException("Нет обязательного поля: " + key);
        return o.get(key);
    }
    private static JsonObject object(JsonElement e) throws IOException {
        if (!e.isJsonObject()) throw new IOException("Ожидался JSON-объект"); return e.getAsJsonObject();
    }
    private static JsonArray array(JsonElement e) throws IOException {
        if (!e.isJsonArray()) throw new IOException("Ожидался JSON-массив"); return e.getAsJsonArray();
    }
    private static void number(JsonObject o, String key, long min, long max) throws IOException { integer(required(o, key), min, max); }
    private static void integer(JsonElement e, long min, long max) throws IOException {
        try {
            if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw new ArithmeticException();
            long v = e.getAsBigDecimal().longValueExact(); if (v < min || v > max) throw new ArithmeticException();
        } catch (RuntimeException ex) { throw new IOException("Некорректное целое число: " + e, ex); }
    }
    private static void finite(JsonObject o, String key) throws IOException {
        var e = required(o, key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber() || !Double.isFinite(e.getAsDouble())) throw new IOException("Некорректное число: " + key);
    }
    private static void real(JsonElement e, double min, double max) throws IOException {
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber() || !Double.isFinite(e.getAsDouble())
            || e.getAsDouble() < min || e.getAsDouble() > max) throw new IOException("Некорректное число: " + e);
    }
    private static void string(JsonObject o, String key, int max) throws IOException { text(required(o, key), max); }
    private static void text(JsonElement e, int max) throws IOException {
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString() || e.getAsString().length() > max) throw new IOException("Некорректная строка");
    }
}
